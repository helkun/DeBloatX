package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.deBloatXDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "debloatx_prefs"
)

enum class ThemeMode {
    SYSTEM, DARK, LIGHT
}

data class UserPreferences(
    val lastHost: String = "127.0.0.1",
    val lastConnectPort: Int = 5555,
    val lastPairingPort: Int = 0,
    val autoReconnect: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK
)

class ConnectionPreferences(private val context: Context) {
    private object Keys {
        val LAST_HOST = stringPreferencesKey("last_host")
        val LAST_CONNECT_PORT = intPreferencesKey("last_connect_port")
        val LAST_PAIRING_PORT = intPreferencesKey("last_pairing_port")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<UserPreferences> = context.deBloatXDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val parsedTheme = ThemeMode.entries.find { it.name == rawTheme } ?: ThemeMode.DARK
        UserPreferences(
            lastHost = prefs[Keys.LAST_HOST] ?: "127.0.0.1",
            lastConnectPort = prefs[Keys.LAST_CONNECT_PORT] ?: 5555,
            lastPairingPort = prefs[Keys.LAST_PAIRING_PORT] ?: 0,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            themeMode = parsedTheme
        )
    }

    suspend fun saveConnectionEndpoint(host: String, connectPort: Int, pairingPort: Int = 0) {
        context.deBloatXDataStore.edit { prefs ->
            prefs[Keys.LAST_HOST] = host.trim().ifEmpty { "127.0.0.1" }
            if (connectPort in 1..65535) {
                prefs[Keys.LAST_CONNECT_PORT] = connectPort
            }
            if (pairingPort in 1..65535) {
                prefs[Keys.LAST_PAIRING_PORT] = pairingPort
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.deBloatXDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.deBloatXDataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }
}
