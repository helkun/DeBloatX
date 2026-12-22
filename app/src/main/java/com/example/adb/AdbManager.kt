package com.example.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import java.io.EOFException
import java.io.File
import java.io.IOException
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

    @Volatile
    private var lastHost: String = "127.0.0.1"

    @Volatile
    private var lastPort: Int = 0

    @Volatile
    private var lastDeviceInfo: String = "Localhost ADB"

    private val _connectionState = MutableStateFlow<AdbConnectionState>(AdbConnectionState.Disconnected)
    val connectionState: StateFlow<AdbConnectionState> = _connectionState.asStateFlow()

    private val _isReconnecting = MutableStateFlow(false)
    val isReconnecting: StateFlow<Boolean> = _isReconnecting.asStateFlow()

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
                runCatching { manager.disconnect() }
                manager.setHostAddress(sanitizedHost)
                manager.setTimeout(10, TimeUnit.SECONDS)
                val connected = manager.connect(sanitizedHost, port)
                if (!connected) {
                    val err = "Gagal terhubung ke $sanitizedHost:$port. Pastikan sudah di-pairing terlebih dahulu."
                    _connectionState.value = AdbConnectionState.Error(err)
                    return@withContext Result.failure(IllegalStateException(err))
                }

                val model = runShellRaw("getprop ro.product.model", allowEarlyCloseAsSuccess = true)
                    .getOrDefault("Perangkat Android")
                    .trim()
                    .ifEmpty { "Perangkat Android" }
                val androidVer = runShellRaw("getprop ro.build.version.release", allowEarlyCloseAsSuccess = true)
                    .getOrDefault("")
                    .trim()
                val label = if (androidVer.isNotEmpty()) "$model (Android $androidVer)" else model
                lastDeviceInfo = label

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
            lastHost = cleanHost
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

    private suspend fun runShellWithReconnect(command: String): Result<String> {
        val isPmMutation = isMutatingPackageCommand(command)

        // Jika socket terdeteksi putus sebelum eksekusi, coba reconnect bersih terlebih dahulu
        if (!manager.isConnected && lastPort in 1..65535) {
            if (reconnectLocked()) {
                markConnectedState()
            }
        }

        val firstTry = runShellRaw(command, allowEarlyCloseAsSuccess = true)
        if (firstTry.isSuccess) {
            // Pastikan status tetap Connected setelah perintah berhasil (atau reconnect diam-diam bila adbd menutup stream)
            if (manager.isConnected) {
                markConnectedState()
            } else if (lastPort in 1..65535 && reconnectLocked()) {
                markConnectedState()
            }
            return firstTry
        }

        // Auto-reconnect 1x dengan disconnect bersih & jeda singkat agar socket adbd (terutama Infinix XOS) pulih
        if (lastPort in 1..65535) {
            val reconnected = reconnectLocked()
            if (reconnected) {
                markConnectedState()
                val secondTry = runShellRaw(command, allowEarlyCloseAsSuccess = true)
                if (secondTry.isSuccess) {
                    if (manager.isConnected) {
                        markConnectedState()
                    }
                    return secondTry
                }
                // Jika perintah mutasi pm gagal akibat stream ditutup dini setelah reconnect sukses,
                // tetap pertahankan status Connected bila socket sebenarnya hidup.
                val secondErr = secondTry.exceptionOrNull()
                if (isPmMutation && manager.isConnected && secondErr != null && isBenignStreamClose(secondErr)) {
                    markConnectedState()
                    return Result.success("OK")
                }
                if (manager.isConnected) {
                    markConnectedState()
                } else {
                    _connectionState.value = AdbConnectionState.Error(
                        "Koneksi ADB terputus: ${secondErr?.localizedMessage ?: "Stream closed"}"
                    )
                }
                return secondTry
            }
        }

        val firstErr = firstTry.exceptionOrNull()
        _connectionState.value = AdbConnectionState.Error(
            "Koneksi ADB terputus: ${firstErr?.localizedMessage ?: "Stream closed"}"
        )
        return firstTry
    }

    private suspend fun reconnectLocked(): Boolean {
        if (lastPort !in 1..65535) return false
        _isReconnecting.value = true
        return try {
            runCatching { manager.disconnect() }
            delay(600L)
            manager.setHostAddress(lastHost)
            manager.setTimeout(10, TimeUnit.SECONDS)
            val ok = runCatching { manager.connect(lastHost, lastPort) }.getOrDefault(false)
            if (ok) {
                markConnectedState()
            }
            ok
        } finally {
            _isReconnecting.value = false
        }
    }

    private fun markConnectedState() {
        val current = _connectionState.value
        val label = if (current is AdbConnectionState.Connected && current.deviceInfo.isNotBlank()) {
            current.deviceInfo
        } else {
            lastDeviceInfo.ifBlank { "Terhubung Kembali" }
        }
        if (lastPort in 1..65535) {
            _connectionState.value = AdbConnectionState.Connected(
                host = lastHost,
                port = lastPort,
                deviceInfo = label
            )
        }
    }

    private fun runShellRaw(
        command: String,
        allowEarlyCloseAsSuccess: Boolean
    ): Result<String> {
        if (!manager.isConnected) {
            return Result.failure(IllegalStateException("Belum terhubung ke ADB."))
        }

        var stream: AdbStream? = null
        val outputStream = ByteArrayOutputStream()
        var benignCloseError: Throwable? = null

        return try {
            stream = manager.openStream("shell:$command")
            val input = stream.openInputStream()
            val buffer = ByteArray(4096)
            try {
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (read > 0) {
                        outputStream.write(buffer, 0, read)
                    }
                }
            } catch (e: Throwable) {
                // Infinix XOS (Android 12+) sering menutup AdbStream secara dini tepat setelah output dikirim
                if (allowEarlyCloseAsSuccess && (outputStream.size() > 0 || isBenignStreamClose(e))) {
                    benignCloseError = e
                } else {
                    throw e
                }
            } finally {
                runCatching { input.close() }
            }

            val out = outputStream.toString("UTF-8").trim()
            if (out.isNotEmpty()) {
                Result.success(out)
            } else if (benignCloseError == null || isMutatingPackageCommand(command)) {
                Result.success("OK")
            } else {
                // Untuk perintah query tanpa output yang terpotong stream close, biarkan pemanggil memutuskan reconnect
                Result.failure(benignCloseError)
            }
        } catch (e: Throwable) {
            val partial = outputStream.toString("UTF-8").trim()
            if (allowEarlyCloseAsSuccess && partial.isNotEmpty() && isBenignStreamClose(e)) {
                Result.success(partial)
            } else {
                Result.failure(e)
            }
        } finally {
            runCatching { stream?.close() }
        }
    }

    private fun isBenignStreamClose(error: Throwable): Boolean {
        if (error is EOFException) return true
        val msg = error.message.orEmpty().lowercase()
        return msg.contains("stream closed") ||
            msg.contains("socket closed") ||
            msg.contains("broken pipe") ||
            msg.contains("eof") ||
            msg.contains("closed") ||
            (error is IOException && msg.contains("reset"))
    }

    private fun isMutatingPackageCommand(command: String): Boolean {
        val normalized = command.trim().lowercase()
        return normalized.startsWith("pm uninstall") ||
            normalized.startsWith("pm disable") ||
            normalized.startsWith("pm enable") ||
            normalized.startsWith("pm install-existing")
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
        return executeShellCommand("pm disable-user --user 0 $safePkg").mapCatching { out ->
            if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                throw RuntimeException(out)
            }
            out
        }
    }

    /**
     * Memulihkan aplikasi dengan aman (ramah Infinix XOS / Android 12+):
     * - Jika aplikasi hanya "Dibekukan" (disabled, masih terpasang), cukup jalankan `pm enable <pkg>`.
     * - Jika status tidak diketahui, cek terlebih dahulu via `pm path <pkg>`.
     * - Hindari memanggil `pm install-existing` dan `pm enable` beruntun tanpa jeda agar `adbd` tidak menutup stream.
     */
    suspend fun restorePackage(
        packageName: String,
        isDisabledOnly: Boolean = false,
        isUninstalledForUser0: Boolean = false
    ): Result<String> {
        val safePkg = validatePackageName(packageName) ?: return Result.failure(
            IllegalArgumentException("Nama package tidak valid: $packageName")
        )

        // Jalur cepat untuk aplikasi yang hanya berstatus Dibekukan (disabled)
        if (isDisabledOnly && !isUninstalledForUser0) {
            return executeShellCommand("pm enable $safePkg").mapCatching { out ->
                if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                    throw RuntimeException(out)
                }
                out
            }
        }

        // Jika status belum diketahui secara pasti, periksa apakah APK masih terpasang untuk User 0
        val shouldInstallExisting = if (isUninstalledForUser0) {
            true
        } else {
            val pathCheck = executeShellCommand("pm path $safePkg").getOrDefault("")
            !pathCheck.contains("package:", ignoreCase = true)
        }

        if (!shouldInstallExisting) {
            delay(250L)
            return executeShellCommand("pm enable $safePkg").mapCatching { out ->
                if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                    throw RuntimeException(out)
                }
                out
            }
        }

        // Aplikasi memang uninstalled-for-user-0: jalankan `pm install-existing` terlebih dahulu
        val installResult = executeShellCommand("pm install-existing --user 0 $safePkg")
        val installOut = installResult.getOrNull().orEmpty()
        val installSucceeded = installResult.isSuccess &&
            !installOut.contains("Failure", ignoreCase = true) &&
            !installOut.contains("Exception", ignoreCase = true) &&
            !installOut.contains("does not exist", ignoreCase = true)

        if (installSucceeded) {
            // Beri jeda agar PackageManager & adbd selesai menyinkronkan status sebelum best-effort enable
            delay(450L)
            runCatching {
                executeShellCommand("pm enable $safePkg")
            }
            return Result.success(installOut.ifEmpty { "Package $safePkg installed" })
        }

        // Fallback apabila ternyata package sudah ada namun sedang disabled
        delay(350L)
        return executeShellCommand("pm enable $safePkg").mapCatching { out ->
            if (out.contains("Failure", ignoreCase = true) || out.contains("Exception", ignoreCase = true)) {
                throw RuntimeException(out)
            }
            out
        }
    }

    suspend fun queryAllPackagesIncludingUninstalledResult(): Result<Set<String>> {
        return executeShellCommand("pm list packages -u").map { out ->
            out.lineSequence()
                .mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
                .toSet()
        }
    }

    suspend fun queryDisabledPackagesResult(): Result<Set<String>> {
        return executeShellCommand("pm list packages -d").map { out ->
            out.lineSequence()
                .mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotEmpty() } }
                .toSet()
        }
    }

    suspend fun queryAllPackagesIncludingUninstalled(): Set<String> =
        queryAllPackagesIncludingUninstalledResult().getOrDefault(emptySet())

    suspend fun queryDisabledPackages(): Set<String> =
        queryDisabledPackagesResult().getOrDefault(emptySet())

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
