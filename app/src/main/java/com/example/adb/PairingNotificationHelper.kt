package com.example.adb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput

object PairingNotificationHelper {
    const val CHANNEL_ID = "debloatx_pairing_channel"
    const val NOTIFICATION_ID = 7001
    const val ACTION_REPLY_PAIRING = "com.example.adb.ACTION_REPLY_PAIRING"
    const val KEY_PAIRING_INPUT = "key_pairing_input"

    const val EXTRA_HOST = "extra_host"
    const val EXTRA_PAIRING_PORT = "extra_pairing_port"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pairing Debugging Nirkabel",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Input kode pairing 6-digit ADB langsung dari notifikasi"
                enableVibration(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun showPairingNotification(
        context: Context,
        host: String,
        pairingPort: Int
    ): Boolean {
        ensureChannel(context)
        val nmCompat = NotificationManagerCompat.from(context)
        if (!nmCompat.areNotificationsEnabled()) {
            return false
        }

        val cleanHost = host.trim().ifEmpty { "127.0.0.1" }
        val remoteInput = RemoteInput.Builder(KEY_PAIRING_INPUT)
            .setLabel("Kode 6-digit (atau: port kode)")
            .build()

        val replyIntent = Intent(context, PairingReplyReceiver::class.java).apply {
            action = ACTION_REPLY_PAIRING
            putExtra(EXTRA_HOST, cleanHost)
            putExtra(EXTRA_PAIRING_PORT, pairingPort)
        }

        // Direct Reply WAJIB FLAG_MUTABLE pada Android 12+ (API 31+)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            replyIntent,
            flags
        )

        val action = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Kirim Kode",
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .build()

        val portHint = if (pairingPort in 1..65535) "Port $pairingPort" else "Format: port kode"
        val bodyText = if (pairingPort in 1..65535) {
            "Tarik notifikasi & ketuk \"Kirim Kode\" untuk memasukkan kode 6-digit."
        } else {
            "Tarik notifikasi & ketuk \"Kirim Kode\", lalu isi: <port> <kode> (cth: 38401 495995)."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Pairing DeBloatX ($portHint)")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setOngoing(false)
            .setAutoCancel(false)
            .addAction(action)
            .build()

        return try {
            nmCompat.notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun updateStatus(context: Context, title: String, message: String, isError: Boolean = false) {
        ensureChannel(context)
        val nmCompat = NotificationManagerCompat.from(context)
        if (!nmCompat.areNotificationsEnabled()) return

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(
                if (isError) android.R.drawable.stat_notify_error
                else android.R.drawable.stat_sys_download_done
            )
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .build()

        runCatching {
            nmCompat.notify(NOTIFICATION_ID, notification)
        }
    }
}
