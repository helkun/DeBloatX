package com.example.adb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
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
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun showPairingNotification(
        context: Context,
        host: String,
        pairingPort: Int
    ) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val remoteInput = RemoteInput.Builder(KEY_PAIRING_INPUT)
            .setLabel("Kode 6-digit (atau: port kode)")
            .build()

        val replyIntent = Intent(context, PairingReplyReceiver::class.java).apply {
            action = ACTION_REPLY_PAIRING
            putExtra(EXTRA_HOST, host)
            putExtra(EXTRA_PAIRING_PORT, pairingPort)
        }

        // Direct Reply WAJIB FLAG_MUTABLE pada Android 12+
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

        val portHint = if (pairingPort in 1..65535) "Port $pairingPort" else "Isi: port kode"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Pairing DeBloatX ($portHint)")
            .setContentText("Tarik & ketuk Kirim Kode untuk memasukkan 6-digit pairing.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(false)
            .setAutoCancel(false)
            .addAction(action)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    fun updateStatus(context: Context, title: String, message: String, isError: Boolean = false) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(
                if (isError) android.R.drawable.stat_notify_error
                else android.R.drawable.stat_sys_download_done
            )
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
    }
}
