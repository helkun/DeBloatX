package com.example.data.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupItem(
    val appName: String,
    val packageName: String,
    val actionType: String,
    val safetyLevel: String,
    val timestamp: Long
)

@Serializable
data class BackupPayload(
    val app: String = "DeBloatX",
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val entries: List<BackupItem>
)

class HistoryRepository(
    private val dao: ActionHistoryDao
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val historyFlow: Flow<List<ActionHistoryEntity>> = dao.observeAll()

    suspend fun recordAction(
        appName: String,
        packageName: String,
        actionType: ActionType,
        safetyLevel: String
    ) {
        dao.insert(
            ActionHistoryEntity(
                appName = appName,
                packageName = packageName,
                actionType = actionType.name,
                safetyLevel = safetyLevel,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteEntry(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    suspend fun exportToJson(): String = withContext(Dispatchers.IO) {
        val current = dao.getAllSnapshot()
        val payload = BackupPayload(
            entries = current.map { entity ->
                BackupItem(
                    appName = entity.appName,
                    packageName = entity.packageName,
                    actionType = entity.actionType,
                    safetyLevel = entity.safetyLevel,
                    timestamp = entity.timestamp
                )
            }
        )
        json.encodeToString(payload)
    }

    suspend fun importFromJson(rawJson: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.decodeFromString<BackupPayload>(rawJson)
            val entities = payload.entries.map { item ->
                ActionHistoryEntity(
                    appName = item.appName,
                    packageName = item.packageName,
                    actionType = item.actionType,
                    safetyLevel = item.safetyLevel,
                    timestamp = item.timestamp
                )
            }
            if (entities.isNotEmpty()) {
                dao.insertAll(entities)
            }
            entities.size
        }
    }
}
