package com.pixelpulse.android.core.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Pixel-inspired AMOLED-friendly dark palette for PixelPulse 2.0.
 * Uses pure black for power savings on OLED panels and crisp tonal layering.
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
    background = PixelPulseColors.AmoledBlack,
    onBackground = PixelPulseColors.OnAmoled,
    surface = PixelPulseColors.AmoledBlack,
    onSurface = PixelPulseColors.OnAmoled,
    surfaceVariant = PixelPulseColors.SurfaceContainerHigh,
    onSurfaceVariant = PixelPulseColors.OnAmoledMuted,
    surfaceContainerLowest = PixelPulseColors.SurfaceContainerLowest,
    surfaceContainerLow = PixelPulseColors.SurfaceContainerLow,
    surfaceContainer = PixelPulseColors.SurfaceContainer,
    surfaceContainerHigh = PixelPulseColors.SurfaceContainerHigh,
    surfaceContainerHighest = PixelPulseColors.SurfaceContainerHighest,
    outline = PixelPulseColors.Hairline,
    outlineVariant = Color(0xFF1C2430),
    error = PixelPulseColors.PulseCoral,
    onError = Color(0xFF601410),
    errorContainer = PixelPulseColors.PulseCoralContainer,
    onErrorContainer = Color(0xFFFCE8E6)
)

private val PixelPulseTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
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
        fontSize = 12.sp,
        lineHeight = 16.sp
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
        letterSpacing = 0.3.sp
    )
)

@Composable
fun PixelPulseTheme(
    dynamicColors: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = if (dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = PixelPulseColors.AmoledBlack,
            surface = PixelPulseColors.AmoledBlack,
            surfaceContainerLowest = PixelPulseColors.SurfaceContainerLowest,
            surfaceContainerLow = PixelPulseColors.SurfaceContainerLow,
            surfaceContainer = PixelPulseColors.SurfaceContainer,
            surfaceContainerHigh = PixelPulseColors.SurfaceContainerHigh,
            surfaceContainerHighest = PixelPulseColors.SurfaceContainerHighest
        )
    } else {
        PixelPulseDarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PixelPulseTypography,
        content = content
    )
}
