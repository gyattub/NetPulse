package com.netpulse.admin.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NocColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val primary: Color,
    val secondary: Color,
    val healthy: Color,
    val warning: Color,
    val fault: Color,
    val textPrimary: Color,
    val textMuted: Color
)

val DarkNocColors = NocColors(
    isDark = true,
    background = Color(0xFF0A0F18),
    surface = Color(0xFF121A28),
    surfaceElevated = Color(0xFF192438),
    border = Color(0xFF24334D),
    primary = Color(0xFF00D4FF),
    secondary = Color(0xFF818CF8),
    healthy = Color(0xFF10B981),
    warning = Color(0xFFF59E0B),
    fault = Color(0xFFEF4444),
    textPrimary = Color(0xFFE6EDF7),
    textMuted = Color(0xFF8CA0BD)
)

val LightFieldColors = NocColors(
    isDark = false,
    background = Color(0xFFF2F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE7ECF4),
    border = Color(0xFFCBD5E1),
    primary = Color(0xFF0284C7),
    secondary = Color(0xFF4F46E5),
    healthy = Color(0xFF059669),
    warning = Color(0xFFD97706),
    fault = Color(0xFFDC2626),
    textPrimary = Color(0xFF0F172A),
    textMuted = Color(0xFF475569)
)

val LocalNocColors = staticCompositionLocalOf { DarkNocColors }

private val DarkScheme = darkColorScheme(
    primary = DarkNocColors.primary,
    secondary = DarkNocColors.secondary,
    background = DarkNocColors.background,
    surface = DarkNocColors.surface,
    surfaceVariant = DarkNocColors.surfaceElevated,
    onPrimary = Color(0xFF00141A),
    onBackground = DarkNocColors.textPrimary,
    onSurface = DarkNocColors.textPrimary,
    onSurfaceVariant = DarkNocColors.textMuted,
    outline = DarkNocColors.border,
    error = DarkNocColors.fault
)

private val LightScheme = lightColorScheme(
    primary = LightFieldColors.primary,
    secondary = LightFieldColors.secondary,
    background = LightFieldColors.background,
    surface = LightFieldColors.surface,
    surfaceVariant = LightFieldColors.surfaceElevated,
    onPrimary = Color.White,
    onBackground = LightFieldColors.textPrimary,
    onSurface = LightFieldColors.textPrimary,
    onSurfaceVariant = LightFieldColors.textMuted,
    outline = LightFieldColors.border,
    error = LightFieldColors.fault
)

@Composable
fun NetPulseTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkNocColors else LightFieldColors
    val scheme = if (darkTheme) DarkScheme else LightScheme
    CompositionLocalProvider(LocalNocColors provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
