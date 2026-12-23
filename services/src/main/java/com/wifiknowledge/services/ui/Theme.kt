package com.wifiknowledge.services.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF05080F); val Bg2 = Color(0xFF0B1730); val TextColor = Color(0xFFE6F1FF); val Dim = Color(0xFF8FA3BF)
val Green = Color(0xFF39FF88); val Cyan = Color(0xFF00E5FF); val Amber = Color(0xFFFFB020); val Red = Color(0xFFFF4D6D)

@Composable
fun ServicesTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, secondary = Green, background = Bg, surface = Bg2, onSurface = TextColor, onBackground = TextColor, onPrimary = Bg), content = content)
}

@Composable
fun Frame(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
  Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Bg2, Bg))).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
    Text(title.uppercase(), color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

@Composable fun Head(t: String, c: Color = Cyan) = Text(t.uppercase(), color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold)
@Composable fun Txt(t: String, c: Color = Dim, size: Int = 13) = Text(t, color = c, fontSize = size.sp, lineHeight = (size + 5).sp)
