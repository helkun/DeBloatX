package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.adb.AdbConnectionState
import com.example.scanner.SafetyLevel
import com.example.ui.theme.LocalSafetyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object AppIconCache {
    val cache = LruCache<String, ImageBitmap>(180)
}

@Composable
fun AppIconImage(
    packageName: String,
    contentDescription: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(AppIconCache.cache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    drawableToBitmap(drawable, 112).asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconCache.cache.put(packageName, loaded)
                bitmap = loaded
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.58f)
            )
        }
    }
}

private fun drawableToBitmap(drawable: Drawable, targetPx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return Bitmap.createScaledBitmap(drawable.bitmap, targetPx, targetPx, true)
    }
    val bitmap = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

@Composable
fun ConnectionStatusChip(
    state: AdbConnectionState,
    onChipClick: () -> Unit,
    onReconnectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safety = LocalSafetyColors.current
    val dotColor by animateColorAsState(
        targetValue = when (state) {
            is AdbConnectionState.Connected -> safety.safeAccent
            is AdbConnectionState.Connecting, is AdbConnectionState.Pairing -> safety.cautionAccent
            is AdbConnectionState.Error -> safety.vitalAccent
            is AdbConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "status_dot"
    )
    val bgColor = when (state) {
        is AdbConnectionState.Connected -> safety.safeBg
        is AdbConnectionState.Connecting, is AdbConnectionState.Pairing -> safety.cautionBg
        is AdbConnectionState.Error -> safety.vitalBg
        is AdbConnectionState.Disconnected -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = when (state) {
        is AdbConnectionState.Connected -> safety.safeFg
        is AdbConnectionState.Connecting, is AdbConnectionState.Pairing -> safety.cautionFg
        is AdbConnectionState.Error -> safety.vitalFg
        is AdbConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = when (state) {
        is AdbConnectionState.Connected -> "Terhubung ADB"
        is AdbConnectionState.Connecting -> "Menghubungkan…"
        is AdbConnectionState.Pairing -> "Pairing…"
        is AdbConnectionState.Error -> "Gagal ADB"
        is AdbConnectionState.Disconnected -> "Belum Terhubung"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = bgColor,
            border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f)),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onChipClick)
                .testTag("adb_status_chip")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (state is AdbConnectionState.Connecting || state is AdbConnectionState.Pairing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = dotColor,
                        modifier = Modifier.size(10.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!state.isConnected && state !is AdbConnectionState.Connecting) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onReconnectClick)
                    .testTag("adb_reconnect_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Sambung ulang ADB",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SafetyBadge(
    level: SafetyLevel,
    modifier: Modifier = Modifier
) {
    val safety = LocalSafetyColors.current
    val (bg, fg, icon) = when (level) {
        SafetyLevel.SAFE -> Triple(safety.safeBg, safety.safeFg, Icons.Rounded.CheckCircle)
        SafetyLevel.CAUTION -> Triple(safety.cautionBg, safety.cautionFg, Icons.Rounded.WarningAmber)
        SafetyLevel.VITAL -> Triple(safety.vitalBg, safety.vitalFg, Icons.Rounded.Shield)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = level.labelId,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = level.labelId,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "-"
    val df = DecimalFormat("#.#")
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        "${df.format(mb)} MB"
    } else {
        "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

fun formatTimestampId(millis: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.forLanguageTag("id-ID"))
    return sdf.format(Date(millis))
}

@Composable
fun safetyAccentColor(level: SafetyLevel): Color {
    val safety = LocalSafetyColors.current
    return when (level) {
        SafetyLevel.SAFE -> safety.safeAccent
        SafetyLevel.CAUTION -> safety.cautionAccent
        SafetyLevel.VITAL -> safety.vitalAccent
    }
}
