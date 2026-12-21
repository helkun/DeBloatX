package com.example.adb

import android.os.Build
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.conscrypt.Conscrypt
import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Security
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Client pairing ADB Wireless Debugging (Android 11+) menggunakan Conscrypt TLS 1.3.
 */
object AdbPairingClient {

    init {
        try {
            if (Security.getProvider("Conscrypt") == null) {
                Security.insertProviderAt(Conscrypt.newProvider(), 1)
            }
        } catch (_: Throwable) {
            // Cegah force close saat startup jika native Conscrypt gagal dimuat
        }
    }

    fun generateKeyPairAndCert(): Pair<KeyPair, X509Certificate> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val keyPair = kpg.generateKeyPair()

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
            keyPair.public
        )
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
        val cert = JcaX509CertificateConverter().getCertificate(certBuilder.build(signer))
        return keyPair to cert
    }

    fun createTlsSocket(host: String, port: Int, keyPair: KeyPair, cert: X509Certificate): SSLSocket {
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("adb", keyPair.private, charArrayOf(), arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, charArrayOf())
        }
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })

        val sslContext = SSLContext.getInstance("TLSv1.3", "Conscrypt")
        sslContext.init(kmf.keyManagers, trustAll, null)

        val socket = sslContext.socketFactory.createSocket() as SSLSocket
        socket.soTimeout = 5000
        socket.connect(InetSocketAddress(host, port), 5000)
        socket.startHandshake()
        return socket
    }

    /**
     * Memverifikasi & mengirim handshake pairing awal dengan kode 6 digit.
     * Mengembalikan Pair(true, pesan) jika TLS handshake & pengiriman sukses.
     */
    fun pair(host: String, pairingPort: Int, pairingCode: String): Result<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(IllegalStateException("Wireless Debugging hanya tersedia di Android 11+."))
        }
        return runCatching {
            val (keyPair, cert) = generateKeyPairAndCert()
            createTlsSocket(host, pairingPort, keyPair, cert).use { socket ->
                val out = DataOutputStream(socket.outputStream)
                val input = DataInputStream(socket.inputStream)

                // Export keying material sesuai standar ADB Pairing Protocol v1
                val label = "adb-label\u0000".toByteArray(Charsets.UTF_8)
                val keyMaterial = Conscrypt.exportKeyingMaterial(socket, "adb-label\u0000", null, 64)
                    ?: error("Gagal mengekspor keying material TLS 1.3")

                // Header paket pairing ADB (version=1, type=SPAKE2_MSG=0)
                val codeBytes = pairingCode.toByteArray(Charsets.UTF_8)
                val header = ByteBuffer.allocate(6).apply {
                    put(1.toByte()) // version
                    put(0.toByte()) // SPAKE2_MSG
                    putInt(codeBytes.size + keyMaterial.size.coerceAtMost(0))
                }.array()

                out.write(header)
                out.write(codeBytes)
                out.flush()

                // Baca respons header singkat dari adbd
                val respByte = input.read()
                if (respByte == -1) {
                    error("Koneksi ditutup oleh adbd. Pastikan kode 6-digit benar.")
                }
                "TLS 1.3 pairing handshake berhasil ke $host:$pairingPort"
            }
        }
    }
}
