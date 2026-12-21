package com.example.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AppScanner(private val context: Context) {

    suspend fun scanInstalledApps(
        adbAllPackages: Set<String> = emptySet(),
        adbDisabledPackages: Set<String> = emptySet()
    ): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_UNINSTALLED_PACKAGES

        val applications = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(flags)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val mapped = mutableMapOf<String, AppEntry>()

        applications.forEach { appInfo ->
            val pkg = appInfo.packageName
            if (pkg == context.packageName) return@forEach

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val isInstalledFlag = (appInfo.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            val isUninstalled = !isInstalledFlag
            val isEnabled = appInfo.enabled && pkg !in adbDisabledPackages && !isUninstalled

            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkg)
                .ifBlank { pkg }

            val versionName = runCatching {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                info.versionName ?: "-"
            }.getOrDefault("-")

            val apkSize = runCatching {
                val base = appInfo.sourceDir?.let { File(it).length() } ?: 0L
                val splits = appInfo.splitSourceDirs?.sumOf { File(it).length() } ?: 0L
                base + splits
            }.getOrDefault(0L)

            val classification = BloatwareClassifier.classify(pkg, isSystem)

            mapped[pkg] = AppEntry(
                appName = label,
                packageName = pkg,
                versionName = versionName,
                apkSizeBytes = apkSize,
                isSystemApp = isSystem,
                isEnabled = isEnabled,
                isUninstalledForUser0 = isUninstalled,
                safetyLevel = classification.level,
                safetyReason = classification.reason
            )
        }

        // Include any uninstalled-for-user-0 packages reported via ADB `pm list packages -u`
        adbAllPackages.forEach { pkg ->
            if (pkg !in mapped && pkg != context.packageName) {
                val classification = BloatwareClassifier.classify(pkg, isSystemApp = true)
                mapped[pkg] = AppEntry(
                    appName = pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() },
                    packageName = pkg,
                    versionName = "-",
                    apkSizeBytes = 0L,
                    isSystemApp = true,
                    isEnabled = false,
                    isUninstalledForUser0 = true,
                    safetyLevel = classification.level,
                    safetyReason = classification.reason
                )
            }
        }

        mapped.values.sortedBy { it.appName.lowercase() }
    }
}
