package com.settle.focus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SettleColors {
    val PaperBg = Color(0xFFF7F6F3)
    val SurfacePure = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFEFEDE8)
    val Hairline = Color(0xFFE5E2DC)

    val InkPrimary = Color(0xFF18181B)
    val InkSecondary = Color(0xFF63625D)
    val InkTertiary = Color(0xFF94928B)

    val AccentDark = Color(0xFF1C1C1E)
    val AccentOnDark = Color(0xFFFAF9F6)

    val StatusReady = Color(0xFF2B6A4A)
    val StatusReadyBg = Color(0xFFEAF3EE)
    val StatusWarn = Color(0xFF9A5B13)
    val StatusWarnBg = Color(0xFFFBF3E6)
    val StatusDanger = Color(0xFF9F2D2D)
}

private val SettleLightScheme = lightColorScheme(
    primary = SettleColors.AccentDark,
    onPrimary = SettleColors.AccentOnDark,
    secondary = SettleColors.InkSecondary,
    onSecondary = Color.White,
    background = SettleColors.PaperBg,
    onBackground = SettleColors.InkPrimary,
    surface = SettleColors.SurfacePure,
    onSurface = SettleColors.InkPrimary,
    surfaceVariant = SettleColors.SurfaceMuted,
    onSurfaceVariant = SettleColors.InkSecondary,
    outline = SettleColors.Hairline,
    error = SettleColors.StatusDanger
)

val SettleTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 72.sp,
        lineHeight = 76.sp,
        letterSpacing = (-2).sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 48.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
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
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    )
)

@Composable
fun SettleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SettleLightScheme,
        typography = SettleTypography,
        content = content
    )
}
