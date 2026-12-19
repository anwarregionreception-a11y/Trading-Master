package com.trademaster.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Hx {
    val bg = Color(0xFF030806)
    val panel = Color(0xFF0A1511)
    val line = Color(0xFF14382A)
    val neon = Color(0xFF00FF9C)
    val cyan = Color(0xFF00E5FF)
    val red = Color(0xFFFF2E63)
    val amber = Color(0xFFFFC400)
    val dim = Color(0xFF6E9C88)
    val text = Color(0xFFD8FFEF)
}

val Mono = FontFamily.Monospace

@Composable
fun HxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Hx.neon, onPrimary = Color.Black, background = Hx.bg, surface = Hx.panel,
            onSurface = Hx.text, onBackground = Hx.text, secondary = Hx.cyan, error = Hx.red,
        ),
        content = content,
    )
}

@Composable
fun T(
    text: String,
    color: Color = Hx.text,
    size: TextUnit = 14.sp,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Text(text, color = color, fontSize = size, fontFamily = Mono, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = modifier)
}

@Composable
fun Panel(modifier: Modifier = Modifier, border: Color = Hx.line, content: @Composable () -> Unit) {
    Box(
        modifier
            .background(Hx.panel.copy(alpha = 0.92f), RoundedCornerShape(10.dp))
            .border(BorderStroke(1.dp, border), RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) { content() }
}

@Composable
fun HxButton(label: String, color: Color = Hx.neon, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = if (enabled) color else Hx.dim
    Box(
        modifier
            .fillMaxWidth()
            .border(BorderStroke(1.5.dp, c), RoundedCornerShape(8.dp))
            .background(c.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(PaddingValues(vertical = 14.dp, horizontal = 16.dp)),
        contentAlignment = Alignment.Center,
    ) { T("[ $label ]", c, 15.sp, bold = true) }
}
