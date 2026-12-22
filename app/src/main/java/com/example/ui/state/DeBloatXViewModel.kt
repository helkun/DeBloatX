package com.example.ui.state

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DeBloatXApp
import com.example.adb.AdbConnectionState
import com.example.adb.DiscoveredAdbService
import com.example.data.db.ActionHistoryEntity
import com.example.data.db.ActionType
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.UserPreferences
import com.example.scanner.AppEntry
import com.example.scanner.SafetyLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class DeBloatXViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DeBloatXApp
    private val adbManager = app.adbManager
    private val discoveryManager = app.discoveryManager
    private val appScanner = app.appScanner
    private val historyRepo = app.historyRepository
    private val prefsRepo = app.preferences

    val connectionState: StateFlow<AdbConnectionState> = adbManager.connectionState
    val discoveredServices: StateFlow<List<DiscoveredAdbService>> = discoveryManager.discoveredServices
    val isNsdScanning: StateFlow<Boolean> = discoveryManager.isScanning

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPreferences()
    )

    val historyList: StateFlow<List<ActionHistoryEntity>> = historyRepo.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _allApps = MutableStateFlow<List<AppEntry>>(emptyList())
    val allApps: StateFlow<List<AppEntry>> = _allApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(true)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeFilter = MutableStateFlow(AppFilter.ALL)
    val activeFilter: StateFlow<AppFilter> = _activeFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.SAFETY)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _selectedPackages = MutableStateFlow<Set<String>>(emptySet())
    val selectedPackages: StateFlow<Set<String>> = _selectedPackages.asStateFlow()

    private val _bulkOperation = MutableStateFlow<BulkOperationState?>(null)
    val bulkOperation: StateFlow<BulkOperationState?> = _bulkOperation.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _showPairingSheet = MutableStateFlow(false)
    val showPairingSheet: StateFlow<Boolean> = _showPairingSheet.asStateFlow()

    private data class LocalAppStatusOverride(
        val isEnabled: Boolean,
        val isUninstalledForUser0: Boolean,
        val timestampMs: Long = System.currentTimeMillis()
    )

    // Menyimpan status lokal sementara agar hasil Restore/Disable/Uninstall langsung terlihat
    // dan tidak tertimpa oleh cache PackageManager lama atau saat ADB sedang reconnect.
    private val localStatusOverrides = ConcurrentHashMap<String, LocalAppStatusOverride>()

    val filteredApps: StateFlow<List<AppEntry>> = combine(
        _allApps,
        _searchQuery,
        _activeFilter,
        _sortOption
    ) { apps, query, filter, sort ->
        val trimmed = query.trim().lowercase()
        val byFilter = when (filter) {
            AppFilter.ALL -> apps
            AppFilter.SYSTEM -> apps.filter { it.isSystemApp }
            AppFilter.BLOATWARE -> apps.filter {
                it.isSystemApp && it.safetyLevel == SafetyLevel.SAFE && !it.isUninstalledForUser0
            }
            AppFilter.REMOVED -> apps.filter { it.isUninstalledForUser0 || !it.isEnabled }
            AppFilter.USER -> apps.filter { !it.isSystemApp }
        }
        val byQuery = if (trimmed.isEmpty()) {
            byFilter
        } else {
            byFilter.filter {
                it.appName.lowercase().contains(trimmed) ||
                    it.packageName.lowercase().contains(trimmed)
            }
        }
        when (sort) {
            SortOption.NAME_ASC -> byQuery.sortedBy { it.appName.lowercase() }
            SortOption.SAFETY -> byQuery.sortedWith(
                compareBy<AppEntry> { it.safetyLevel.sortOrder }
                    .thenBy { it.appName.lowercase() }
            )
            SortOption.SIZE_DESC -> byQuery.sortedByDescending { it.apkSizeBytes }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        refreshApps()
    }

    fun setShowPairingSheet(visible: Boolean) {
        _showPairingSheet.value = visible
        if (visible) {
            discoveryManager.startDiscovery()
        } else {
            discoveryManager.stopDiscovery()
        }
    }

    fun rescanNsd() {
        discoveryManager.startDiscovery()
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: AppFilter) {
        _activeFilter.value = filter
    }

    fun setSortOption(option: SortOption) {
        _sortOption.value = option
    }

    fun togglePackageSelection(packageName: String) {
        _selectedPackages.update { current ->
            if (packageName in current) current - packageName else current + packageName
        }
    }

    fun selectAllVisible() {
        val visibleSafe = filteredApps.value
            .filter { it.safetyLevel != SafetyLevel.VITAL }
            .map { it.packageName }
            .toSet()
        _selectedPackages.value = visibleSafe
        if (visibleSafe.isEmpty()) {
            emitMessage("Tidak ada aplikasi non-vital yang bisa dipilih pada filter ini.")
        }
    }

    fun clearSelection() {
        _selectedPackages.value = emptySet()
    }

    fun toggleThemeMode() {
        val next = when (preferences.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        viewModelScope.launch {
            prefsRepo.setThemeMode(next)
        }
    }

    fun refreshApps(forceIgnoreReconnect: Boolean = false) {
        viewModelScope.launch {
            if (!forceIgnoreReconnect && adbManager.isReconnecting.value) {
                return@launch
            }
            _isLoadingApps.value = true
            val isConnected = connectionState.value.isConnected
            val adbAllRes = if (isConnected && !adbManager.isReconnecting.value) {
                adbManager.queryAllPackagesIncludingUninstalledResult()
            } else {
                null
            }
            val adbDisabledRes = if (isConnected && !adbManager.isReconnecting.value) {
                adbManager.queryDisabledPackagesResult()
            } else {
                null
            }

            val adbQuerySucceeded = adbAllRes?.isSuccess == true && adbDisabledRes?.isSuccess == true
            val adbAll = adbAllRes?.getOrNull() ?: emptySet()
            val adbDisabled = adbDisabledRes?.getOrNull() ?: emptySet()

            val scanned = appScanner.scanInstalledApps(adbAll, adbDisabled)
            val merged = applyLocalOverrides(scanned, adbQuerySucceeded)
            _allApps.value = merged
            _isLoadingApps.value = false
        }
    }

    private fun applyLocalAppUpdate(packageName: String, actionType: ActionType) {
        val override = when (actionType) {
            ActionType.RESTORED -> LocalAppStatusOverride(isEnabled = true, isUninstalledForUser0 = false)
            ActionType.DISABLED -> LocalAppStatusOverride(isEnabled = false, isUninstalledForUser0 = false)
            ActionType.UNINSTALLED -> LocalAppStatusOverride(isEnabled = false, isUninstalledForUser0 = true)
        }
        localStatusOverrides[packageName] = override

        _allApps.update { currentList ->
            currentList.map { entry ->
                if (entry.packageName == packageName) {
                    entry.copy(
                        isEnabled = override.isEnabled,
                        isUninstalledForUser0 = override.isUninstalledForUser0
                    )
                } else {
                    entry
                }
            }
        }
    }

    private fun applyLocalOverrides(
        scanned: List<AppEntry>,
        adbQuerySucceeded: Boolean
    ): List<AppEntry> {
        if (localStatusOverrides.isEmpty()) return scanned
        val now = System.currentTimeMillis()
        val protectWindowMs = if (adbQuerySucceeded) 20_000L else 60_000L

        return scanned.map { entry ->
            val override = localStatusOverrides[entry.packageName] ?: return@map entry
            val matchesScanned = entry.isEnabled == override.isEnabled &&
                entry.isUninstalledForUser0 == override.isUninstalledForUser0
            if (matchesScanned) {
                localStatusOverrides.remove(entry.packageName)
                entry
            } else if (!adbQuerySucceeded || (now - override.timestampMs) < protectWindowMs) {
                // Pertahankan status lokal yang baru berhasil diubah agar tidak kembali ke status lama
                entry.copy(
                    isEnabled = override.isEnabled,
                    isUninstalledForUser0 = override.isUninstalledForUser0
                )
            } else {
                localStatusOverrides.remove(entry.packageName)
                entry
            }
        }
    }

    fun connectAdb(host: String, port: Int) {
        viewModelScope.launch {
            prefsRepo.saveConnectionEndpoint(host, port)
            val result = adbManager.connect(host, port)
            result.onSuccess { model ->
                emitMessage("Terhubung ke $model ($host:$port)")
                setShowPairingSheet(false)
                refreshApps()
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Gagal terhubung ke ADB.")
            }
        }
    }

    fun reconnectLastEndpoint() {
        val prefs = preferences.value
        connectAdb(prefs.lastHost, prefs.lastConnectPort)
    }

    fun testPairing(host: String, pairingPort: Int, pairingCode: String) {
        viewModelScope.launch {
            prefsRepo.saveConnectionEndpoint(host, preferences.value.lastConnectPort, pairingPort)
            val result = adbManager.attemptPairingCheck(host, pairingPort, pairingCode)
            result.onSuccess { msg ->
                emitMessage(msg)
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "Pairing gagal.")
            }
        }
    }

    fun disconnectAdb() {
        viewModelScope.launch {
            adbManager.disconnect()
            emitMessage("Koneksi ADB diputuskan.")
        }
    }

    fun performSingleAction(appEntry: AppEntry, actionType: ActionType) {
        if (!connectionState.value.isConnected) {
            emitMessage("Hubungkan ADB terlebih dahulu untuk menjalankan perintah sistem.")
            setShowPairingSheet(true)
            return
        }
        viewModelScope.launch {
            val result = when (actionType) {
                ActionType.UNINSTALLED -> adbManager.uninstallForUser0(appEntry.packageName)
                ActionType.DISABLED -> adbManager.disableForUser0(appEntry.packageName)
                ActionType.RESTORED -> adbManager.restorePackage(
                    packageName = appEntry.packageName,
                    isDisabledOnly = !appEntry.isUninstalledForUser0 && !appEntry.isEnabled,
                    isUninstalledForUser0 = appEntry.isUninstalledForUser0
                )
            }
            result.onSuccess {
                applyLocalAppUpdate(appEntry.packageName, actionType)
                historyRepo.recordAction(
                    appName = appEntry.appName,
                    packageName = appEntry.packageName,
                    actionType = actionType,
                    safetyLevel = appEntry.safetyLevel.name
                )
                val label = when (actionType) {
                    ActionType.UNINSTALLED -> "dihapus (User 0)"
                    ActionType.DISABLED -> "dibekukan"
                    ActionType.RESTORED -> "dipulihkan"
                }
                emitMessage("${appEntry.appName} berhasil $label.")
                refreshApps()
            }.onFailure { err ->
                emitMessage("Gagal: ${err.localizedMessage ?: "Perintah ditolak"}")
            }
        }
    }

    fun restoreFromHistory(item: ActionHistoryEntity) {
        if (!connectionState.value.isConnected) {
            emitMessage("Hubungkan ADB terlebih dahulu untuk memulihkan aplikasi.")
            setShowPairingSheet(true)
            return
        }
        viewModelScope.launch {
            val knownApp = _allApps.value.firstOrNull { it.packageName == item.packageName }
            val result = adbManager.restorePackage(
                packageName = item.packageName,
                isDisabledOnly = knownApp != null && !knownApp.isUninstalledForUser0 && !knownApp.isEnabled,
                isUninstalledForUser0 = knownApp?.isUninstalledForUser0 ?: false
            )
            result.onSuccess {
                applyLocalAppUpdate(item.packageName, ActionType.RESTORED)
                historyRepo.recordAction(
                    appName = item.appName,
                    packageName = item.packageName,
                    actionType = ActionType.RESTORED,
                    safetyLevel = item.safetyLevel
                )
                emitMessage("${item.appName} berhasil dipulihkan.")
                refreshApps()
            }.onFailure { err ->
                emitMessage("Gagal memulihkan ${item.appName}: ${err.localizedMessage}")
            }
        }
    }

    fun performBulkAction(actionType: ActionType) {
        val packages = _selectedPackages.value
        if (packages.isEmpty()) return
        if (!connectionState.value.isConnected) {
            emitMessage("Hubungkan ADB terlebih dahulu untuk operasi massal.")
            setShowPairingSheet(true)
            return
        }

        val targets = _allApps.value.filter { it.packageName in packages }
        if (targets.isEmpty()) return

        viewModelScope.launch {
            _bulkOperation.value = BulkOperationState(
                isRunning = true,
                actionType = actionType,
                totalCount = targets.size
            )

            var successCount = 0
            var failCount = 0
            val logs = mutableListOf<BulkLogLine>()

            targets.forEachIndexed { index, entry ->
                _bulkOperation.update {
                    it?.copy(
                        currentPackage = entry.packageName,
                        processedCount = index
                    )
                }

                val res = when (actionType) {
                    ActionType.UNINSTALLED -> adbManager.uninstallForUser0(entry.packageName)
                    ActionType.DISABLED -> adbManager.disableForUser0(entry.packageName)
                    ActionType.RESTORED -> adbManager.restorePackage(
                        packageName = entry.packageName,
                        isDisabledOnly = !entry.isUninstalledForUser0 && !entry.isEnabled,
                        isUninstalledForUser0 = entry.isUninstalledForUser0
                    )
                }

                if (res.isSuccess) {
                    successCount++
                    // Langsung perbarui state lokal agar daftar & tab "Nonaktif / Dihapus" ter-update seketika
                    applyLocalAppUpdate(entry.packageName, actionType)
                    historyRepo.recordAction(
                        appName = entry.appName,
                        packageName = entry.packageName,
                        actionType = actionType,
                        safetyLevel = entry.safetyLevel.name
                    )
                    logs.add(BulkLogLine(entry.packageName, true, "Berhasil"))
                } else {
                    failCount++
                    logs.add(
                        BulkLogLine(
                            entry.packageName,
                            false,
                            res.exceptionOrNull()?.localizedMessage ?: "Gagal"
                        )
                    )
                }

                _bulkOperation.update {
                    it?.copy(
                        processedCount = index + 1,
                        successCount = successCount,
                        failCount = failCount,
                        logs = logs.toList()
                    )
                }

                if (index < targets.lastIndex) {
                    delay(250L)
                }
            }

            _bulkOperation.update { it?.copy(isRunning = false, isFinished = true) }
            _selectedPackages.value = emptySet()
            emitMessage("Selesai: $successCount berhasil, $failCount gagal.")
        }
    }

    fun dismissBulkDialog() {
        val hadSuccess = (_bulkOperation.value?.successCount ?: 0) > 0
        _bulkOperation.value = null
        if (hadSuccess) {
            refreshApps()
        }
    }

    fun showMessage(text: String) {
        emitMessage(text)
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepo.clearAll()
            emitMessage("Riwayat aksi telah dibersihkan.")
        }
    }

    fun exportBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val jsonText = historyRepo.exportToJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(jsonText.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("Tidak dapat membuka file tujuan.")
                }
            }.onSuccess {
                emitMessage("Backup JSON berhasil disimpan.")
            }.onFailure { err ->
                emitMessage("Gagal mengekspor JSON: ${err.localizedMessage}")
            }
        }
    }

    fun importBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val contentResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Tidak dapat membaca file.")
                }
            }
            contentResult.onSuccess { raw ->
                historyRepo.importFromJson(raw).onSuccess { count ->
                    emitMessage("Berhasil mengimpor $count riwayat dari JSON.")
                }.onFailure {
                    emitMessage("Format file JSON backup tidak valid.")
                }
            }.onFailure { err ->
                emitMessage("Gagal membaca file JSON: ${err.localizedMessage}")
            }
        }
    }

    private fun emitMessage(text: String) {
        _snackbarMessage.tryEmit(text)
    }

    override fun onCleared() {
        discoveryManager.stopDiscovery()
        super.onCleared()
    }
}
