// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import uk.jj.garble.R
import uk.jj.garble.security.Prefs
import uk.jj.garble.ui.shownLocale

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)
val Mono = FontFamily(
    Font(R.font.jetbrainsmono_regular, FontWeight.Normal),
    Font(R.font.jetbrainsmono_medium, FontWeight.Medium),
    Font(R.font.jetbrainsmono_bold, FontWeight.Bold),
)

/** Garble's colours. Deep navy with electric teal, a violet accent and glass surfaces. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val bgDeep: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val teal: Color,
    val cyan: Color,
    val violet: Color,
    val onAccent: Color,
    val danger: Color,
    val warn: Color,
    val success: Color,
    val glowA: Color,
    val glowB: Color,
    val bar: Color,
) {
    val accent: Brush get() = Brush.linearGradient(listOf(teal, cyan))
}

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF070B14), bgDeep = Color(0xFF04070D),
    surface = Color(0x0FFFFFFF), surfaceStrong = Color(0xFF111A2B), border = Color(0x1AFFFFFF),
    text = Color(0xFFEAF2FF), muted = Color(0xFF8D9DB6), faint = Color(0xFFA4B6D0),
    teal = Color(0xFF1DE9C8), cyan = Color(0xFF13B8E6), violet = Color(0xFF8B6CFF), onAccent = Color(0xFF03141A),
    danger = Color(0xFFFF5C7A), warn = Color(0xFFFFB547), success = Color(0xFF36E39A),
    glowA = Color(0x331DE9C8), glowB = Color(0x2A8B6CFF), bar = Color(0xFF0B1120),
)
val AmoledPalette = DarkPalette.copy(
    bg = Color.Black, bgDeep = Color.Black, surface = Color(0x0DFFFFFF), surfaceStrong = Color(0xFF0B0F17),
    glowA = Color(0x1F1DE9C8), glowB = Color(0x188B6CFF), bar = Color.Black,
)
val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF3F6FB), bgDeep = Color(0xFFE8EEF7),
    surface = Color(0xCCFFFFFF), surfaceStrong = Color(0xFFFFFFFF), border = Color(0x1A0B1426),
    text = Color(0xFF0B1426), muted = Color(0xFF55657E), faint = Color(0xFF495D73),
    teal = Color(0xFF006B60), cyan = Color(0xFF00608C), violet = Color(0xFF6A4CF0), onAccent = Color.White,
    danger = Color(0xFFE0344F), warn = Color(0xFF965400), success = Color(0xFF057549),
    glowA = Color(0x261DE9C8), glowB = Color(0x1C8B6CFF), bar = Color(0xFFFFFFFF),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }
val P: Palette @Composable get() = LocalPalette.current

/** Space between letters. None in Hindi, where it would pull joined letters apart. */
internal fun gap(sp: Float) = if (shownLocale().language == "hi") 0.sp else sp.sp

private fun type(p: Palette) = Typography(
    displaySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, letterSpacing = gap(-0.5f), color = p.text),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = gap(-0.4f), color = p.text),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = gap(-0.2f), color = p.text),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = p.text),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = p.text),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.text),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp, color = p.text),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, color = p.muted),
    bodySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp, color = p.muted),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = gap(0.1f)),
    labelMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = gap(0.2f)),
    labelSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = gap(1.2f)),
)

fun paletteFor(theme: Prefs.Theme) = when (theme) {
    Prefs.Theme.DARK -> DarkPalette
    Prefs.Theme.AMOLED -> AmoledPalette
    Prefs.Theme.LIGHT -> LightPalette
}

@Composable
fun GarbleTheme(theme: Prefs.Theme, content: @Composable () -> Unit) {
    val p = paletteFor(theme)
    val scheme = if (p.dark) darkColorScheme(
        primary = p.teal, onPrimary = p.onAccent, secondary = p.cyan, tertiary = p.violet,
        background = p.bg, onBackground = p.text, surface = p.surfaceStrong, onSurface = p.text,
        surfaceVariant = p.surfaceStrong, onSurfaceVariant = p.muted, outline = p.border, error = p.danger,
        surfaceContainer = p.surfaceStrong, surfaceContainerHigh = p.surfaceStrong, surfaceContainerHighest = p.surfaceStrong,
    ) else lightColorScheme(
        primary = p.teal, onPrimary = p.onAccent, secondary = p.cyan, tertiary = p.violet,
        background = p.bg, onBackground = p.text, surface = p.surfaceStrong, onSurface = p.text,
        surfaceVariant = p.bgDeep, onSurfaceVariant = p.muted, outline = p.border, error = p.danger,
        surfaceContainer = p.surfaceStrong, surfaceContainerHigh = p.surfaceStrong, surfaceContainerHighest = p.surfaceStrong,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type(p), content = content)
    }
}

/** The signature background: deep navy with two soft aurora glows. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, intensity: Float = 1f, content: @Composable BoxScope.() -> Unit) {
    val p = P
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.bg, p.bgDeep)))
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(p.glowA.copy(alpha = p.glowA.alpha * intensity), Color.Transparent), center = Offset(size.width * 0.05f, size.height * 0.08f), radius = size.maxDimension * 0.62f),
                    radius = size.maxDimension * 0.62f, center = Offset(size.width * 0.05f, size.height * 0.08f),
                )
                drawCircle(
                    Brush.radialGradient(listOf(p.glowB.copy(alpha = p.glowB.alpha * intensity), Color.Transparent), center = Offset(size.width * 1.0f, size.height * 0.92f), radius = size.maxDimension * 0.7f),
                    radius = size.maxDimension * 0.7f, center = Offset(size.width * 1.0f, size.height * 0.92f),
                )
            },
        content = content,
    )
}

@Composable
fun isDarkSystem() = isSystemInDarkTheme()
