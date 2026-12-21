package com.example.ui.state

import com.example.data.db.ActionType
import com.example.scanner.AppEntry
import kotlinx.serialization.Serializable

@Serializable
data object AppsRoute

@Serializable
data object HistoryRoute

enum class AppFilter(val labelId: String) {
    ALL("Semua"),
    SYSTEM("Aplikasi Sistem"),
    BLOATWARE("Saran Hapus"),
    REMOVED("Nonaktif / Dihapus"),
    USER("Aplikasi Pengguna")
}

enum class SortOption(val labelId: String) {
    NAME_ASC("Nama A–Z"),
    SAFETY("Status Keamanan"),
    SIZE_DESC("Ukuran APK")
}

data class BulkLogLine(
    val packageName: String,
    val success: Boolean,
    val message: String
)

data class BulkOperationState(
    val isRunning: Boolean = false,
    val actionType: ActionType = ActionType.UNINSTALLED,
    val currentPackage: String = "",
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val successCount: Int = 0,
    val failCount: Int = 0,
    val logs: List<BulkLogLine> = emptyList(),
    val isFinished: Boolean = false
)

data class PendingSingleAction(
    val app: AppEntry,
    val actionType: ActionType
)
