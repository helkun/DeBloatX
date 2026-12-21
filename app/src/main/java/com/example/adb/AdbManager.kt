package com.example.adb

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

class AdbManager(@Suppress("UNUSED_PARAMETER") context: Context) {
    private val mutex = Mutex()

    private val _connectionState = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    val connectionState: StateFlow<AdbConnectionState> = _connectionState.asStateFlow()

    private val requestCodeShizuku = 1001

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshShizukuState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _connectionState.value = AdbConnectionState.Disconnected
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == requestCodeShizuku) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    _connectionState.value = AdbConnectionState.Connected(
                        host = "Shizuku",
                        port = 0,
                        deviceInfo = "Shizuku Aktif (Siap Digunakan)"
                    )
                } else {
                    _connectionState.value = AdbConnectionState.Error(
                        "Izin Shizuku ditolak. Buka aplikasi Shizuku lalu izinkan DeBloatX."
                    )
                }
            }
        }

    init {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            refreshShizukuState()
        } catch (_: Throwable) {
            _connectionState.value = AdbConnectionState.Disconnected
        }
    }

    private fun refreshShizukuState() {
        try {
            if (!Shizuku.pingBinder()) {
                _connectionState.value = AdbConnectionState.Disconnected
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                _connectionState.value = AdbConnectionState.Connected(
                    host = "Shizuku",
                    port = 0,
                    deviceInfo = "Shizuku Aktif (Siap Digunakan)"
                )
            } else {
                _connectionState.value = AdbConnectionState.Disconnected
            }
        } catch (_: Throwable) {
            _connectionState.value = AdbConnectionState.Disconnected
        }
    }

    /**
     * Menghubungkan DeBloatX ke layanan Shizuku resmi (menggantikan dadb).
     * Parameter host & port tetap dipertahankan agar kompatibel dengan UI yang ada.
     */
    suspend fun connect(
        @Suppress("UNUSED_PARAMETER") host: String = "127.0.0.1",
        @Suppress("UNUSED_PARAMETER") port: Int = 0
    ): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            _connectionState.value = AdbConnectionState.Connecting("Shizuku", 0)
            try {
                if (!Shizuku.pingBinder()) {
                    val err = "Layanan Shizuku belum berjalan. Buka aplikasi Shizuku dan aktifkan terlebih dahulu."
                    _connectionState.value = AdbConnectionState.Error(err)
                    return@withContext Result.failure(IllegalStateException(err))
                }

                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    if (Shizuku.shouldShowRequestPermissionRationale()) {
                        val err = "Izin Shizuku ditolak. Berikan izin DeBloatX di dalam aplikasi Shizuku."
                        _connectionState.value = AdbConnectionState.Error(err)
                        return@withContext Result.failure(SecurityException(err))
                    }
                    Shizuku.requestPermission(requestCodeShizuku)
                    return@withContext Result.success("Meminta izin Shizuku...")
                }

                val probe = executeShellInternal("getprop ro.product.model")
                val model = probe.getOrNull()?.trim().orEmpty().ifEmpty { "Perangkat Android" }
                val androidVer = executeShellInternal("getprop ro.build.version.release")
                    .getOrNull()?.trim().orEmpty()
                val label = if (androidVer.isNotEmpty()) "$model (Android $androidVer)" else "$model (Shizuku)"

                _connectionState.value = AdbConnectionState.Connected(
                    host = "Shizuku",
                    port = 0,
                    deviceInfo = label
                )
                Result.success(label)
            } catch (e: Throwable) {
                val msg = "Gagal terhubung ke Shizuku: ${e.localizedMessage ?: e.javaClass.simpleName}"
                _connectionState.value = AdbConnectionState.Error(msg)
                Result.failure(e)
            }
        }
    }

    /**
     * Tetap dipertahankan agar tidak memutus pemanggilan dari ViewModel/UI.
     */
    suspend fun attemptPairingCheck(
        @Suppress("UNUSED_PARAMETER") host: String = "127.0.0.1",
        @Suppress("UNUSED_PARAMETER") pairingPort: Int = 0,
        @Suppress("UNUSED_PARAMETER") pairingCode: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        if (Shizuku.pingBinder()) {
            Result.success("Shizuku terdeteksi aktif! Langsung ketuk tombol Hubungkan.")
        } else {
            val msg = "Shizuku belum aktif. Instal & aktifkan Shizuku resmi dari Play Store, lalu ketuk Hubungkan."
            _connectionState.value = AdbConnectionState.Error(msg)
            Result.failure(IllegalStateException(msg))
        }
    }

    suspend fun executeShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            executeShellInternal(command)
        }
    }

    private fun executeShellInternal(command: String): Result<String> {
        return try {
            if (!Shizuku.pingBinder()) {
                _connectionState.value = AdbConnectionState.Disconnected
                return Result.failure(
                    IllegalStateException("Shizuku tidak aktif. Aktifkan Shizuku terlebih dahulu.")
                )
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return Result.failure(
                    SecurityException("Izin Shizuku belum diberikan untuk DeBloatX.")
                )
            }

            // Shizuku.newProcess menggunakan refleksi karena visibility private di Shizuku API 13.x
            val newProcessMethod: Method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }

            val process = newProcessMethod.invoke(
                null,
                arrayOf("sh", "-c", command),
                null,
                null
            ) as Process

            val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().trim() }
            val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText().trim() }
            val exitCode = process.waitFor()

            val output = buildString {
                if (stdout.isNotBlank()) append(stdout)
                if (stderr.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(stderr)
                }
            }

            if (exitCode == 0) {
                Result.success(output.ifEmpty { "OK" })
            } else {
                Result.failure(
                    RuntimeException(output.ifEmpty { "Perintah gagal (exit code $exitCode)" })
                )
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    suspend fun uninstallForUser0(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        return executeShellCommand("pm uninstall -k --user 0 $safePkg").mapCatching { out ->
            if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                throw RuntimeException(out)
            }
            out
        }
    }

    suspend fun disableForUser0(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        return executeShellCommand("pm disable-user --user 0 $safePkg")
    }

    suspend fun restorePackage(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        val installResult = executeShellCommand("pm install-existing --user 0 $safePkg")
        if (installResult.isSuccess && !installResult.getOrNull().orEmpty().contains("Failure", ignoreCase = true)) {
            executeShellCommand("pm enable $safePkg")
            return installResult
        }
        return executeShellCommand("pm enable $safePkg")
    }

    suspend fun queryAllPackagesIncludingUninstalled(): Set<String> {
        val res = executeShellCommand("pm list packages -u")
        return res.getOrNull()
            ?.lineSequence()
            ?.mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun queryDisabledPackages(): Set<String> {
        val res = executeShellCommand("pm list packages -d")
        return res.getOrNull()
            ?.lineSequence()
            ?.mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _connectionState.value = AdbConnectionState.Disconnected
        }
    }

    private fun validatePackageName(pkg: String): String? {
        val trimmed = pkg.trim()
        val regex = Regex("^[a-zA-Z0-9._]+$")
        return trimmed.takeIf { it.isNotEmpty() && regex.matches(it) }
    }
}
