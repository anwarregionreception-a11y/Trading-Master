package com.wifiknowledge.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class Palette(
  val bg: Color, val bg2: Color, val card: Color, val text: Color, val dim: Color,
  val green: Color, val cyan: Color, val amber: Color, val red: Color, val dark: Boolean,
)

val DarkPalette = Palette(Color(0xFF05080F), Color(0xFF0B1730), Color(0x14FFFFFF), Color(0xFFE6F1FF), Color(0xFF8FA3BF),
  Color(0xFF39FF88), Color(0xFF00E5FF), Color(0xFFFFB020), Color(0xFFFF4D6D), true)
val MidnightPalette = DarkPalette.copy(bg = Color(0xFF000000), bg2 = Color(0xFF050B18))
val LightPalette = Palette(Color(0xFFF3F6FB), Color(0xFFE3EBF7), Color(0xCCFFFFFF), Color(0xFF0F1B2D), Color(0xFF55667C),
  Color(0xFF0A9B4B), Color(0xFF0089A8), Color(0xFFB97700), Color(0xFFC62848), false)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

@Composable
fun WkTheme(theme: String, content: @Composable () -> Unit) {
  val p = when (theme) { "light" -> LightPalette; "midnight" -> MidnightPalette; else -> DarkPalette }
  val scheme = if (p.dark) darkColorScheme(primary = p.cyan, secondary = p.green, background = p.bg, surface = p.bg2, onSurface = p.text, onBackground = p.text, onPrimary = p.bg)
  else lightColorScheme(primary = p.cyan, secondary = p.green, background = p.bg, surface = p.bg2, onSurface = p.text, onBackground = p.text, onPrimary = Color.White)
  CompositionLocalProvider(LocalPalette provides p) { MaterialTheme(colorScheme = scheme, content = content) }
}
