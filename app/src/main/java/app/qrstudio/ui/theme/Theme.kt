package app.qrstudio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.qrstudio.data.ThemeMode

object Palette {
    val Navy = Color(0xFF0B1026); val Charcoal = Color(0xFF141A3A); val Panel = Color(0xFF1B2250)
    val Purple = Color(0xFF7C5CFF); val Blue = Color(0xFF3B82F6); val Cyan = Color(0xFF22D3EE)
    val Ink = Color(0xFFF1F3FF); val Muted = Color(0xFF9AA3C7)
    val Danger = Color(0xFFFF5C7A); val Caution = Color(0xFFFFB84D); val Good = Color(0xFF34D399)
}

/** Brand gradient used on primary actions and highlights. */
val BrandBrush = Brush.linearGradient(listOf(Palette.Purple, Palette.Blue))
val ScanBrush = Brush.linearGradient(listOf(Palette.Blue, Palette.Cyan))

data class Extras(val isDark: Boolean, val glass: Color, val glassBorder: Color, val reduceMotion: Boolean = false)
val LocalExtras = staticCompositionLocalOf { Extras(true, Palette.Charcoal, Color(0x22FFFFFF)) }

private val Dark = darkColorScheme(
    primary = Palette.Purple, onPrimary = Color.White, secondary = Palette.Cyan, onSecondary = Palette.Navy, tertiary = Palette.Blue,
    background = Palette.Navy, onBackground = Palette.Ink, surface = Palette.Charcoal, onSurface = Palette.Ink,
    surfaceVariant = Palette.Panel, onSurfaceVariant = Palette.Muted, error = Palette.Danger, outline = Color(0xFF3A4378),
    primaryContainer = Color(0xFF2B2370), onPrimaryContainer = Color(0xFFE5DEFF), secondaryContainer = Color(0xFF0E3F4B), onSecondaryContainer = Color(0xFFB8F2FF)
)
private val Light = lightColorScheme(
    primary = Color(0xFF5B3EE6), onPrimary = Color.White, secondary = Color(0xFF0891B2), onSecondary = Color.White, tertiary = Color(0xFF2563EB),
    background = Color(0xFFF4F5FF), onBackground = Color(0xFF111633), surface = Color.White, onSurface = Color(0xFF111633),
    surfaceVariant = Color(0xFFE8EAFB), onSurfaceVariant = Color(0xFF4B5380), error = Color(0xFFC62848), outline = Color(0xFF9AA1CC),
    primaryContainer = Color(0xFFE6E0FF), onPrimaryContainer = Color(0xFF1E1257), secondaryContainer = Color(0xFFD0F3FB), onSecondaryContainer = Color(0xFF053C47)
)

private val Type = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.3.sp)
)

private val Shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp))

@Composable
fun QrStudioTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val extras = if (dark) Extras(true, Color(0x1AFFFFFF), Color(0x26FFFFFF)) else Extras(false, Color(0xCCFFFFFF), Color(0x1A111633))
    CompositionLocalProvider(LocalExtras provides extras) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = Shapes, content = content)
    }
}
