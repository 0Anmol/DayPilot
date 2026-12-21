package com.daypilot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daypilot.data.prefs.ThemeMode
import com.daypilot.data.prefs.UserSettings
import com.daypilot.domain.DisplayStatus

val Accents = listOf(
    "Indigo" to Color(0xFF6366F1),
    "Violet" to Color(0xFF8B5CF6),
    "Teal" to Color(0xFF14B8A6),
    "Rose" to Color(0xFFF43F5E),
    "Amber" to Color(0xFFF59E0B),
    "Emerald" to Color(0xFF10B981),
    "Sky" to Color(0xFF0EA5E9),
)

object DP {
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val Info = Color(0xFF3B82F6)
    val Muted = Color(0xFF94A3B8)
    val Secondary = Color(0xFF8B5CF6)

    fun status(s: DisplayStatus): Color = when (s) {
        DisplayStatus.COMPLETED -> Success
        DisplayStatus.IN_PROGRESS -> Info
        DisplayStatus.UPCOMING -> Warning
        DisplayStatus.MISSED -> Danger
        DisplayStatus.SKIPPED -> Muted
        DisplayStatus.RESCHEDULED -> Secondary
    }
}

private fun accent(i: Int) = Accents.getOrElse(i) { Accents[0] }.second

fun lightScheme(accentIndex: Int): ColorScheme {
    val a = accent(accentIndex)
    val bg = Color(0xFFF8FAFC)
    return lightColorScheme(
        primary = a, onPrimary = Color.White,
        primaryContainer = lerp(Color.White, a, 0.16f), onPrimaryContainer = lerp(a, Color.Black, 0.45f),
        secondary = Color(0xFF8B5CF6), onSecondary = Color.White,
        secondaryContainer = lerp(Color.White, Color(0xFF8B5CF6), 0.14f), onSecondaryContainer = Color(0xFF4C1D95),
        tertiary = Color(0xFF14B8A6), tertiaryContainer = Color(0xFFCCFBF1), onTertiaryContainer = Color(0xFF134E4A),
        background = bg, onBackground = Color(0xFF0F172A),
        surface = Color.White, onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFF1F5F9), onSurfaceVariant = Color(0xFF64748B),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFCFE),
        surfaceContainer = Color(0xFFF4F6FA), surfaceContainerHigh = Color(0xFFEEF2F7), surfaceContainerHighest = Color(0xFFE2E8F0),
        outline = Color(0xFFCBD5E1), outlineVariant = Color(0xFFE2E8F0),
        error = Color(0xFFEF4444), errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
        surfaceTint = Color.Transparent,
    )
}

fun darkScheme(accentIndex: Int, amoled: Boolean): ColorScheme {
    val a = lerp(accent(accentIndex), Color.White, 0.12f)
    val bg = if (amoled) Color.Black else Color(0xFF0F172A)
    val surface = if (amoled) Color(0xFF0B0B0F) else Color(0xFF1E293B)
    val variant = if (amoled) Color(0xFF17171C) else Color(0xFF273449)
    return darkColorScheme(
        primary = a, onPrimary = Color.White,
        primaryContainer = lerp(bg, a, 0.3f), onPrimaryContainer = lerp(a, Color.White, 0.7f),
        secondary = Color(0xFFA78BFA), onSecondary = Color(0xFF1E1B4B),
        secondaryContainer = lerp(bg, Color(0xFF8B5CF6), 0.3f), onSecondaryContainer = Color(0xFFEDE9FE),
        tertiary = Color(0xFF2DD4BF), tertiaryContainer = lerp(bg, Color(0xFF14B8A6), 0.3f), onTertiaryContainer = Color(0xFFCCFBF1),
        background = bg, onBackground = Color(0xFFF1F5F9),
        surface = surface, onSurface = Color(0xFFF1F5F9),
        surfaceVariant = variant, onSurfaceVariant = Color(0xFF94A3B8),
        surfaceContainerLowest = bg, surfaceContainerLow = surface,
        surfaceContainer = surface, surfaceContainerHigh = variant, surfaceContainerHighest = lerp(variant, Color.White, 0.06f),
        outline = Color(0xFF475569), outlineVariant = if (amoled) Color(0xFF222228) else Color(0xFF334155),
        error = Color(0xFFF87171), errorContainer = Color(0xFF7F1D1D), onErrorContainer = Color(0xFFFEE2E2),
        surfaceTint = Color.Transparent,
    )
}

private val base = Typography()
val DPTypography = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall,
)

val DPShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

val LocalSettings = staticCompositionLocalOf { UserSettings() }

@Composable
fun isDark(settings: UserSettings): Boolean = when (settings.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

@Composable
fun DayPilotTheme(settings: UserSettings, content: @Composable () -> Unit) {
    val dark = isDark(settings)
    val scheme = if (dark) darkScheme(settings.accent, settings.theme == ThemeMode.AMOLED) else lightScheme(settings.accent)
    CompositionLocalProvider(LocalSettings provides settings) {
        MaterialTheme(colorScheme = scheme, typography = DPTypography, shapes = DPShapes, content = content)
    }
}

val MonoDigits = TextStyle(fontFeatureSettings = "tnum")
