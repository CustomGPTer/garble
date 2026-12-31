// SPDX-License-Identifier: GPL-3.0-only
// Garble – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.

package uk.jj.garble.ui.opening

import uk.jj.garble.R
import uk.jj.garble.Str
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import uk.jj.garble.ui.theme.AuroraBackground
import uk.jj.garble.ui.theme.Manrope
import uk.jj.garble.ui.theme.Mono
import uk.jj.garble.ui.theme.P
import uk.jj.garble.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import uk.jj.garble.ui.theme.gap

private const val SCRAMBLE = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz0123456789+/=:~#%&"
private const val WORD_SCRAMBLE = "abcdeghknopqrsuvxyz0123456789"
private const val SETTLED = "01:/+=#*<>"
private const val WORD = "Garble"
const val OPENING_MS = 1900f

/** One character of the padlock: where it starts, where it lands and when. */
private class Glyph(val start: Offset, val target: Offset, val delay: Float, val travel: Float, val seed: Int, val dim: Boolean, val final: Char)

/** Points of a padlock in unit space (width 1, centred on 0,0), traced as dots for characters to land on. */
fun padlockPoints(): List<Pair<Offset, Boolean>> {
    val pts = mutableListOf<Pair<Offset, Boolean>>()
    val step = 0.072f
    // Body: rounded rectangle x -0.5..0.5, y -0.05..0.62, corner 0.13
    val l = -0.5f; val r = 0.5f; val t = -0.05f; val b = 0.62f; val cr = 0.13f
    fun line(a: Offset, z: Offset) { val n = max(1, (hypot(z.x - a.x, z.y - a.y) / step).toInt()); for (i in 0 until n) { val f = i / n.toFloat(); pts += Offset(a.x + (z.x - a.x) * f, a.y + (z.y - a.y) * f) to false } }
    fun arc(c: Offset, rad: Float, from: Float, to: Float) { val len = abs(to - from) * rad; val n = max(2, (len / step).toInt()); for (i in 0 until n) { val a = from + (to - from) * i / n; pts += Offset(c.x + rad * cos(a), c.y + rad * sin(a)) to false } }
    line(Offset(l + cr, t), Offset(r - cr, t)); arc(Offset(r - cr, t + cr), cr, -PI.toFloat() / 2, 0f)
    line(Offset(r, t + cr), Offset(r, b - cr)); arc(Offset(r - cr, b - cr), cr, 0f, PI.toFloat() / 2)
    line(Offset(r - cr, b), Offset(l + cr, b)); arc(Offset(l + cr, b - cr), cr, PI.toFloat() / 2, PI.toFloat())
    line(Offset(l, b - cr), Offset(l, t + cr)); arc(Offset(l + cr, t + cr), cr, PI.toFloat(), 1.5f * PI.toFloat())
    // Shackle: two legs and a half circle
    val sr = 0.29f; val legTop = -0.33f
    line(Offset(-sr, t), Offset(-sr, legTop)); arc(Offset(0f, legTop), sr, PI.toFloat(), 2 * PI.toFloat()); line(Offset(sr, legTop), Offset(sr, t))
    // Keyhole
    arc(Offset(0f, 0.22f), 0.075f, 0f, 2 * PI.toFloat())
    line(Offset(0f, 0.31f), Offset(0f, 0.44f)); pts += Offset(0f, 0.44f) to false
    // Faint texture inside the body
    var y = 0.05f
    while (y < 0.56f) { var x = -0.4f; while (x <= 0.41f) { if (hypot(x, y - 0.22f) > 0.15f && !(abs(x) < 0.06f && y in 0.3f..0.48f)) pts += Offset(x, y) to true; x += 0.115f }; y += 0.105f }
    return pts
}

private fun abs(f: Float) = kotlin.math.abs(f)
private fun easeOutCubic(f: Float) = 1f - (1f - f).pow(3)
private fun clamp01(f: Float) = min(1f, max(0f, f))

