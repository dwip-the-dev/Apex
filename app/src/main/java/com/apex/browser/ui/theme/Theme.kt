package com.apex.browser.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.apex.browser.data.preferences.PreferencesRepository
import com.apex.browser.ui.theme.color.ApexColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// Theme mode constants
object ThemeMode {
    const val SYSTEM = 0
    const val LIGHT = 1
    const val DARK = 2
}

@Composable
fun ApexTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) ApexColors.Dark else ApexColors.Light

    // Apply system bar colors
    val context = LocalContext.current
    val view = LocalView.current
    SideEffect {
        val window = (context as? android.app.Activity)?.window ?: return@SideEffect
        val controller = WindowInsetsControllerCompat(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
        window.statusBarColor = colors.background.toArgb()
        window.navigationBarColor = colors.background.toArgb()
    }

    MaterialTheme(
        colorScheme = colors,
        typography = ApexTypography,
        shapes = ApexShapes,
        content = content
    )
}

// Color schemes
object ApexColors {
    // Light theme (Off-white / Warm grays)
    val Light = lightColorScheme(
        primary = Color(0xFF0096C7),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF00B4D8),
        onPrimaryContainer = Color.Black,
        secondary = Color(0xFFE8A800),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFFFFB700),
        onSecondaryContainer = Color.Black,
        tertiary = Color(0xFF6A4C93),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD0BCFF),
        onTertiaryContainer = Color.Black,
        error = Color(0xFFCF6679),
        onError = Color.White,
        errorContainer = Color(0xFFF2B8C5),
        onErrorContainer = Color.Black,
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF1A1A1A),
        surface = Color.White,
        onSurface = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFFF0F0F0),
        onSurfaceVariant = Color(0xFF4A4A4A),
        outline = Color(0xFFD0D0D0),
        outlineVariant = Color(0xFFE0E0E0),
        shadow = Color.Black,
        scrim = Color.Black,
        inverseSurface = Color(0xFF141414),
        inverseOnSurface = Color(0xFFF5F5F5),
        inversePrimary = Color(0xFF00B4D8),
        surfaceTint = Color(0xFF0096C7)
    )

    // Dark theme (Deep graphite / OLED black)
    val Dark = darkColorScheme(
        primary = Color(0xFF00B4D8),
        onPrimary = Color.Black,
        primaryContainer = Color(0xFF006D8F),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFFFB700),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFFE8A800),
        onSecondaryContainer = Color.Black,
        tertiary = Color(0xFFB8A0E0),
        onTertiary = Color.Black,
        tertiaryContainer = Color(0xFF6A4C93),
        onTertiaryContainer = Color.White,
        error = Color(0xFFCF6679),
        onError = Color.Black,
        errorContainer = Color(0xFF8C3D4D),
        onErrorContainer = Color.White,
        background = Color(0xFF0A0A0A),
        onBackground = Color(0xFFF5F5F5),
        surface = Color(0xFF141414),
        onSurface = Color(0xFFF5F5F5),
        surfaceVariant = Color(0xFF1E1E1E),
        onSurfaceVariant = Color(0xFFB0B0B0),
        outline = Color(0xFF3A3A3A),
        outlineVariant = Color(0xFF2A2A2A),
        shadow = Color.Black,
        scrim = Color.Black,
        inverseSurface = Color(0xFFFAFAFA),
        inverseOnSurface = Color(0xFF1A1A1A),
        inversePrimary = Color(0xFF0096C7),
        surfaceTint = Color(0xFF00B4D8)
    )
}

// Typography
object ApexTypography {
    val displayLarge = androidx.compose.material3.Typography(
        displayLarge = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = 36.sp,
            lineHeight = 44.sp,
            letterSpacing = (-0.6).sp
        )
    ).displayLarge

    val displayMedium = androidx.compose.material3.Typography(
        displayMedium = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 36.sp,
            letterSpacing = (-0.4).sp
        )
    ).displayMedium

    val displaySmall = androidx.compose.material3.Typography(
        displaySmall = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.2).sp
        )
    ).displaySmall

    val headlineLarge = androidx.compose.material3.Typography(
        headlineLarge = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = 0.sp
        )
    ).headlineLarge

    val headlineMedium = androidx.compose.material3.Typography(
        headlineMedium = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            letterSpacing = 0.sp
        )
    ).headlineMedium

    val headlineSmall = androidx.compose.material3.Typography(
        headlineSmall = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.sp
        )
    ).headlineSmall

    val titleLarge = androidx.compose.material3.Typography(
        titleLarge = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.sp
        )
    ).titleLarge

    val titleMedium = androidx.compose.material3.Typography(
        titleMedium = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp
        )
    ).titleMedium

    val titleSmall = androidx.compose.material3.Typography(
        titleSmall = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.1.sp
        )
    ).titleSmall

    val bodyLarge = androidx.compose.material3.Typography(
        bodyLarge = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.5.sp
        )
    ).bodyLarge

    val bodyMedium = androidx.compose.material3.Typography(
        bodyMedium = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.25.sp
        )
    ).bodyMedium

    val bodySmall = androidx.compose.material3.Typography(
        bodySmall = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.4.sp
        )
    ).bodySmall

    val labelLarge = androidx.compose.material3.Typography(
        labelLarge = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp
        )
    ).labelLarge

    val labelMedium = androidx.compose.material3.Typography(
        labelMedium = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.5.sp
        )
    ).labelMedium

    val labelSmall = androidx.compose.material3.Typography(
        labelSmall = androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.5.sp
        )
    ).labelSmall
}

// Shapes
object ApexShapes {
    val extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
    val small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    val medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    val large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    val full = androidx.compose.foundation.shape.RoundedCornerShape(9999.dp)
}

// Helper to get theme mode from preferences
class ThemeModeHelper(private val preferencesRepository: PreferencesRepository) {
    suspend fun getThemeMode(): Int = preferencesRepository.getThemeMode()

    suspend fun setThemeMode(mode: Int) {
        preferencesRepository.setThemeMode(mode)
    }

    fun observeThemeMode() = preferencesRepository.themeMode
}

// Extension to apply theme mode to activity
fun CoroutineScope.applyThemeMode(activity: android.app.Activity, mode: Int) {
    launch(Dispatchers.Main) {
        when (mode) {
            ThemeMode.LIGHT -> activity.setTheme(androidx.appcompat.R.style.Theme_Material3_Light_NoActionBar)
            ThemeMode.DARK -> activity.setTheme(androidx.appcompat.R.style.Theme_Material3_Dark_NoActionBar)
            else -> activity.setTheme(androidx.appcompat.R.style.Theme_Material3_DayNight_NoActionBar)
        }
    }
}