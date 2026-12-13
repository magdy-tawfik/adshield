package com.magdytawfik.adshield.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magdytawfik.adshield.R

// AdShield palette: near-black green ink, brass for the active state, mint for protection on,
// coral for stopped. Deliberately not the default Material purple/blue.
val Ink = Color(0xFF0A0F0D)
val InkSurface = Color(0xFF121A17)
val InkSurfaceHigh = Color(0xFF18231F)
val InkOutline = Color(0xFF2A3833)
val Brass = Color(0xFFE0B355)
val BrassDeep = Color(0xFFB8873A)
val Mint = Color(0xFF5CE1A6)
val Coral = Color(0xFFFF6B5A)
val Paper = Color(0xFFF6F3EC)
val PaperSurface = Color(0xFFFFFFFF)
val PaperOutline = Color(0xFFE2DCCF)
val Clay = Color(0xFF8A5A1F)

private val PlexArabic = FontFamily(
    Font(R.font.ibm_plex_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_bold, FontWeight.Bold)
)

private val AdShieldTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 62.sp,
        letterSpacing = (-1).sp
    ),
    displayMedium = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 21.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = PlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    )
)

private val DarkScheme = darkColorScheme(
    primary = Brass,
    onPrimary = Ink,
    primaryContainer = BrassDeep,
    onPrimaryContainer = Ink,
    secondary = Mint,
    onSecondary = Ink,
    tertiary = Coral,
    onTertiary = Ink,
    background = Ink,
    onBackground = Color(0xFFF2F5F3),
    surface = InkSurface,
    onSurface = Color(0xFFF2F5F3),
    surfaceVariant = InkSurfaceHigh,
    onSurfaceVariant = Color(0xFFA9B8B2),
    outline = InkOutline,
    outlineVariant = Color(0xFF1F2C27),
    error = Coral,
    onError = Ink
)

private val LightScheme = lightColorScheme(
    primary = Clay,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3E3C4),
    onPrimaryContainer = Color(0xFF2B1D05),
    secondary = Color(0xFF1F7A57),
    onSecondary = Color.White,
    tertiary = Color(0xFFB3402F),
    background = Paper,
    onBackground = Color(0xFF14120C),
    surface = PaperSurface,
    onSurface = Color(0xFF14120C),
    surfaceVariant = Color(0xFFEFEAE0),
    onSurfaceVariant = Color(0xFF5C574C),
    outline = PaperOutline,
    outlineVariant = Color(0xFFEDE7DA),
    error = Color(0xFFB3261E),
    onError = Color.White
)

/** Extra colours the design needs but Material's scheme has no slot for. */
data class AdShieldColors(
    val running: Color,
    val stopped: Color,
    val warning: Color,
    val cardBorder: Color,
    val muted: Color
)

private val LocalAdShieldColors = staticCompositionLocalOf {
    AdShieldColors(Mint, Coral, Brass, InkOutline, Color(0xFFA9B8B2))
}

val adShieldColors: AdShieldColors
    @Composable get() = LocalAdShieldColors.current

@Composable
fun AdShieldTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val extras = if (dark) {
        AdShieldColors(
            running = Mint,
            stopped = Coral,
            warning = Brass,
            cardBorder = InkOutline,
            muted = Color(0xFFA9B8B2)
        )
    } else {
        AdShieldColors(
            running = Color(0xFF1F7A57),
            stopped = Color(0xFFB3402F),
            warning = Color(0xFF8A5A1F),
            cardBorder = PaperOutline,
            muted = Color(0xFF6B6558)
        )
    }
    CompositionLocalProvider(LocalAdShieldColors provides extras) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AdShieldTypography,
            shapes = androidx.compose.material3.Shapes(
                extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
                extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(34.dp)
            ),
            content = content
        )
    }
}
