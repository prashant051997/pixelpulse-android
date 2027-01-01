package com.pixelpulse.android.core.theme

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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pixelpulse.android.core.appearance.ThemeMode

/**
 * Pixel-inspired fallback palette tokens and dark cutout surface constants.
 *
 * UI screens should prefer `MaterialTheme.colorScheme.*` and `PixelPulseTheme.semanticColors.*`
 * so both light and dark themes (and Material You Dynamic Color) adapt seamlessly.
 */
object PixelPulseColors {
    val AmoledBlack = Color(0xFF000000)
    val SurfaceContainerLowest = Color(0xFF05070A)
    val SurfaceContainerLow = Color(0xFF0D1117)
    val SurfaceContainer = Color(0xFF131922)
    val SurfaceContainerHigh = Color(0xFF1A222E)
    val SurfaceContainerHighest = Color(0xFF232D3D)

    val PixelBlue = Color(0xFF8AB4F8)
    val PixelBlueDark = Color(0xFF00325B)
    val PulseCyan = Color(0xFF7CE2F2)
    val PulseMint = Color(0xFF81C995)
    val PulseMintContainer = Color(0xFF113823)
    val PulseAmber = Color(0xFFFDD663)
    val PulseAmberContainer = Color(0xFF3E2D00)
    val PulseCoral = Color(0xFFF28B82)
    val PulseCoralContainer = Color(0xFF4B110E)

    val OnAmoled = Color(0xFFE8EEF5)
    val OnAmoledMuted = Color(0xFF9AA7B8)
    val Hairline = Color(0xFF263142)
    val OutlineDivider = Color(0xFF1A222E)
}

/**
 * Theme-aware semantic status colors engineered for readable contrast on BOTH
 * light and dark stock Android surfaces.
 */
@Immutable
data class PixelPulseSemanticColors(
    val positive: Color,
    val warning: Color,
    val critical: Color,
    val info: Color
)

private val DarkSemanticColors = PixelPulseSemanticColors(
    positive = Color(0xFF81C995),
    warning = Color(0xFFFDD663),
    critical = Color(0xFFF28B82),
    info = Color(0xFF7CE2F2)
)

private val LightSemanticColors = PixelPulseSemanticColors(
    positive = Color(0xFF137333),
    warning = Color(0xFFB06000),
    critical = Color(0xFFB3261E),
    info = Color(0xFF006874)
)

val LocalPixelPulseSemanticColors = staticCompositionLocalOf { DarkSemanticColors }

private val PixelPulseLightColorScheme = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF006874),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC4E7F0),
    onSecondaryContainer = Color(0xFF001F24),
    tertiary = Color(0xFF146C2E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC4EED0),
    onTertiaryContainer = Color(0xFF072711),
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1F1F1F),
    surface = Color(0xFFF8F9FA),
    onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFE8EAED),
    onSurfaceVariant = Color(0xFF444746),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F3F4),
    surfaceContainerHigh = Color(0xFFE9EEF6),
    surfaceContainerHighest = Color(0xFFDDE3EA),
    outline = Color(0xFF747775),
    outlineVariant = Color(0xFFE0E2E0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val PixelPulseDarkColorScheme = darkColorScheme(
    primary = PixelPulseColors.PixelBlue,
    onPrimary = PixelPulseColors.PixelBlueDark,
    primaryContainer = Color(0xFF163A66),
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = PixelPulseColors.PulseCyan,
    onSecondary = Color(0xFF00363D),
    secondaryContainer = Color(0xFF0F3B44),
    onSecondaryContainer = Color(0xFFCFF7FF),
    tertiary = PixelPulseColors.PulseMint,
    onTertiary = Color(0xFF00391D),
    tertiaryContainer = PixelPulseColors.PulseMintContainer,
    onTertiaryContainer = Color(0xFFC8F5D4),
    background = Color(0xFF0E1014),
    onBackground = PixelPulseColors.OnAmoled,
    surface = Color(0xFF0E1014),
    onSurface = PixelPulseColors.OnAmoled,
    surfaceVariant = PixelPulseColors.SurfaceContainerHigh,
    onSurfaceVariant = Color(0xFFB5BFCC),
    surfaceContainerLowest = Color(0xFF090B0E),
    surfaceContainerLow = Color(0xFF16191F),
    surfaceContainer = Color(0xFF1C2027),
    surfaceContainerHigh = Color(0xFF252A33),
    surfaceContainerHighest = Color(0xFF2F3641),
    outline = Color(0xFF47505E),
    outlineVariant = Color(0xFF252A33),
    error = PixelPulseColors.PulseCoral,
    onError = Color(0xFF601410),
    errorContainer = PixelPulseColors.PulseCoralContainer,
    onErrorContainer = Color(0xFFFCE8E6)
)

private val PixelPulseTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
)

object PixelPulseThemeDefaults {
    val semanticColors: PixelPulseSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalPixelPulseSemanticColors.current
}

/**
 * Resolves whether dark mode is active for a given [ThemeMode] and system state.
 */
fun resolveIsDarkTheme(themeMode: ThemeMode, systemIsDark: Boolean): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> systemIsDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PixelPulseTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColors: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isDark = resolveIsDarkTheme(themeMode, isSystemInDarkTheme())
    val useDynamic = dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        useDynamic && isDark -> dynamicDarkColorScheme(context)
        useDynamic && !isDark -> dynamicLightColorScheme(context)
        isDark -> PixelPulseDarkColorScheme
        else -> PixelPulseLightColorScheme
    }

    val semanticColors = if (isDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalPixelPulseSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PixelPulseTypography,
            content = content
        )
    }
}
