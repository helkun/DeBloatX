package com.example.adb

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class AdbManager(context: Context) {
    private val keyDir = File(context.filesDir, "adb_keys").apply { mkdirs() }
    private val privateKeyFile = File(keyDir, "adbkey")
    private val publicKeyFile = File(keyDir, "adbkey.pub")

    private val mutex = Mutex()
    private var dadbClient: Dadb? = null

    private val _connectionState = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    val connectionState: StateFlow<AdbConnectionState> = _connectionState.asStateFlow()

    private fun getOrCreateKeyPair(): AdbKeyPair {
        if (!privateKeyFile.exists() || !publicKeyFile.exists()) {
            AdbKeyPair.generate(privateKeyFile, publicKeyFile)
        }
        return AdbKeyPair.read(privateKeyFile, publicKeyFile)
    }

    suspend fun connect(host: String = "127.0.0.1", port: Int): Result<String> = withContext(Dispatchers.IO) {
        val sanitizedHost = host.trim().ifEmpty { "127.0.0.1" }
        if (port !in 1..65535) {
            val err = "Port tidak valid (1–65535)."
            _connectionState.value = AdbConnectionState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        mutex.withLock {
            closeInternal()
            _connectionState.value = AdbConnectionState.Connecting(sanitizedHost, port)
            try {
                // Quick TCP reachability check before ADB handshake so failures return fast
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(sanitizedHost, port), 3500)
                }

                val keyPair = getOrCreateKeyPair()
                val client = Dadb.create(
                    host = sanitizedHost,
                    port = port,
                    keyPair = keyPair
                )

                val probe = client.shell("getprop ro.product.model")
                val model = probe.output.trim().ifEmpty { "Perangkat Android" }
                val androidVer = runCatching {
                    client.shell("getprop ro.build.version.release").output.trim()
                }.getOrDefault("")
                val label = if (androidVer.isNotEmpty()) "$model (Android $androidVer)" else model

                dadbClient = client
                _connectionState.value = AdbConnectionState.Connected(
                    host = sanitizedHost,
                    port = port,
                    deviceInfo = label
                )
                Result.success(label)
            } catch (e: Exception) {
                closeInternal()
                val message = formatConnectionError(sanitizedHost, port, e)
                _connectionState.value = AdbConnectionState.Error(message)
                Result.failure(e)
            }
        }
    }

    /**
     * Checks reachability and TLS handshake on the Wireless Debugging pairing port.
     * Note: Android 11+ Wireless Debugging pairing uses TLS 1.3 + BoringSSL SPAKE2.
     * Pure-JVM `dadb` handles direct ADB TCP/shell connections once trusted/authorized.
     */
    suspend fun attemptPairingCheck(
        host: String = "127.0.0.1",
        pairingPort: Int,
        pairingCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifEmpty { "127.0.0.1" }
        val cleanCode = pairingCode.filter { it.isDigit() }
        if (pairingPort !in 1..65535) {
            val err = "Port pairing tidak valid (1–65535)."
            _connectionState.value = AdbConnectionState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        if (cleanCode.length != 6) {
            val err = "Kode pairing harus tepat 6 digit angka."
            _connectionState.value = AdbConnectionState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        _connectionState.value = AdbConnectionState.Pairing(cleanHost, pairingPort)
        try {
            // Ensure local ADB RSA keypair exists before pairing/connecting
            getOrCreateKeyPair()

            // Verify pairing TLS endpoint is reachable and responsive
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, trustAll, SecureRandom())

            sslContext.socketFactory.createSocket().use { socket ->
                socket.soTimeout = 4000
                socket.connect(InetSocketAddress(cleanHost, pairingPort), 4000)
                if (socket is javax.net.ssl.SSLSocket) {
                    socket.startHandshake()
                }
            }

            _connectionState.value = AdbConnectionState.Disconnected
            Result.success(
                "Port pairing TLS terdeteksi di $cleanHost:$pairingPort. " +
                    "Catatan: Pairing SPAKE2 penuh memerlukan izin perangkat/ADB TCP. " +
                    "Masukkan Port Koneksi ADB di bawah lalu ketuk Hubungkan Sekarang."
            )
        } catch (e: Exception) {
            val msg = "Tidak dapat menjangkau port pairing $cleanHost:$pairingPort. " +
                "Pastikan dialog \"Pasangkan dengan kode\" masih terbuka. (${e.localizedMessage ?: "Timeout"})"
            _connectionState.value = AdbConnectionState.Error(msg)
            Result.failure(e)
        }
    }

    suspend fun executeShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val client = dadbClient
                ?: return@withContext Result.failure(
                    IllegalStateException("Belum terhubung ke ADB. Hubungkan terlebih dahulu di menu Atur ADB.")
                )
            try {
                val response = client.shell(command)
                val output = buildString {
                    if (response.output.isNotBlank()) append(response.output.trim())
                    if (response.errorOutput.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(response.errorOutput.trim())
                    }
                }
                if (response.exitCode == 0) {
                    Result.success(output.ifEmpty { "OK" })
                } else {
                    Result.failure(
                        RuntimeException(
                            output.ifEmpty { "Perintah gagal (exit code ${response.exitCode})" }
                        )
                    )
                }
            } catch (e: Exception) {
                closeInternal()
                _connectionState.value = AdbConnectionState.Error(
                    "Koneksi ADB terputus: ${e.localizedMessage ?: "Socket closed"}"
                )
                Result.failure(e)
            }
        }
    }

    suspend fun uninstallForUser0(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        return executeShellCommand("pm uninstall -k --user 0 $safePkg").mapCatching { out ->
            if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                throw RuntimeException(out)
            }
            out
        }
    }

    suspend fun disableForUser0(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        return executeShellCommand("pm disable-user --user 0 $safePkg")
    }

    suspend fun restorePackage(packageName: String): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )
        val installResult = executeShellCommand("pm install-existing --user 0 $safePkg")
        if (installResult.isSuccess && !installResult.getOrNull().orEmpty().contains("Failure", ignoreCase = true)) {
            executeShellCommand("pm enable $safePkg")
            return installResult
        }
        return executeShellCommand("pm enable $safePkg")
    }

    suspend fun queryAllPackagesIncludingUninstalled(): Set<String> {
        val res = executeShellCommand("pm list packages -u")
        return res.getOrNull()
            ?.lineSequence()
            ?.mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun queryDisabledPackages(): Set<String> {
        val res = executeShellCommand("pm list packages -d")
        return res.getOrNull()
            ?.lineSequence()
            ?.mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeInternal()
            _connectionState.value = AdbConnectionState.Disconnected
        }
    }

    private fun closeInternal() {
        try {
            dadbClient?.close()
        } catch (_: Exception) {
            // Ignore close errors
        }
        dadbClient = null
    }

    private fun validatePackageName(pkg: String): String? {
        val trimmed = pkg.trim()
        val regex = Regex("^[a-zA-Z0-9._]+$")
        return trimmed.takeIf { it.isNotEmpty() && regex.matches(it) }
    }

    private fun formatConnectionError(host: String, port: Int, error: Exception): String {
        val raw = error.localizedMessage.orEmpty()
        return when {
            raw.contains("ECONNREFUSED", ignoreCase = true) || raw.contains("refused", ignoreCase = true) ->
                "Port $host:$port ditolak. Pastikan Debugging Nirkabel / ADB TCP aktif dan port sesuai."
            raw.contains("timed out", ignoreCase = true) || raw.contains("Timeout", ignoreCase = true) ->
                "Koneksi ke $host:$port waktu habis. Periksa kembali port koneksi ADB."
            raw.contains("auth", ignoreCase = true) || raw.contains("reject", ignoreCase = true) ->
                "Autentikasi ditolak oleh adbd. Izinkan kunci RSA perangkat atau gunakan port ADB yang sudah dipasangkan."
            else -> "Gagal terhubung ke $host:$port — ${raw.ifEmpty { error.javaClass.simpleName }}"
        }
    }
}
