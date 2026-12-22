package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.domain.AlertType

@Composable
fun AlertsScreen(c: AppContainer, back: () -> Unit) {
  val alerts by c.alerts.alerts.collectAsStateWithLifecycle()
  var notif by remember { mutableStateOf(c.settings.notifications) }
  var muted by remember { mutableStateOf(c.settings.mutedTypes) }
  val firstUnread = remember { alerts.filter { !it.read }.map { it.id }.toSet() }
  DisposableEffect(Unit) { onDispose { c.alerts.markAllRead() } }
  ScreenFrame("SECURITY ALERTS", back) {
    GlassCard {
      H("Notification controls")
      SwitchRow("Show notifications", notif, { notif = it; c.settings.notifications = it })
      AlertType.entries.forEach { t ->
        SwitchRow(t.label, t !in muted, { on -> muted = if (on) muted - t else muted + t; c.settings.mutedTypes = muted })
      }
      Body("Muted types are still saved in the history below.", size = 12)
    }
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
      H("History (${alerts.size})")
      if (alerts.isNotEmpty()) NeonButton("CLEAR", { c.alerts.clear() }, accent = pal.red)
    }
    if (alerts.isEmpty()) Body("No alerts yet.")
    alerts.forEach { a ->
      GlassCard(accent = if (a.id in firstUnread) pal.amber else pal.cyan) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(a.type.label.uppercase(), pal.cyan); if (a.id in firstUnread) Pill("NEW", pal.amber) }
        Text(a.title, color = pal.text, fontSize = 15.sp); Body(a.message); Body(Fmt.time(a.time), size = 11)
      }
    }
  }
}
