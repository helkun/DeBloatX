package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ActionType(val labelId: String) {
    UNINSTALLED("Dihapus (User 0)"),
    DISABLED("Dibekukan"),
    RESTORED("Dipulihkan")
}

@Entity(tableName = "action_history")
data class ActionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val appName: String,
    val packageName: String,
    val actionType: String,
    val safetyLevel: String,
    val timestamp: Long = System.currentTimeMillis()
)