/** Full-screen opening. Tap to skip. Shows the finished picture straight away when the phone's animations are off. */
@Composable
fun OpeningScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val reduced = remember { runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
    val time = remember { Animatable(if (reduced) OPENING_MS else 0f) }
    val done by rememberUpdatedState(onFinished)
    LaunchedEffect(Unit) {
        if (!reduced) time.animateTo(OPENING_MS, tween(OPENING_MS.toInt(), easing = LinearEasing))
        delay(if (reduced) 700 else 260)
        done()
    }
    AuroraBackground(Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { done() }) {
        OpeningCanvas(time = { time.value }, modifier = Modifier.fillMaxSize().semantics { contentDescription = Str.t(R.string.garble_private_messages_in_any_app) })
    }
}

/** The drawing itself, driven by [time] in milliseconds (0..[OPENING_MS]). Also used for previews and tests. */
@Composable
fun OpeningCanvas(time: () -> Float, modifier: Modifier = Modifier, showFooter: Boolean = true) {
    val p = P
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val glyphStyle = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    val wordStyle = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 54.sp, letterSpacing = (-1).sp)
    val tagStyle = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = gap(0.2f))
    val footStyle = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, letterSpacing = gap(2.4f))
    val cache = remember { HashMap<String, TextLayoutResult>() }
    fun m(text: String, style: TextStyle, key: String): TextLayoutResult = cache.getOrPut(key + text) { measurer.measure(text, style) }
    val unit = remember { padlockPoints() }
    val layout = remember { arrayOfNulls<Any>(2) } // last size and its glyphs, so nothing is rebuilt each frame

    Canvas(modifier) {
        val t = time()
        val w = size.width; val h = size.height
        val lockSize = min(w * 0.34f, 150.dp.toPx())
        val centre = Offset(w / 2f, h * 0.40f)
        @Suppress("UNCHECKED_CAST")
        val glyphs: List<Glyph> = if (layout[0] == size) layout[1] as List<Glyph> else { val rnd = Random(7); unit.mapIndexed { i, (pt, dim) ->
            val ang = rnd.nextFloat() * 2 * PI.toFloat(); val dist = max(w, h) * (0.35f + rnd.nextFloat() * 0.55f)
            Glyph(
                start = Offset(centre.x + cos(ang) * dist, centre.y + sin(ang) * dist * 0.8f),
                target = Offset(centre.x + pt.x * lockSize, centre.y + pt.y * lockSize),
                delay = rnd.nextFloat() * 420f + (if (dim) 120f else 0f), travel = 560f + rnd.nextFloat() * 220f,
                seed = i * 31 + 7, dim = dim, final = SETTLED[rnd.nextInt(SETTLED.length)],
            )
        }.also { layout[0] = size; layout[1] = it } }

        // Glow behind the padlock as it forms
        val glow = clamp01((t - 700f) / 650f)
        if (glow > 0f) drawCircle(Brush.radialGradient(listOf(p.teal.copy(alpha = 0.30f * glow), Color.Transparent), center = centre.copy(y = centre.y + lockSize * 0.15f), radius = lockSize * 1.35f), radius = lockSize * 1.35f, center = centre.copy(y = centre.y + lockSize * 0.15f))

        for (g in glyphs) drawGlyph(g, t, p, glyphStyle, ::m)

        // Wordmark: each letter scrambles, then locks in from left to right
        val wordTop = centre.y + lockSize * 0.62f + 44.dp.toPx()
        val letters = WORD.map { m(it.toString(), wordStyle, "W") }
        val gap = (-1).dp.toPx()
        val total = letters.sumOf { it.size.width.toDouble() }.toFloat() + gap * (letters.size - 1)
        var x = (w - total) / 2f
        val appear = clamp01((t - 560f) / 260f)
        val sweepX = (t - 1420f) / 480f
        letters.forEachIndexed { k, final ->
            val lockAt = 880f + k * 105f
            val slotW = final.size.width.toFloat()
            if (t < lockAt) {
                if (appear > 0f) {
                    val c = WORD_SCRAMBLE[((t / 55f).toInt() * 7 + k * 13) % WORD_SCRAMBLE.length]
                    val lr = m(c.toString(), wordStyle, "W")
                    drawText(lr, color = p.muted.copy(alpha = 0.55f * appear), topLeft = Offset(x + (slotW - lr.size.width) / 2f, wordTop))
                }
            } else {
                val f = clamp01((t - lockAt) / 240f)
                val colour = lerp(p.teal, p.text, easeOutCubic(f))
                val rise = (1f - easeOutCubic(f)) * 6.dp.toPx()
                drawText(final, color = colour, topLeft = Offset(x, wordTop + rise))
                if (sweepX in -0.3f..1.3f) {
                    val band = Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = if (p.dark) 0.75f else 0.55f), 1f to Color.Transparent,
                        start = Offset(w * (sweepX - 0.18f) , wordTop), end = Offset(w * (sweepX + 0.02f), wordTop + final.size.height),
                    )
                    drawText(final, brush = band, topLeft = Offset(x, wordTop + rise))
                }
            }
            x += slotW + gap
        }

        // Tagline and footer
        val tagA = clamp01((t - 1300f) / 380f)
        if (tagA > 0f) {
            val tag = m(Str.t(R.string.private_messages_any_app), tagStyle, "T")
            drawText(tag, color = p.muted.copy(alpha = tagA), topLeft = Offset((w - tag.size.width) / 2f, wordTop + letters[0].size.height + 6.dp.toPx() + (1 - tagA) * 8.dp.toPx()))
        }
        if (showFooter) {
            val footA = clamp01((t - 1400f) / 400f)
            if (footA > 0f) {
                val foot = m(Str.t(R.string.torus_apps_footer), footStyle, "F")
                drawText(foot, color = p.faint.copy(alpha = footA), topLeft = Offset((w - foot.size.width) / 2f, h - foot.size.height - 54.dp.toPx()))
            }
        }
    }
}

