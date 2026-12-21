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

    fun refreshApps() {
        viewModelScope.launch {
            _isLoadingApps.value = true
            val isConnected = connectionState.value.isConnected
            val adbAll = if (isConnected) adbManager.queryAllPackagesIncludingUninstalled() else emptySet()
            val adbDisabled = if (isConnected) adbManager.queryDisabledPackages() else emptySet()
            val scanned = appScanner.scanInstalledApps(adbAll, adbDisabled)
            _allApps.value = scanned
            _isLoadingApps.value = false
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
                ActionType.RESTORED -> adbManager.restorePackage(appEntry.packageName)
            }
            result.onSuccess {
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
            val result = adbManager.restorePackage(item.packageName)
            result.onSuccess {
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
                    ActionType.RESTORED -> adbManager.restorePackage(entry.packageName)
                }

                if (res.isSuccess) {
                    successCount++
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
            }

            _bulkOperation.update { it?.copy(isRunning = false, isFinished = true) }
            _selectedPackages.value = emptySet()
            emitMessage("Selesai: $successCount berhasil, $failCount gagal.")
            refreshApps()
        }
    }

    fun dismissBulkDialog() {
        _bulkOperation.value = null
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
