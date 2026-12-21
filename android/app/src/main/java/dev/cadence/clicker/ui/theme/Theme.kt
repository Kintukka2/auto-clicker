package dev.cadence.clicker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.cadence.clicker.R

/** Tokens from docs/DESIGN.md. */
object C {
    val Bg = Color(0xFF0B0910)
    val Surface = Color(0xFF131113)
    val Surface2 = Color(0xFF1A1622)
    val Glass = Color(0x0AFFFFFF)
    val Hairline = Color(0x14FFFFFF)
    val HairlineStrong = Color(0x24FFFFFF)
    val Text = Color(0xFFF5F4F4)
    val TextMuted = Color(0xFF9A93AD)
    /** Raised from #6B6480 so hint text meets 4.5:1 on the background and on Surface2. */
    val TextFaint = Color(0xFF8A839F)
    val Violet900 = Color(0xFF352372)
    val Violet700 = Color(0xFF4932A0)
    val Violet500 = Color(0xFF7B5CF0)
    val Violet300 = Color(0xFFADA0F5)
    val Orchid = Color(0xFFAE63F0)
    val Ember = Color(0xFFFF8A36)
    val Lime = Color(0xFFC6F36B)
    val Danger = Color(0xFFFF5A6E)

    val PrimaryGradient = Brush.linearGradient(listOf(Violet500, Orchid))
    val EmberGradient = Brush.linearGradient(listOf(Ember, Orchid))
}

val Outfit = FontFamily(
    Font(R.font.outfit_300, FontWeight.Light),
    Font(R.font.outfit_400, FontWeight.Normal),
    Font(R.font.outfit_500, FontWeight.Medium),
    Font(R.font.outfit_600, FontWeight.SemiBold),
)

val FiraCode = FontFamily(
    Font(R.font.firacode_400, FontWeight.Normal),
    Font(R.font.firacode_500, FontWeight.Medium),
    Font(R.font.firacode_600, FontWeight.SemiBold),
)

object T {
    val Label = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.08.em, color = C.TextMuted)
    val Body = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp, color = C.Text)
    val BodyMuted = Body.copy(color = C.TextMuted)
    /** Secondary lines under a row or a control. */
    val Secondary = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, color = C.TextMuted)
    /** Screen titles (Presets, Setup). */
    val ScreenTitle = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, color = C.Text)
    val Emphasis = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = C.Text)
    val Title = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = C.Text)
    val Display = TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Light, fontSize = 32.sp, color = C.Text)
    val Mono = TextStyle(fontFamily = FiraCode, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = C.Text, fontFeatureSettings = "tnum")
    val MonoLarge = Mono.copy(fontSize = 32.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.02).em)
    val MonoHuge = Mono.copy(fontSize = 56.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.03).em)
}

val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun CadenceTheme(reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = C.Violet500,
        onPrimary = C.Text,
        secondary = C.Orchid,
        background = C.Bg,
        surface = C.Surface,
        onSurface = C.Text,
        onBackground = C.Text,
        outline = C.Hairline,
        error = C.Danger,
    )
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
