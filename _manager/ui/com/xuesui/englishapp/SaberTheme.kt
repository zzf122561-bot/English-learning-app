package com.xuesui.englishapp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SaberColors = lightColorScheme(
    primary = Color(0xFF006C69),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCEFE9),
    onPrimaryContainer = Color(0xFF034946),
    secondary = Color(0xFF5F6D80),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDF1F6),
    onSecondaryContainer = Color(0xFF25354B),
    tertiary = Color(0xFF42675C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE3F1EB),
    onTertiaryContainer = Color(0xFF264C41),
    background = Color(0xFFF2F6F8),
    onBackground = Color(0xFF172D3A),
    surface = Color.White,
    onSurface = Color(0xFF16243B),
    surfaceVariant = Color(0xFFEDF1F7),
    onSurfaceVariant = Color(0xFF5F6D80),
    surfaceTint = Color(0xFF006C69),
    surfaceBright = Color(0xFFFAFCFF),
    surfaceDim = Color(0xFFD9E1ED),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F4FA),
    surfaceContainer = Color(0xFFEDF1F7),
    surfaceContainerHigh = Color(0xFFE8EEF6),
    surfaceContainerHighest = Color(0xFFE2E9F2),
    outline = Color(0xFFA7B3C5),
    outlineVariant = Color(0xFFDDE3EC),
    inverseSurface = Color(0xFF243248),
    inverseOnSurface = Color(0xFFEFF3FA),
    inversePrimary = Color(0xFF82D6CB),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF7B211B),
    scrim = Color.Black,
)

private val SaberNight = darkColorScheme(
    primary = Color(0xFF84D8CE),
    onPrimary = Color(0xFF003735),
    primaryContainer = Color(0xFF174C4A),
    onPrimaryContainer = Color(0xFFC9F3EB),
    secondary = Color(0xFFB2C7D5),
    onSecondary = Color(0xFF1B3240),
    secondaryContainer = Color(0xFF2E4350),
    onSecondaryContainer = Color(0xFFD8EAF6),
    tertiary = Color(0xFFE2C38C),
    onTertiary = Color(0xFF3D2D10),
    tertiaryContainer = Color(0xFF554025),
    onTertiaryContainer = Color(0xFFF9E2B7),
    background = Color(0xFF101A22),
    onBackground = Color(0xFFE2EBF1),
    surface = Color(0xFF14212A),
    onSurface = Color(0xFFE2EBF1),
    surfaceVariant = Color(0xFF26353F),
    onSurfaceVariant = Color(0xFFB6C7CE),
    surfaceTint = Color(0xFF84D8CE),
    surfaceBright = Color(0xFF32434D),
    surfaceDim = Color(0xFF101A22),
    surfaceContainerLowest = Color(0xFF0C151C),
    surfaceContainerLow = Color(0xFF17242D),
    surfaceContainer = Color(0xFF1D2C35),
    surfaceContainerHigh = Color(0xFF263640),
    surfaceContainerHighest = Color(0xFF30414C),
    outline = Color(0xFF80939C),
    outlineVariant = Color(0xFF3B505A),
    inverseSurface = Color(0xFFE2EBF1),
    inverseOnSurface = Color(0xFF23343E),
    inversePrimary = Color(0xFF006C69),
)

private val SaberTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 30.sp, lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 26.sp, lineHeight = 34.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp, lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, lineHeight = 24.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 26.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp,
    ),
)

private val SaberShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun SaberTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) SaberNight else SaberColors,
        typography = SaberTypography,
        shapes = SaberShapes,
        content = content,
    )
}
