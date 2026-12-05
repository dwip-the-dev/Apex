package com.apex.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ApexCyan = Color(0xFF00B4D8)
val ApexCyanDark = Color(0xFF0096C7)
val ApexAmber = Color(0xFFFFB700)
val ApexError = Color(0xFFCF6679)
val ApexPrivate = Color(0xFFA855F7)
val ApexSuccess = Color(0xFF4ADE80)
val ApexInfo = Color(0xFF60A5FA)

object ApexSemanticColors {
    val privateAccent: Color = ApexPrivate
    val success: Color = ApexSuccess
    val warning: Color = ApexAmber
    val info: Color = ApexInfo
    val shieldsUp: Color = ApexCyan
    val shieldsDown: Color = ApexError
}

private val DarkColors = darkColorScheme(
    primary = ApexCyan,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF003544),
    onPrimaryContainer = ApexCyan,
    secondary = ApexAmber,
    onSecondary = Color.Black,
    background = Color(0xFF0A0A0A),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFFB0B0B0),
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF2A2A2A),
    error = ApexError,
    onError = Color.White
)

private val LightColors = lightColorScheme(
    primary = ApexCyanDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCF3FB),
    onPrimaryContainer = Color(0xFF003544),
    secondary = Color(0xFF8A6100),
    onSecondary = Color.White,
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF1A1A1A),
    surface = Color.White,
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF4A4A4A),
    outline = Color(0xFFD0D0D0),
    outlineVariant = Color(0xFFE0E0E0),
    error = Color(0xFFB3261E),
    onError = Color.White
)

@Composable
fun ApexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
