package com.saba.portal.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.core.content.res.ResourcesCompat
import com.saba.portal.R

private fun resolveSafeCairoFontFamily(context: Context): FontFamily {
    val assetsAvailable = runCatching {
        Typeface.createFromAsset(context.assets, "fonts/cairo_regular.ttf") != null &&
            Typeface.createFromAsset(context.assets, "fonts/cairo_bold.ttf") != null
    }.getOrDefault(false)
    if (assetsAvailable) {
        return runCatching {
            FontFamily(
                Font("fonts/cairo_regular.ttf", context.assets, FontWeight.Normal),
                Font("fonts/cairo_bold.ttf", context.assets, FontWeight.Bold)
            )
        }.getOrElse { FontFamily.SansSerif }
    }

    val resourceAvailable = runCatching {
        ResourcesCompat.getFont(context, R.font.cairo_regular) != null &&
            ResourcesCompat.getFont(context, R.font.cairo_bold) != null
    }.getOrDefault(false)
    if (resourceAvailable) {
        return runCatching {
            FontFamily(
                Font(R.font.cairo_regular, FontWeight.Normal, loadingStrategy = FontLoadingStrategy.OptionalLocal),
                Font(R.font.cairo_bold, FontWeight.Bold, loadingStrategy = FontLoadingStrategy.OptionalLocal)
            )
        }.getOrElse { FontFamily.SansSerif }
    }

    return FontFamily.SansSerif
}

object SabaColors {
    val Primary = Color(0xFF0061A4)
    val PrimaryContainer = Color(0xFFD1E4FF)
    val OnPrimaryContainer = Color(0xFF001D36)
    val Emerald = Color(0xFF0E7C66)
    val EmeraldSoft = Color(0xFFD9F5EE)
    val Amber = Color(0xFFB45309)
    val AmberSoft = Color(0xFFFEF3C7)
    val Crimson = Color(0xFFBA1A1A)
    val CrimsonSoft = Color(0xFFFFDAD6)
    val Indigo = Color(0xFF4338CA)
    val IndigoSoft = Color(0xFFE0E7FF)
}

private val LightColors = lightColorScheme(
    primary = SabaColors.Primary,
    onPrimary = Color.White,
    primaryContainer = SabaColors.PrimaryContainer,
    onPrimaryContainer = SabaColors.OnPrimaryContainer,
    secondary = SabaColors.Emerald,
    onSecondary = Color.White,
    background = Color(0xFFF6F8FC),
    surface = Color.White,
    surfaceVariant = Color(0xFFE8EEF5),
    onSurface = Color(0xFF1B1B1F),
    onSurfaceVariant = Color(0xFF4A505C),
    outline = Color(0xFFCBD5E1),
    error = SabaColors.Crimson
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9ECAFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFF6EE7B7),
    onSecondary = Color(0xFF00382B),
    background = Color(0xFF0F172A),
    surface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF283548),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFFFB4AB)
)

private fun sabaTypography(fontFamily: FontFamily): Typography = Typography(
    displayLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp),
    displayMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp),
    displaySmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    headlineLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    headlineMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    headlineSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
    titleSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    bodySmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp),
    labelLarge = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp),
    labelMedium = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp),
    labelSmall = TextStyle(fontFamily = fontFamily, fontWeight = FontWeight.Normal, fontSize = 10.sp)
)

@Composable
fun SabaPortalTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val fontFamily = remember(context) { resolveSafeCairoFontFamily(context) }
    val typography = remember(fontFamily) { sabaTypography(fontFamily) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = typography,
            content = content
        )
    }
}
