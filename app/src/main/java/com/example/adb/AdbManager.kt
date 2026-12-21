package com.example.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

class DeBloatXAdbConnectionManager(private val context: Context) : AbsAdbConnectionManager() {
    private val keyDir = File(context.filesDir, "adb_keys").apply { mkdirs() }
    private val privateKeyFile = File(keyDir, "adb_priv.key")
    private val certFile = File(keyDir, "adb_cert.der")

    private var cachedPrivateKey: PrivateKey? = null
    private var cachedCert: Certificate? = null

    init {
        api = Build.VERSION.SDK_INT
        loadOrCreateKeys()
    }

    private fun loadOrCreateKeys() {
        if (cachedPrivateKey != null && cachedCert != null) return

        // Muat kunci & sertifikat permanen dari penyimpanan internal jika sudah ada
        if (privateKeyFile.exists() && certFile.exists()) {
            try {
                val keyBytes = privateKeyFile.readBytes()
                val privKey = KeyFactory.getInstance("RSA")
                    .generatePrivate(PKCS8EncodedKeySpec(keyBytes))
                val cert = certFile.inputStream().use {
                    CertificateFactory.getInstance("X.509").generateCertificate(it)
                }
                cachedPrivateKey = privKey
                cachedCert = cert
                return
            } catch (_: Throwable) {
                // Jika file rusak, buat ulang
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val pair = kpg.generateKeyPair()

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
        val cert = JcaX509CertificateConverter().getCertificate(certBuilder.build(signer))

        cachedPrivateKey = pair.private
        cachedCert = cert

        runCatching {
            privateKeyFile.writeBytes(pair.private.encoded)
            certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey {
        loadOrCreateKeys()
        return cachedPrivateKey!!
    }

    override fun getCertificate(): Certificate {
        loadOrCreateKeys()
        return cachedCert!!
    }

    override fun getDeviceName(): String = "DeBloatX"
}

class AdbManager(private val context: Context) {
    private val mutex = Mutex()
    private val manager: AbsAdbConnectionManager by lazy {
        DeBloatXAdbConnectionManager(context.applicationContext)
    }

    private var lastHost: String = "127.0.0.1"
    private var lastPort: Int = 0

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
                lastHost = sanitizedHost
                lastPort = port
                manager.setHostAddress(sanitizedHost)
                manager.setTimeout(8, TimeUnit.SECONDS)
                val connected = manager.connect(sanitizedHost, port)
                if (!connected) {
                    val err = "Gagal terhubung ke $sanitizedHost:$port. Pastikan sudah di-pairing terlebih dahulu."
                    _connectionState.value = AdbConnectionState.Error(err)
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val model = runShellRaw("getprop ro.product.model").getOrDefault("Perangkat Android").trim()
                val androidVer = runShellRaw("getprop ro.build.version.release").getOrDefault("").trim()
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
            runShellWithReconnect(command)
        }
    }

    private fun runShellWithReconnect(command: String): Result<String> {
        if (!manager.isConnected && lastPort in 1..65535) {
            runCatching {
                manager.setHostAddress(lastHost)
                manager.connect(lastHost, lastPort)
            }
        }
        val firstTry = runShellRaw(command)
        if (firstTry.isSuccess) return firstTry

        // Auto-reconnect 1x dengan disconnect bersih & jeda 500ms agar socket adbd tidak macet
        if (lastPort in 1..65535) {
            val reconnected = runCatching {
                runCatching { manager.disconnect() }
                Thread.sleep(500)
                manager.setHostAddress(lastHost)
                manager.setTimeout(8, TimeUnit.SECONDS)
                manager.connect(lastHost, lastPort)
            }.getOrDefault(false)

            if (reconnected) {
                val secondTry = runShellRaw(command)
                if (secondTry.isSuccess) {
                    _connectionState.value = AdbConnectionState.Connected(
                        host = lastHost,
                        port = lastPort,
                        deviceInfo = "Terhubung Kembali"
                    )
                    return secondTry
                }
            }
        }

        _connectionState.value = AdbConnectionState.Error(
            "Koneksi ADB terputus: ${firstTry.exceptionOrNull()?.localizedMessage ?: "Stream closed"}"
        )
        return firstTry
    }

    private fun runShellRaw(command: String): Result<String> {
        if (!manager.isConnected) {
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
            runCatching { stream.close() }
            val out = outputStream.toString("UTF-8").trim()
            Result.success(out.ifEmpty { "OK" })
        } catch (e: Throwable) {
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
