package com.example.scanner

enum class SafetyLevel(val labelId: String, val sortOrder: Int) {
    SAFE("Aman Dihapus", 0),
    CAUTION("Hati-Hati", 1),
    VITAL("Sistem Vital", 2)
}

data class SafetyClassification(
    val level: SafetyLevel,
    val reason: String
)

data class AppEntry(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val apkSizeBytes: Long,
    val isSystemApp: Boolean,
    val isEnabled: Boolean,
    val isUninstalledForUser0: Boolean,
    val safetyLevel: SafetyLevel,
    val safetyReason: String
)
