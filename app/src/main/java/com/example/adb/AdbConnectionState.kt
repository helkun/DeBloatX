package com.example.adb

sealed class AdbConnectionState {
    data object Disconnected : AdbConnectionState()
    data class Pairing(val host: String, val port: Int) : AdbConnectionState()
    data class Connecting(val host: String, val port: Int) : AdbConnectionState()
    data class Connected(
        val host: String,
        val port: Int,
        val deviceInfo: String = "Localhost ADB"
    ) : AdbConnectionState()

    data class Error(val message: String) : AdbConnectionState()

    val isConnected: Boolean
        get() = this is Connected
}

enum class DiscoveredServiceType(val serviceType: String, val label: String) {
    PAIRING("_adb-tls-pairing._tcp.", "Port Pairing"),
    CONNECT("_adb-tls-connect._tcp.", "Port Koneksi")
}

data class DiscoveredAdbService(
    val serviceName: String,
    val type: DiscoveredServiceType,
    val host: String,
    val port: Int
)
