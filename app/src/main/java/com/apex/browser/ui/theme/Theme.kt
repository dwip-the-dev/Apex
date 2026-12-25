package com.apex.browser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ApexMint = Color(0xFF8FD8B6)
val ApexMintDark = Color(0xFF176B4B)
val ApexAmber = Color(0xFFFFB700)
val ApexError = Color(0xFFCF6679)
val ApexSuccess = Color(0xFF4ADE80)
val ApexInfo = Color(0xFF60A5FA)

object ApexSemanticColors {
    // Mid-tone mint: keeps >=3:1 contrast against both the light and the
    // dark surfaces (the bright ApexMint was nearly invisible on white).
    val privateAccent: Color = Color(0xFF2E9E73)
    val success: Color = Color(0xFF2EA05A)
    val warning: Color = Color(0xFFC98A00)
    val info: Color = Color(0xFF2F7FD1)
    val shieldsUp: Color = Color(0xFF2E9E73)
    val shieldsDown: Color = Color(0xFFCF5A5A)
}

private val DarkColors = darkColorScheme(
    primary = ApexMint,
    onPrimary = Color(0xFF10251C),
    primaryContainer = Color(0xFF173D30),
    onPrimaryContainer = Color(0xFFC8F1DB),
    secondary = Color(0xFFB8C9C0),
    onSecondary = Color(0xFF202822),
    background = Color(0xFF111318),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF1B1E24),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF252932),
    onSurfaceVariant = Color(0xFFB6BBC4),
    outline = Color(0xFF3C424C),
    outlineVariant = Color(0xFF30353D),
    inverseSurface = Color(0xFFE8E8F0),
    inverseOnSurface = Color(0xFF1A1A20),
    error = ApexError,
    onError = Color.White,
    secondaryContainer = Color(0xFF25352D),
    onSecondaryContainer = Color(0xFFD3E7DB),
    surfaceContainer = Color(0xFF181B21),
    surfaceContainerLow = Color(0xFF15181D),
    surfaceContainerHigh = Color(0xFF20242C),
    surfaceContainerHighest = Color(0xFF2A2F39)
)

private val OledColors = darkColorScheme(
    primary = ApexMint,
    onPrimary = Color(0xFF10251C),
    primaryContainer = Color(0xFF173D30),
    onPrimaryContainer = Color(0xFFC8F1DB),
    secondary = Color(0xFFB8C9C0),
    onSecondary = Color(0xFF202822),
    background = Color.Black,
    onBackground = Color(0xFFF3F4F6),
    surface = Color.Black,
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF14181F),
    onSurfaceVariant = Color(0xFFB6BBC4),
    outline = Color(0xFF2A2F38),
    outlineVariant = Color(0xFF1E232B),
    surfaceContainer = Color(0xFF0A0C10),
    surfaceContainerLow = Color(0xFF05070A),
    surfaceContainerHigh = Color(0xFF101319),
    surfaceContainerHighest = Color(0xFF161B23),
    inverseSurface = Color(0xFFE8E8F0),
    inverseOnSurface = Color(0xFF1A1A20),
    error = ApexError,
    onError = Color.White,
    secondaryContainer = Color(0xFF12301F),
    onSecondaryContainer = Color(0xFFC8F1DB)
)

private val LightColors = lightColorScheme(
    primary = ApexMintDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F1E4),
    onPrimaryContainer = Color(0xFF123D2A),
    secondary = Color(0xFF426B58),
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
    onError = Color.White,
    secondaryContainer = Color(0xFFD8F1E4),
    onSecondaryContainer = Color(0xFF123D2A),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF2F2F7),
    surfaceContainerHighest = Color(0xFFE9E9EE)
)

@Composable
fun ApexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    oled: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = when {
            oled -> OledColors
            darkTheme -> DarkColors
            else -> LightColors
        },
        content = content
    )
}
