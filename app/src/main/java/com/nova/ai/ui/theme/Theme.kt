package com.nova.ai.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nova.ai.data.settings.ThemeMode

data class NovaAccent(val name: String, val primary: Color, val secondary: Color) {
    val gradient: Brush get() = Brush.linearGradient(listOf(primary, secondary))
}

val NovaAccents = listOf(
    NovaAccent("Nova", Color(0xFF8B7CFF), Color(0xFF3DD9EB)),
    NovaAccent("Aurora", Color(0xFF2DD4BF), Color(0xFF60A5FA)),
    NovaAccent("Ember", Color(0xFFFF8A5B), Color(0xFFFFC857)),
    NovaAccent("Rose", Color(0xFFFF6B9A), Color(0xFFB57CFF)),
    NovaAccent("Lime", Color(0xFFA3E635), Color(0xFF22D3EE)),
)

val LocalNovaAccent = staticCompositionLocalOf { NovaAccents[0] }
val LocalIsDark = staticCompositionLocalOf { true }

object NovaColors {
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
}

private val NovaTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    )
}

@Composable
fun NovaTheme(
    themeMode: ThemeMode,
    accentIndex: Int,
    dynamicColor: Boolean,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val accent = NovaAccents.getOrElse(accentIndex) { NovaAccents[0] }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = accent.primary,
            onPrimary = Color(0xFF0B0B14),
            primaryContainer = accent.primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFFEDEBFF),
            secondary = accent.secondary,
            onSecondary = Color(0xFF041014),
            background = Color(0xFF07080D),
            onBackground = Color(0xFFE8E9F0),
            surface = Color(0xFF0E1017),
            onSurface = Color(0xFFE8E9F0),
            surfaceVariant = Color(0xFF181B25),
            onSurfaceVariant = Color(0xFFA2A7B8),
            surfaceContainerLowest = Color(0xFF07080D),
            surfaceContainerLow = Color(0xFF0F121A),
            surfaceContainer = Color(0xFF141720),
            surfaceContainerHigh = Color(0xFF1A1E29),
            surfaceContainerHighest = Color(0xFF212633),
            outline = Color(0xFF2D3243),
            outlineVariant = Color(0xFF222634),
            error = NovaColors.Danger,
        )
        else -> lightColorScheme(
            primary = accent.primary.copy(red = accent.primary.red * 0.8f, green = accent.primary.green * 0.8f, blue = accent.primary.blue * 0.85f),
            onPrimary = Color.White,
            primaryContainer = accent.primary.copy(alpha = 0.16f),
            secondary = accent.secondary.copy(red = accent.secondary.red * 0.7f, green = accent.secondary.green * 0.7f, blue = accent.secondary.blue * 0.75f),
            background = Color(0xFFF6F6FA),
            onBackground = Color(0xFF12131A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF12131A),
            surfaceVariant = Color(0xFFEDEEF4),
            onSurfaceVariant = Color(0xFF5B6070),
            surfaceContainerLow = Color(0xFFF9F9FC),
            surfaceContainer = Color(0xFFF1F2F7),
            surfaceContainerHigh = Color(0xFFEAEBF2),
            surfaceContainerHighest = Color(0xFFE2E4EC),
            outline = Color(0xFFD3D6E0),
            outlineVariant = Color(0xFFE3E5EC),
        )
    }
    CompositionLocalProvider(LocalNovaAccent provides accent, LocalIsDark provides dark) {
        MaterialTheme(colorScheme = scheme, typography = NovaTypography, content = content)
    }
}
