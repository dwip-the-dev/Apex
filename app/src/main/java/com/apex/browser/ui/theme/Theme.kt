package com.apex.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ApexPurple = Color(0xFFA855F7)
val ApexPurpleDark = Color(0xFF7C3AED)
val ApexAmber = Color(0xFFFFB700)
val ApexError = Color(0xFFCF6679)
val ApexSuccess = Color(0xFF4ADE80)
val ApexInfo = Color(0xFF60A5FA)

object ApexSemanticColors {
    val privateAccent: Color = ApexPurple
    val success: Color = ApexSuccess
    val warning: Color = ApexAmber
    val info: Color = ApexInfo
    val shieldsUp: Color = ApexPurple
    val shieldsDown: Color = ApexError
}

private val DarkColors = darkColorScheme(
    primary = ApexPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2B1B45),
    onPrimaryContainer = Color(0xFFE9D5FF),
    secondary = Color(0xFFC4B5FD),
    onSecondary = Color(0xFF1E1033),
    background = Color(0xFF0B0B0F),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF131318),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1E1E26),
    onSurfaceVariant = Color(0xFFABABBB),
    outline = Color(0xFF3A3A46),
    outlineVariant = Color(0xFF2A2A33),
    inverseSurface = Color(0xFFE8E8F0),
    inverseOnSurface = Color(0xFF1A1A20),
    error = ApexError,
    onError = Color.White
)

private val LightColors = lightColorScheme(
    primary = ApexPurpleDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF0E5FF),
    onPrimaryContainer = Color(0xFF3B1366),
    secondary = Color(0xFF6D28D9),
    onSecondary = Color.White,
    background = Color(0xFFFAFAFC),
    onBackground = Color(0xFF17171C),
    surface = Color.White,
    onSurface = Color(0xFF17171C),
    surfaceVariant = Color(0xFFF0F0F5),
    onSurfaceVariant = Color(0xFF4A4A57),
    outline = Color(0xFFD0D0DA),
    outlineVariant = Color(0xFFE2E2EA),
    inverseSurface = Color(0xFF2A2A33),
    inverseOnSurface = Color(0xFFF5F5F7),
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
