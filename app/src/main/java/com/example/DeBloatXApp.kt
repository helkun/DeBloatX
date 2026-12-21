package com.example

import android.app.Application
import com.example.adb.AdbDiscoveryManager
import com.example.adb.AdbManager
import com.example.data.db.DeBloatXDatabase
import com.example.data.db.HistoryRepository
import com.example.data.prefs.ConnectionPreferences
import com.example.scanner.AppScanner

class DeBloatXApp : Application() {
    lateinit var database: DeBloatXDatabase
        private set
    lateinit var historyRepository: HistoryRepository
        private set
    lateinit var preferences: ConnectionPreferences
        private set
    lateinit var adbManager: AdbManager
        private set
    lateinit var discoveryManager: AdbDiscoveryManager
        private set
    lateinit var appScanner: AppScanner
        private set

    override fun onCreate() {
        super.onCreate()
        database = DeBloatXDatabase.getInstance(this)
        historyRepository = HistoryRepository(database.actionHistoryDao())
        preferences = ConnectionPreferences(this)
        adbManager = AdbManager(this)
        discoveryManager = AdbDiscoveryManager(this)
        appScanner = AppScanner(this)
    }
}
