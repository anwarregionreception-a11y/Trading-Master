package com.trademaster.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp

private const val GLYPHS = "01ABCDEF<>/\\|\$%#@+=*"

/** Falling green code in the background. Purely decoration. */
@Composable
fun MatrixRain(modifier: Modifier = Modifier.fillMaxSize(), strength: Float = 0.55f) {
    val transition = rememberInfiniteTransition(label = "rain")
    val t by transition.animateFloat(0f, 3000f, infiniteRepeatable(tween(3_000_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val paint = remember { Paint().apply { typeface = Typeface.MONOSPACE; isAntiAlias = true } }
    Canvas(modifier) {
        val textPx = 13.sp.toPx()
        paint.textSize = textPx
        val colW = textPx * 0.95f
        val rowH = textPx * 1.15f
        val cols = (size.width / colW).toInt() + 1
        val rows = (size.height / rowH).toInt() + 1
        val trail = 16
        drawIntoCanvas { canvas ->
            for (col in 0 until cols) {
                val speed = 5f + (col * 7 % 9)
                val head = (t * speed + (col * 37 % 101)) % (rows + trail)
                for (k in 0 until trail) {
                    val row = head.toInt() - k
                    if (row < 0 || row >= rows) continue
                    val fade = 1f - k / trail.toFloat()
                    val a = (255 * strength * fade).toInt().coerceIn(0, 255)
                    paint.color = if (k == 0) android.graphics.Color.argb((255 * strength).toInt(), 200, 255, 230)
                    else android.graphics.Color.argb(a, 0, 255, 156)
                    val g = GLYPHS[(row * 31 + col * 17 + (t * 3).toInt() / (1 + col % 4)).mod(GLYPHS.length)]
                    canvas.nativeCanvas.drawText(g.toString(), col * colW, row * rowH, paint)
                }
            }
        }
    }
}
