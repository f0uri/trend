package com.trend.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.trend.app.R

val Ink = Color(0xFF05070A)
val Accent = Color(0xFF30D158)
val TextPrimary = Color(0xFFF5F7FA)
val TextSecondary = Color(0xB8F5F7FA)
val TextTertiary = Color(0x8AF5F7FA)
val Hairline = Color(0x29FFFFFF)

val PlexAr = FontFamily(
    Font(R.font.plex_ar_regular, FontWeight.Normal),
    Font(R.font.plex_ar_medium, FontWeight.Medium),
    Font(R.font.plex_ar_semibold, FontWeight.SemiBold),
    Font(R.font.plex_ar_bold, FontWeight.Bold),
)

private val TrendTypography = Typography(
    displayLarge = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 28.sp),
    titleLarge = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 17.sp),
    titleMedium = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    bodyMedium = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Normal, fontSize = 12.sp),
    bodySmall = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Normal, fontSize = 11.sp),
    labelLarge = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelMedium = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 11.sp),
    labelSmall = TextStyle(fontFamily = PlexAr, fontWeight = FontWeight.Medium, fontSize = 9.sp),
)

private val TrendColors = darkColorScheme(
    primary = Accent,
    onPrimary = Ink,
    background = Ink,
    onBackground = TextPrimary,
    surface = Ink,
    onSurface = TextPrimary,
    secondary = TextSecondary,
)

@Composable
fun TrendTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TrendColors, typography = TrendTypography, content = content)
}