private fun DrawScope.drawGlyph(g: Glyph, t: Float, p: Palette, style: TextStyle, m: (String, TextStyle, String) -> TextLayoutResult) {
    val local = (t - g.delay) / g.travel
    if (local <= -0.05f) return
    val f = easeOutCubic(clamp01(local))
    val pos = Offset(g.start.x + (g.target.x - g.start.x) * f, g.start.y + (g.target.y - g.start.y) * f)
    val arrived = local >= 1f
    val ch = if (arrived) g.final else SCRAMBLE[((t / 60f).toInt() + g.seed) % SCRAMBLE.length]
    val lr = m(ch.toString(), style, "G")
    val base = if (g.dim) 0.22f else 1f
    val colour = if (!arrived) p.muted.copy(alpha = 0.25f + 0.55f * f) else {
        val flash = clamp01((t - g.delay - g.travel) / 260f)
        lerp(Color.White, p.teal, easeOutCubic(flash)).copy(alpha = base)
    }
    drawText(lr, color = colour, topLeft = Offset(pos.x - lr.size.width / 2f, pos.y - lr.size.height / 2f))
}

/** The finished padlock on its own, used on the lock screen. */
@Composable
fun GlyphLock(size: Dp, modifier: Modifier = Modifier) {
    val p = P
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val unit = remember { padlockPoints() }
    val style = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = (size.value / 14.5f).sp)
    Box(modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val s = this.size.minDimension * 0.62f
            val c = Offset(this.size.width / 2f, this.size.height * 0.42f)
            drawCircle(Brush.radialGradient(listOf(p.teal.copy(alpha = 0.26f), Color.Transparent), center = c.copy(y = c.y + s * 0.15f), radius = s * 1.2f), radius = s * 1.2f, center = c.copy(y = c.y + s * 0.15f))
            val rnd = Random(7)
            unit.forEach { (pt, dim) ->
                val ch = SETTLED[rnd.nextInt(SETTLED.length)]
                val lr = measurer.measure(ch.toString(), style)
                drawText(lr, color = p.teal.copy(alpha = if (dim) 0.22f else 1f), topLeft = Offset(c.x + pt.x * s - lr.size.width / 2f, c.y + pt.y * s - lr.size.height / 2f))
            }
        }
    }
}
