package com.wifiknowledge.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

val pal: Palette @Composable get() = LocalPalette.current

@Composable
fun Backdrop(content: @Composable BoxScope.() -> Unit) {
  val p = pal
  Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg, p.bg2, p.bg))), content = content)
}

@Composable
fun ScreenFrame(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
  val p = pal
  Backdrop {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
      Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
          Text("‹", color = p.cyan, fontSize = 30.sp, modifier = Modifier.clickable { onBack() }.padding(end = 14.dp, start = 2.dp))
        }
        Text(title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        content()
        Spacer(Modifier.height(24.dp))
      }
    }
  }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, accent: Color = pal.cyan, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
  val shape = RoundedCornerShape(18.dp)
  var m = modifier.fillMaxWidth().clip(shape).background(pal.card)
    .border(1.dp, Brush.linearGradient(listOf(accent.copy(alpha = 0.75f), accent.copy(alpha = 0.10f))), shape)
  if (onClick != null) m = m.clickable { onClick() }
  Column(m.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable fun H(text: String, color: Color = pal.cyan) =
  Text(text.uppercase(), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontFamily = FontFamily.Monospace)

@Composable fun Body(text: String, color: Color = pal.dim, size: Int = 13) = Text(text, color = color, fontSize = size.sp, lineHeight = (size + 5).sp)

@Composable
fun KV(k: String, v: String?, valueColor: Color = pal.text) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(k, color = pal.dim, fontSize = 13.sp, modifier = Modifier.weight(0.42f))
    Text(v ?: "unavailable", color = if (v == null) pal.dim else valueColor, fontSize = 13.sp, fontFamily = FontFamily.Monospace,
      modifier = Modifier.weight(0.58f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
  }
}

@Composable
fun Pill(text: String, color: Color) {
  Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp))
}

@Composable
fun NeonButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, accent: Color = pal.green) {
  val c = if (enabled) accent else pal.dim
  Box(modifier.clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = if (enabled) 0.9f else 0.3f), RoundedCornerShape(14.dp))
    .clickable(enabled = enabled) { onClick() }.padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
    Text(text, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
  }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
  val c = if (selected) pal.cyan else pal.dim
  Text(text, color = c, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = if (selected) 0.18f else 0.06f))
      .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(50)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun WkField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, number: Boolean = false, password: Boolean = false, single: Boolean = true) {
  OutlinedTextField(value, onChange, label = { Text(label) }, modifier = modifier.fillMaxWidth(), singleLine = single,
    keyboardOptions = KeyboardOptions(keyboardType = if (number) androidx.compose.ui.text.input.KeyboardType.Number else androidx.compose.ui.text.input.KeyboardType.Text),
    visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = pal.cyan, unfocusedBorderColor = pal.dim.copy(alpha = 0.5f), focusedTextColor = pal.text, unfocusedTextColor = pal.text,
      focusedLabelColor = pal.cyan, unfocusedLabelColor = pal.dim, cursorColor = pal.cyan))
}

@Composable
fun Dot(on: Boolean) = Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) pal.green else pal.dim.copy(alpha = 0.5f)))

@Composable
fun LineChart(series: List<List<Float>>, colors: List<Color>, modifier: Modifier = Modifier.fillMaxWidth().height(110.dp), minY: Float? = null, maxY: Float? = null) {
  val grid = pal.dim.copy(alpha = 0.18f)
  Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.12f))) {
    val all = series.flatten()
    if (all.size < 2) return@Canvas
    val lo = minY ?: all.min(); val hi = (maxY ?: all.max()).let { if (it - lo < 1e-3f) lo + 1f else it }
    for (i in 1..3) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1f)
    series.forEachIndexed { si, vals ->
      if (vals.size < 2) return@forEachIndexed
      val path = Path()
      vals.forEachIndexed { i, v ->
        val x = size.width * i / (vals.size - 1)
        val y = size.height - (v - lo) / (hi - lo) * size.height * 0.9f - size.height * 0.05f
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      }
      drawPath(path, colors[si % colors.size], style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
  }
}

@Composable
fun Gauge(percent: Int, big: String, small: String, color: Color, modifier: Modifier = Modifier.size(150.dp)) {
  val anim by animateFloatAsState(percent.coerceIn(0, 100) / 100f, tween(700), label = "g")
  val track = pal.dim.copy(alpha = 0.2f)
  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize().padding(8.dp)) {
      drawArc(track, 135f, 270f, false, style = Stroke(16f, cap = StrokeCap.Round))
      drawArc(color, 135f, 270f * anim, false, style = Stroke(16f, cap = StrokeCap.Round))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(big, color = pal.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
      Text(small, color = pal.dim, fontSize = 11.sp)
    }
  }
}

/** Decorative animation. Dots are real: one per device currently seen online (positions are only for looks). */
@Composable
fun Radar(deviceCount: Int, connected: Boolean, modifier: Modifier = Modifier.fillMaxWidth().height(150.dp)) {
  val t = rememberInfiniteTransition(label = "radar")
  val ang by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3500, easing = LinearEasing)), label = "a")
  val cyan = pal.cyan; val green = pal.green
  Canvas(modifier) {
    val c = Offset(size.width / 2, size.height / 2)
    val r = minOf(size.width, size.height) / 2 - 6f
    for (i in 1..3) drawCircle(cyan.copy(alpha = 0.18f), r * i / 3, c, style = Stroke(1.5f))
    if (connected) {
      val rad = Math.toRadians(ang.toDouble())
      drawLine(Brush.linearGradient(listOf(cyan.copy(alpha = 0f), cyan), c, Offset(c.x + (r * cos(rad)).toFloat(), c.y + (r * sin(rad)).toFloat())),
        c, Offset(c.x + (r * cos(rad)).toFloat(), c.y + (r * sin(rad)).toFloat()), 4f)
    }
    drawCircle(green, 7f, c)
    for (i in 0 until deviceCount.coerceAtMost(40)) {
      val a = i * 2.399963 // golden angle spreads the dots
      val d = r * (0.25f + 0.7f * ((i * 37 % 100) / 100f))
      drawCircle(green.copy(alpha = 0.85f), 4.5f, Offset(c.x + (d * cos(a)).toFloat(), c.y + (d * sin(a)).toFloat()))
    }
  }
}

@Composable
fun Confirm(title: String, text: String, ok: String, onOk: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton(onClick = onOk) { Text(ok) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, sub: String? = null) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(label, color = pal.text, fontSize = 14.sp); if (sub != null) Body(sub, size = 12) }
    Switch(checked, onChange)
  }
}
