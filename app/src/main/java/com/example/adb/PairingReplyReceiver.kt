package com.example.adb

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.example.DeBloatXApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PairingReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PairingNotificationHelper.ACTION_REPLY_PAIRING) return

        val results = RemoteInput.getResultsFromIntent(intent) ?: return
        val rawInput = results.getCharSequence(PairingNotificationHelper.KEY_PAIRING_INPUT)
            ?.toString()
            ?.trim()
            .orEmpty()

        val host = intent.getStringExtra(PairingNotificationHelper.EXTRA_HOST)
            ?.ifBlank { "127.0.0.1" } ?: "127.0.0.1"
        val defaultPort = intent.getIntExtra(PairingNotificationHelper.EXTRA_PAIRING_PORT, 0)

        // Dukung format "38401 495995" (port + kode) atau langsung "495995"
        val tokens = rawInput.split(Regex("\\s+|:")).filter { it.isNotBlank() }
        val (pairingPort, pairingCode) = when {
            tokens.size >= 2 -> (tokens[0].toIntOrNull() ?: defaultPort) to tokens[1]
            tokens.size == 1 -> defaultPort to tokens[0]
            else -> defaultPort to ""
        }

        if (pairingPort !in 1..65535 || pairingCode.filter { it.isDigit() }.length != 6) {
            PairingNotificationHelper.updateStatus(
                context = context,
                title = "Format Pairing Salah",
                message = "Ketik kode 6-digit atau format: <port> <kode> (contoh: 38401 495995)",
                isError = true
            )
            return
        }

        PairingNotificationHelper.updateStatus(
            context = context,
            title = "Memproses Pairing...",
            message = "Menyandingkan ke $host:$pairingPort"
        )

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? DeBloatXApp
                val adbManager = app?.adbManager ?: AdbManager(context.applicationContext)
                app?.preferences?.saveConnectionEndpoint(
                    host = host,
                    connectPort = 0,
                    pairingPort = pairingPort
                )

                val result = adbManager.attemptPairingCheck(
                    host = host,
                    pairingPort = pairingPort,
                    pairingCode = pairingCode
                )
                if (result.isSuccess) {
                    PairingNotificationHelper.updateStatus(
                        context = context,
                        title = "Pairing Berhasil!",
                        message = "Buka DeBloatX lalu ketuk Hubungkan."
                    )
                } else {
                    PairingNotificationHelper.updateStatus(
                        context = context,
                        title = "Pairing Gagal",
                        message = result.exceptionOrNull()?.localizedMessage
                            ?: "Periksa kembali port & kode 6-digit.",
                        isError = true
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
