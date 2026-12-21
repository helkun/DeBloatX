package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ActionHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class DeBloatXDatabase : RoomDatabase() {
    abstract fun actionHistoryDao(): ActionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: DeBloatXDatabase? = null

        fun getInstance(context: Context): DeBloatXDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DeBloatXDatabase::class.java,
                    "debloatx_vault.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
