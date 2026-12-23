package com.wifiknowledge.services.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment

@Composable
fun Card(accent: Color = Cyan, content: @Composable ColumnScope.() -> Unit) {
  val shape = RoundedCornerShape(16.dp)
  Column(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, accent.copy(alpha = 0.5f), shape).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, accent: Color = Green) {
  val c = if (enabled) accent else Dim
  Box(modifier.clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = if (enabled) 0.9f else 0.3f), RoundedCornerShape(14.dp))
    .clickable(enabled = enabled) { onClick() }.padding(horizontal = 16.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
    Text(text, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
  }
}

@Composable
fun KV(k: String, v: String?) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(k, color = Dim, fontSize = 13.sp); Text(v ?: "unavailable", color = if (v == null) Dim else TextColor, fontSize = 13.sp)
  }
}

@Composable fun Dot(on: Boolean) = Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Green else Dim.copy(alpha = 0.5f)))
