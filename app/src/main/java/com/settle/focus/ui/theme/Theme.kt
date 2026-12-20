package com.settle.focus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.settle.focus.domain.AppColorTheme

@Immutable
data class SettlePalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val hairline: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val statusReady: Color,
    val statusReadyBg: Color,
    val statusWarn: Color,
    val statusWarnBg: Color,
    val statusDanger: Color
)

private val WarmPaperPalette = SettlePalette(
    isDark = false,
    bg = Color(0xFFF7F6F3),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEFEDE8),
    hairline = Color(0xFFE5E2DC),
    inkPrimary = Color(0xFF18181B),
    inkSecondary = Color(0xFF63625D),
    inkTertiary = Color(0xFF94928B),
    accent = Color(0xFF1C1C1E),
    onAccent = Color(0xFFFAF9F6),
    statusReady = Color(0xFF2B6A4A),
    statusReadyBg = Color(0xFFEAF3EE),
    statusWarn = Color(0xFF9A5B13),
    statusWarnBg = Color(0xFFFBF3E6),
    statusDanger = Color(0xFFB42318)
)

private val PureWhitePalette = SettlePalette(
    isDark = false,
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFFAFAFA),
    surfaceMuted = Color(0xFFF2F2F4),
    hairline = Color(0xFFE4E4E7),
    inkPrimary = Color(0xFF09090B),
    inkSecondary = Color(0xFF52525B),
    inkTertiary = Color(0xFF8B8B94),
    accent = Color(0xFF09090B),
    onAccent = Color(0xFFFFFFFF),
    statusReady = Color(0xFF166534),
    statusReadyBg = Color(0xFFECFDF3),
    statusWarn = Color(0xFF9A5B13),
    statusWarnBg = Color(0xFFFEF6E7),
    statusDanger = Color(0xFFB42318)
)

private val PureBlackPalette = SettlePalette(
    isDark = true,
    bg = Color(0xFF0A0A0B),
    surface = Color(0xFF161618),
    surfaceMuted = Color(0xFF232326),
    hairline = Color(0xFF2C2C30),
    inkPrimary = Color(0xFFF4F4F5),
    inkSecondary = Color(0xFFA1A1AA),
    inkTertiary = Color(0xFF71717A),
    accent = Color(0xFFF4F4F5),
    onAccent = Color(0xFF0A0A0B),
    statusReady = Color(0xFF6EE7B7),
    statusReadyBg = Color(0xFF112A21),
    statusWarn = Color(0xFFFBBF24),
    statusWarnBg = Color(0xFF2B2110),
    statusDanger = Color(0xFFF87171)
)

private val CoolStonePalette = SettlePalette(
    isDark = false,
    bg = Color(0xFFF1F3F5),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFE6E9ED),
    hairline = Color(0xFFDCE1E7),
    inkPrimary = Color(0xFF1A2027),
    inkSecondary = Color(0xFF55606E),
    inkTertiary = Color(0xFF8893A0),
    accent = Color(0xFF1E242B),
    onAccent = Color(0xFFF8FAFC),
    statusReady = Color(0xFF246A4D),
    statusReadyBg = Color(0xFFE7F3EE),
    statusWarn = Color(0xFF9A5B13),
    statusWarnBg = Color(0xFFFBF3E6),
    statusDanger = Color(0xFFB42318)
)

fun paletteFor(theme: AppColorTheme): SettlePalette = when (theme) {
    AppColorTheme.WARM_PAPER -> WarmPaperPalette
    AppColorTheme.PURE_WHITE -> PureWhitePalette
    AppColorTheme.PURE_BLACK -> PureBlackPalette
    AppColorTheme.COOL_STONE -> CoolStonePalette
}

val LocalSettlePalette = staticCompositionLocalOf { WarmPaperPalette }

object SettleColors {
    val current: SettlePalette
        @Composable get() = LocalSettlePalette.current
}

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
fun SettleTheme(
    appTheme: AppColorTheme = AppColorTheme.WARM_PAPER,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(appTheme)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.inkSecondary,
            onSecondary = palette.bg,
            background = palette.bg,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline,
            error = palette.statusDanger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            secondary = palette.inkSecondary,
            onSecondary = Color.White,
            background = palette.bg,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceMuted,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline,
            error = palette.statusDanger
        )
    }

    CompositionLocalProvider(LocalSettlePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SettleTypography,
            content = content
        )
    }
}
