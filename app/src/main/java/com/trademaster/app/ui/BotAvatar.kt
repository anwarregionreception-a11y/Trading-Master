package com.trademaster.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A holographic AI face drawn in code. Colour, eyes, brows and the rotating rings follow the bot's REAL state:
 * scanning makes the eyes sweep, analysing narrows them, an error makes the hologram flicker red, and the mouth
 * line only moves while the voice is really speaking.
 */
@Composable
fun BotAvatar(state: BotState, accent: Color, speaking: Boolean, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "bot")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val sec = t * 12f
    val working = state != BotState.IDLE && state != BotState.WAITING && state != BotState.SIGNAL_READY
    val color = when (state) { BotState.ERROR -> Hx.red; BotState.CONNECTING -> Hx.amber; BotState.WAITING -> Hx.amber; else -> accent }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val cx = w / 2; val cy = h / 2
        val s = minOf(w, h)
        val flicker = if (state == BotState.ERROR && ((sec * 9).toInt() % 5 == 0)) 0.35f else 1f
        val a = flicker

        // background glow
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.22f * a), Color.Transparent), center = Offset(cx, cy), radius = s * 0.62f), s * 0.62f, Offset(cx, cy))

        // rings
        val speed = if (working) 60f else 14f
        rotate(sec * speed, Offset(cx, cy)) {
            drawCircle(color.copy(alpha = 0.55f * a), s * 0.47f, Offset(cx, cy), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.05f, s * 0.03f))))
        }
        rotate(-sec * speed * 0.6f, Offset(cx, cy)) {
            drawCircle(color.copy(alpha = 0.35f * a), s * 0.43f, Offset(cx, cy), style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(s * 0.012f, s * 0.02f))))
        }
        for (k in 0 until 36) {
            val ang = (k * 10f + sec * (if (working) 40f else 8f)) * (PI / 180.0).toFloat()
            val len = if (k % 3 == 0) s * 0.03f else s * 0.015f
            val r1 = s * 0.49f
            drawLine(color.copy(alpha = 0.4f * a), Offset(cx + cos(ang) * r1, cy + sin(ang) * r1), Offset(cx + cos(ang) * (r1 - len), cy + sin(ang) * (r1 - len)), 1.5f)
        }

        // head
        val hw = s * 0.46f; val hh = s * 0.66f
        val top = cy - hh / 2; val bottom = cy + hh / 2
        val head = Path().apply {
            moveTo(cx, top)
            cubicTo(cx + hw * 0.55f, top, cx + hw * 0.62f, cy - hh * 0.05f, cx + hw * 0.5f, cy + hh * 0.22f)
            cubicTo(cx + hw * 0.42f, cy + hh * 0.42f, cx + hw * 0.2f, bottom, cx, bottom)
            cubicTo(cx - hw * 0.2f, bottom, cx - hw * 0.42f, cy + hh * 0.42f, cx - hw * 0.5f, cy + hh * 0.22f)
            cubicTo(cx - hw * 0.62f, cy - hh * 0.05f, cx - hw * 0.55f, top, cx, top)
            close()
        }
        drawPath(head, Brush.verticalGradient(listOf(color.copy(alpha = 0.16f * a), Color(0xFF020807).copy(alpha = 0.92f)), top, bottom))
        clipPath(head) {
            // face mesh
            var y = top
            while (y < bottom) { drawLine(color.copy(alpha = 0.07f * a), Offset(cx - hw, y), Offset(cx + hw, y), 1f); y += s * 0.018f }
            for (k in 1..4) drawOval(color.copy(alpha = 0.10f * a), Offset(cx - hw * k / 8f, top), Size(hw * k / 4f, hh), style = Stroke(1f))
            drawLine(color.copy(alpha = 0.10f * a), Offset(cx, top), Offset(cx, bottom), 1f)
            // scan band
            val band = top + ((sec * (if (working) 0.55f else 0.2f)) % 1f) * hh
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, color.copy(alpha = 0.35f * a), Color.Transparent), band - s * 0.05f, band + s * 0.05f), Offset(cx - hw, band - s * 0.05f), Size(hw * 2, s * 0.1f))
        }
        drawPath(head, color.copy(alpha = 0.85f * a), style = Stroke(2.5f))

        // eyes: gaze, blink, narrowing
        val phase = (sec) % 4f
        val blink = if (phase > 3.85f) (1f - abs(phase - 3.925f) / 0.075f).coerceIn(0f, 1f) else 0f
        val openBase = when (state) {
            BotState.ANALYZING_CANDLES, BotState.CHECKING_INDICATORS, BotState.STUDYING_STRUCTURE, BotState.COMPARING_STRATEGIES, BotState.CHECKING_RISK -> 0.6f
            BotState.WAITING -> 0.75f
            BotState.ERROR -> 0.5f
            else -> 1f
        }
        val open = openBase * (1f - 0.92f * blink)
        val gazeX = when (state) {
            BotState.SCANNING_COINS, BotState.READING_CHARTS -> sin(sec * 1.6f) * hw * 0.07f
            BotState.CONNECTING -> sin(sec * 3f) * hw * 0.03f
            BotState.IDLE, BotState.WAITING -> sin(sec * 0.5f) * hw * 0.02f
            else -> sin(sec * 0.9f) * hw * 0.015f
        }
        val gazeY = if (working) cos(sec * 1.1f) * hh * 0.008f else 0f
        val eyeY = cy - hh * 0.09f
        val ew = hw * 0.2f
        val eh = hh * 0.035f * open
        for (side in listOf(-1f, 1f)) {
            val ex = cx + side * hw * 0.2f
            val eye = Path().apply {
                moveTo(ex - ew, eyeY)
                quadraticTo(ex, eyeY - eh * 2f - 1f, ex + ew, eyeY)
                quadraticTo(ex, eyeY + eh * 2f + 1f, ex - ew, eyeY)
                close()
            }
            drawPath(eye, color.copy(alpha = 0.12f * a))
            drawPath(eye, color.copy(alpha = 0.95f * a), style = Stroke(2f))
            if (open > 0.15f) {
                val ix = ex + gazeX; val iy = eyeY + gazeY
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.9f * a), color.copy(alpha = 0.15f * a), Color.Transparent), Offset(ix, iy), ew * 0.9f), ew * 0.9f, Offset(ix, iy))
                drawCircle(Color(0xFF020807), ew * 0.22f * open.coerceAtLeast(0.5f), Offset(ix, iy))
                drawCircle(Color.White.copy(alpha = 0.85f * a), ew * 0.07f, Offset(ix - ew * 0.12f, iy - eh * 0.5f))
            }
            // brow: lowered and angled when focused, raised when idle
            val focus = if (working && state != BotState.CONNECTING) 1f else 0f
            val by = eyeY - hh * (0.075f - 0.02f * focus)
            val tilt = -side * hh * 0.012f * focus
            drawLine(color.copy(alpha = 0.7f * a), Offset(ex - ew, by - tilt), Offset(ex + ew, by + tilt), 3f)
        }
        // nose
        drawLine(color.copy(alpha = 0.35f * a), Offset(cx, eyeY + hh * 0.03f), Offset(cx - hw * 0.03f, cy + hh * 0.1f), 1.5f)
        drawLine(color.copy(alpha = 0.35f * a), Offset(cx - hw * 0.03f, cy + hh * 0.1f), Offset(cx + hw * 0.03f, cy + hh * 0.105f), 1.5f)
        // mouth: a flat line, a waveform only while the voice is really speaking
        val my = cy + hh * 0.27f
        val mw = hw * 0.2f
        val amp = if (speaking) hh * 0.022f else 0f
        val mouth = Path()
        for (k in 0..40) {
            val px = cx - mw + (2 * mw) * k / 40f
            val env = 1f - abs((k - 20) / 20f)
            val py = my + sin(sec * 22f + k * 0.8f) * amp * env
            if (k == 0) mouth.moveTo(px, py) else mouth.lineTo(px, py)
        }
        drawPath(mouth, color.copy(alpha = 0.85f * a), style = Stroke(2.5f))
        // data particles rising around the head
        for (k in 0 until 14) {
            val seed = k * 0.618f
            val px = cx + (((seed * 7.3f) % 1f) - 0.5f) * s * 0.95f
            val prog = ((sec * (0.12f + (k % 4) * 0.03f) + seed) % 1f)
            val py = cy + s * 0.5f - prog * s
            drawCircle(color.copy(alpha = (1f - abs(prog - 0.5f) * 2f) * 0.5f * a), 1.8f, Offset(px, py))
        }
    }
}
