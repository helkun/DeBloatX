package com.example.adb

import android.content.Context
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Date
import java.util.concurrent.TimeUnit

class DeBloatXAdbConnectionManager(private val context: Context) : AbsAdbConnectionManager() {
    private val keyDir = File(context.filesDir, "adb_keys").apply { mkdirs() }
    private val privateKeyFile = File(keyDir, "priv.key")
    private val certFile = File(keyDir, "cert.pem")

    private var cachedPrivateKey: PrivateKey? = null
    private var cachedCert: Certificate? = null

    init {
        api = android.os.Build.VERSION.SDK_INT
        loadOrCreateKeys()
    }

    private fun loadOrCreateKeys() {
        if (cachedPrivateKey != null && cachedCert != null) return
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val pair = kpg.generateKeyPair()
        cachedPrivateKey = pair.private

        val now = System.currentTimeMillis()
        val startDate = Date(now - 24L * 60 * 60 * 1000)
        val endDate = Date(now + 3650L * 24 * 60 * 60 * 1000)
        val dn = X500Name("CN=DeBloatX, O=Helkun Studio, C=ID")
        val certBuilder = JcaX509v3CertificateBuilder(
            dn,
            BigInteger.valueOf(now),
            startDate,
            endDate,
            dn,
            pair.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(pair.private)
        cachedCert = JcaX509CertificateConverter().getCertificate(certBuilder.build(signer))
    }

    override fun getPrivateKey(): PrivateKey {
        loadOrCreateKeys()
        return cachedPrivateKey!!
    }

    override fun getCertificate(): Certificate {
        return cachedCert ?: error("Certificate belum tersedia")
    }

    override fun getDeviceName(): String = "DeBloatX"
}

class AdbManager(private val context: Context) {
    private val mutex = Mutex()
    private val manager: AbsAdbConnectionManager by lazy {
        DeBloatXAdbConnectionManager(context.applicationContext)
    }

    private val _connectionState = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    val connectionState: StateFlow<AdbConnectionState> = _connectionState.asStateFlow()

    suspend fun connect(host: String = "127.0.0.1", port: Int): Result<String> = withContext(Dispatchers.IO) {
        val sanitizedHost = host.trim().ifEmpty { "127.0.0.1" }
        if (port !in 1..65535) {
            val err = "Port tidak valid (1–65535)."
            _connectionState.value = AdbConnectionState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        mutex.withLock {
            _connectionState.value = AdbConnectionState.Connecting(sanitizedHost, port)
            try {
                manager.setHostAddress(sanitizedHost)
                manager.setTimeout(5, TimeUnit.SECONDS)
                val connected = manager.connect(sanitizedHost, port)
                if (!connected) {
                    val err = "Gagal terhubung ke $sanitizedHost:$port. Pastikan sudah di-pairing terlebih dahulu."
                    _connectionState.value = AdbConnectionState.Error(err)
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val model = runShellInternal("getprop ro.product.model").getOrDefault("Perangkat Android").trim()
                val androidVer = runShellInternal("getprop ro.build.version.release").getOrDefault("").trim()
                val label = if (androidVer.isNotEmpty()) "$model (Android $androidVer)" else model

                _connectionState.value = AdbConnectionState.Connected(
                    host = sanitizedHost,
                    port = port,
                    deviceInfo = label
                )
                Result.success(label)
            } catch (e: Throwable) {
                val msg = "Gagal terhubung ke $sanitizedHost:$port — ${e.localizedMessage ?: e.javaClass.simpleName}"
                _connectionState.value = AdbConnectionState.Error(msg)
                Result.failure(e)
            }
        }
    }

    /**
     * Pairing Wireless Debugging Android 11+ (SPAKE2 + TLS 1.3) menggunakan LibADB-Android.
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
            manager.setHostAddress(cleanHost)
            val paired = manager.pair(cleanHost, pairingPort, cleanCode)
            if (paired) {
                _connectionState.value = AdbConnectionState.Disconnected
                Result.success("Pairing berhasil! Sekarang ketuk tombol Hubungkan.")
            } else {
                val err = "Pairing ditolak oleh perangkat. Pastikan kode 6-digit & port pairing masih aktif."
                _connectionState.value = AdbConnectionState.Error(err)
                Result.failure(IllegalStateException(err))
            }
        } catch (e: Throwable) {
            val msg = "Pairing gagal: ${e.localizedMessage ?: e.javaClass.simpleName}"
            _connectionState.value = AdbConnectionState.Error(msg)
            Result.failure(e)
        }
    }

    suspend fun executeShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runShellInternal(command)
        }
    }

    private fun runShellInternal(command: String): Result<String> {
        if (!manager.isConnected) {
            _connectionState.value = AdbConnectionState.Disconnected
            return Result.failure(IllegalStateException("Belum terhubung ke ADB."))
        }
        return try {
            val stream: AdbStream = manager.openStream("shell:$command")
            val outputStream = ByteArrayOutputStream()
            stream.openInputStream().use { input ->
                val buffer = ByteArray(4096)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    outputStream.write(buffer, 0, read)
                }
            }
            stream.close()
            val out = outputStream.toString("UTF-8").trim()
            Result.success(out.ifEmpty { "OK" })
        } catch (e: Throwable) {
            _connectionState.value = AdbConnectionState.Error(
                "Koneksi ADB terputus: ${e.localizedMessage ?: "Stream closed"}"
            )
            Result.failure(e)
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
            runCatching { manager.disconnect() }
            _connectionState.value = AdbConnectionState.Disconnected
        }
    }

    private fun validatePackageName(pkg: String): String? {
        val trimmed = pkg.trim()
        val regex = Regex("^[a-zA-Z0-9._]+$")
        return trimmed.takeIf { it.isNotEmpty() && regex.matches(it) }
    }
}
