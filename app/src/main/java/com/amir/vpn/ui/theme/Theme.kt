package com.amir.vpn.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmirTeal = Color(0xFF14B8A6)
val AmirTealDark = Color(0xFF0D9488)
val AmirNavy = Color(0xFF0B1220)
val AmirGreen = Color(0xFF10B981)
val AmirAmber = Color(0xFFF59E0B)
val AmirRed = Color(0xFFEF4444)
val AmirMuted = Color(0xFF8A94A6)

private val DarkColorScheme = darkColorScheme(
    primary = AmirTeal,
    secondary = AmirTealDark,
    tertiary = AmirGreen,
    background = AmirNavy,
    surface = Color(0xFF16233A),
    onPrimary = Color.White,
    onBackground = Color(0xFFE6EBF2),
    onSurface = Color(0xFFE6EBF2),
    error = AmirRed
)

private val LightColorScheme = lightColorScheme(
    primary = AmirTealDark,
    secondary = AmirTeal,
    tertiary = AmirGreen,
    background = Color(0xFFF4F7F9),
    surface = Color.White,
    onPrimary = Color.White,
    onBackground = Color(0xFF101828),
    onSurface = Color(0xFF101828),
    error = AmirRed
)

@Composable
fun AmirVpnTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}
