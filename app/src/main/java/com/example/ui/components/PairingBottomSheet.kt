package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.adb.AdbConnectionState
import com.example.adb.DiscoveredAdbService
import com.example.adb.DiscoveredServiceType
import com.example.adb.PairingNotificationHelper
import com.example.data.prefs.UserPreferences
import com.example.ui.theme.LocalSafetyColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingBottomSheet(
    connectionState: AdbConnectionState,
    preferences: UserPreferences,
    discoveredServices: List<DiscoveredAdbService>,
    isScanning: Boolean,
    onDismiss: () -> Unit,
    onRescan: () -> Unit,
    onConnect: (host: String, port: Int) -> Unit,
    onTestPairing: (host: String, pairingPort: Int, code: String) -> Unit,
    onDisconnect: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val safety = LocalSafetyColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hostInput by remember(preferences.lastHost) { mutableStateOf(preferences.lastHost) }
    var pairingPortInput by remember(preferences.lastPairingPort) {
        mutableStateOf(if (preferences.lastPairingPort > 0) preferences.lastPairingPort.toString() else "")
    }
    var pairingCodeInput by remember { mutableStateOf("") }
    var connectPortInput by remember(preferences.lastConnectPort) {
        mutableStateOf(preferences.lastConnectPort.toString())
    }
    var notifFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val launchPairingNotification: () -> Unit = {
        val cleanHost = hostInput.trim().ifEmpty { "127.0.0.1" }
        val port = pairingPortInput.toIntOrNull() ?: 0
        val shown = PairingNotificationHelper.showPairingNotification(
            context = context,
            host = cleanHost,
            pairingPort = port
        )
        val feedback = if (shown) {
            true to "Notifikasi pairing dikirim! Buka Opsi Developer, tarik panel notifikasi, lalu ketuk \"Kirim Kode\"."
        } else {
            false to "Notifikasi diblokir. Aktifkan izin notifikasi DeBloatX di Pengaturan aplikasi."
        }
        notifFeedback = feedback
        onShowMessage(feedback.second)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchPairingNotification()
        } else {
            val msg = "Izin notifikasi ditolak. Izinkan notifikasi agar input kode pairing Direct Reply bisa muncul."
            notifFeedback = false to msg
            onShowMessage(msg)
        }
    }

    val triggerNotificationPairing: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchPairingNotification()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Koneksi Debugging Nirkabel",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "ADB lokal 127.0.0.1 • Tanpa Root & Shizuku",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Active Connection Status / Error Banner
            when (connectionState) {
                is AdbConnectionState.Connected -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = safety.safeBg,
                        border = BorderStroke(1.dp, safety.safeAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = safety.safeFg
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Terhubung: ${connectionState.deviceInfo}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = safety.safeFg
                                )
                                Text(
                                    text = "${connectionState.host}:${connectionState.port}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = safety.safeFg.copy(alpha = 0.85f)
                                )
                            }
                            TextButton(
                                onClick = onDisconnect,
                                modifier = Modifier.testTag("pairing_disconnect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = null,
                                    tint = safety.safeFg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Putuskan", color = safety.safeFg)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                is AdbConnectionState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = safety.vitalBg,
                        border = BorderStroke(1.dp, safety.vitalAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = safety.vitalFg,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = connectionState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = safety.vitalFg
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                else -> Unit
            }

            // 3-step Indonesian guidance
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = "Panduan Cepat Pairing",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    GuideStepRow(
                        number = "1",
                        text = "Buka Pengaturan → Opsi Developer → Debugging Nirkabel (Wireless Debugging)."
                    )
                    GuideStepRow(
                        number = "2",
                        text = "Aktifkan & pilih \"Pasangkan perangkat dengan kode penyambungan\"."
                    )
                    GuideStepRow(
                        number = "3",
                        text = "Masukkan Kode 6-digit & Port di sini (atau gunakan mode layar terpisah / split-screen)."
                    )

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }.onFailure {
                                context.startActivity(
                                    Intent(Settings.ACTION_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_dev_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeveloperMode,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Buka Opsi Developer")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // mDNS Auto-Discovery Section
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Radar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Deteksi Otomatis mDNS",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (isScanning) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                TextButton(
                    onClick = onRescan,
                    modifier = Modifier.testTag("rescan_nsd_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Pindai Ulang")
                }
            }

            if (discoveredServices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada layanan _adb-tls terdeteksi. Aktifkan Debugging Nirkabel atau isi port secara manual di bawah.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discoveredServices.forEach { svc ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    hostInput = svc.host
                                    if (svc.type == DiscoveredServiceType.PAIRING) {
                                        pairingPortInput = svc.port.toString()
                                    } else {
                                        connectPortInput = svc.port.toString()
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = svc.type.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${svc.host}:${svc.port}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = "Pakai",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Manual Inputs
            Text(
                text = "Input Manual",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text("IP Lokal") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("pairing_ip_input")
                )
                OutlinedTextField(
                    value = connectPortInput,
                    onValueChange = { connectPortInput = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port Koneksi") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("connect_port_input")
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pairingPortInput,
                    onValueChange = { pairingPortInput = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port Pairing") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pairing_port_input")
                )
                OutlinedTextField(
                    value = pairingCodeInput,
                    onValueChange = { pairingCodeInput = it.filter(Char::isDigit).take(6) },
                    label = { Text("Kode 6-Digit") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pairing_code_input")
                )
            }

            Spacer(Modifier.height(14.dp))

            // Tombol Pairing via Notifikasi (Direct Reply)
            FilledTonalButton(
                onClick = triggerNotificationPairing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("pairing_notification_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Pairing via Notifikasi")
            }

            notifFeedback?.let { (success, message) ->
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (success) safety.safeBg else safety.vitalBg,
                    border = BorderStroke(
                        1.dp,
                        (if (success) safety.safeAccent else safety.vitalAccent).copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (success) safety.safeFg else safety.vitalFg,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val port = pairingPortInput.toIntOrNull() ?: 0
                        onTestPairing(hostInput, port, pairingCodeInput)
                    },
                    enabled = pairingPortInput.isNotBlank() && pairingCodeInput.length == 6 &&
                        connectionState !is AdbConnectionState.Pairing,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("test_pairing_button")
                ) {
                    Text("Uji Pairing")
                }

                Button(
                    onClick = {
                        val port = connectPortInput.toIntOrNull() ?: 5555
                        onConnect(hostInput, port)
                    },
                    enabled = connectPortInput.isNotBlank() &&
                        connectionState !is AdbConnectionState.Connecting,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("connect_adb_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cable,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Hubungkan")
                }
            }
        }
    }
}

@Composable
private fun GuideStepRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}
