package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SafetyColors(
    val safeBg: Color,
    val safeFg: Color,
    val safeAccent: Color,
    val cautionBg: Color,
    val cautionFg: Color,
    val cautionAccent: Color,
    val vitalBg: Color,
    val vitalFg: Color,
    val vitalAccent: Color,
    val isDark: Boolean
)

val LocalSafetyColors = staticCompositionLocalOf {
    SafetyColors(
        safeBg = SafetyEmeraldSoftDark,
        safeFg = SafetyEmeraldTextDark,
        safeAccent = SafetyEmerald,
        cautionBg = SafetyAmberSoftDark,
        cautionFg = SafetyAmberTextDark,
        cautionAccent = SafetyAmber,
        vitalBg = SafetyCoralSoftDark,
        vitalFg = SafetyCoralTextDark,
        vitalAccent = SafetyCoral,
        isDark = true
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = CyanElectricDark,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = CyanContainerDark,
    onPrimaryContainer = Color(0xFF67E8F9),
    secondary = SafetyEmerald,
    onSecondary = Color.White,
    secondaryContainer = SafetyEmeraldSoftDark,
    onSecondaryContainer = SafetyEmeraldTextDark,
    tertiary = SafetyAmber,
    onTertiary = Color.White,
    error = SafetyCoral,
    onError = Color.White,
    errorContainer = SafetyCoralSoftDark,
    onErrorContainer = SafetyCoralTextDark,
    background = SlateBgDark,
    onBackground = SlateTextPrimaryDark,
    surface = SlateBgDark,
    onSurface = SlateTextPrimaryDark,
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = SlateTextSecondaryDark,
    surfaceContainerLowest = Color(0xFF0B1120),
    surfaceContainerLow = Color(0xFF141E30),
    surfaceContainer = SlateSurfaceDark,
    surfaceContainerHigh = Color(0xFF243044),
    surfaceContainerHighest = Color(0xFF2E3C54),
    outline = SlateOutlineDark,
    outlineVariant = Color(0xFF1E293B)
)

private val LightColorScheme = lightColorScheme(
    primary = CyanElectricLight,
    onPrimary = Color.White,
    primaryContainer = CyanContainerLight,
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = SafetyEmerald,
    onSecondary = Color.White,
    secondaryContainer = SafetyEmeraldSoftLight,
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = SafetyAmber,
    onTertiary = Color.White,
    error = SafetyCoral,
    onError = Color.White,
    errorContainer = SafetyCoralSoftLight,
    onErrorContainer = Color(0xFF9F1239),
    background = SlateBgLight,
    onBackground = SlateTextPrimaryLight,
    surface = SlateBgLight,
    onSurface = SlateTextPrimaryLight,
    surfaceVariant = SlateSurfaceVariantLight,
    onSurfaceVariant = SlateTextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = SlateSurfaceLight,
    surfaceContainerHigh = Color(0xFFE9EFF6),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = SlateOutlineLight,
    outlineVariant = Color(0xFFE2E8F0)
)

private val DeBloatXShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DeBloatXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val safetyColors = if (darkTheme) {
        SafetyColors(
            safeBg = SafetyEmeraldSoftDark,
            safeFg = SafetyEmeraldTextDark,
            safeAccent = SafetyEmerald,
            cautionBg = SafetyAmberSoftDark,
            cautionFg = SafetyAmberTextDark,
            cautionAccent = SafetyAmber,
            vitalBg = SafetyCoralSoftDark,
            vitalFg = SafetyCoralTextDark,
            vitalAccent = SafetyCoral,
            isDark = true
        )
    } else {
        SafetyColors(
            safeBg = SafetyEmeraldSoftLight,
            safeFg = Color(0xFF065F46),
            safeAccent = SafetyEmerald,
            cautionBg = SafetyAmberSoftLight,
            cautionFg = Color(0xFF92400E),
            cautionAccent = SafetyAmber,
            vitalBg = SafetyCoralSoftLight,
            vitalFg = Color(0xFF9F1239),
            vitalAccent = SafetyCoral,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalSafetyColors provides safetyColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DeBloatXTypography,
            shapes = DeBloatXShapes,
            content = content
        )
    }
}
