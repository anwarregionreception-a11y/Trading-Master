package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.mobile_protection.ChildDevice

@Composable
fun MobileProtectionScreen(c: AppContainer, back: () -> Unit, go: (Route) -> Unit) {
  val ctx = androidx.compose.ui.platform.LocalContext.current
  androidx.compose.runtime.LaunchedEffect(Unit) { com.wifiknowledge.app.mobile_protection.ProtectionService.start(ctx) }
  val devices by c.mobileProtection.repo.devices.collectAsStateWithLifecycle()
  val pending by c.mobileProtection.repo.pendingFlow.collectAsStateWithLifecycle()
  val p = pal
  val online = devices.count { it.online }
  ScreenFrame("MOBILE PROTECTION", back) {
    GlassCard(accent = p.green) {
      H("Protection status")
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        StatBlock("Total", devices.size.toString(), p.text)
        StatBlock("Online", online.toString(), p.green)
        StatBlock("Offline", (devices.size - online).toString(), p.dim)
        StatBlock("Pending", pending.size.toString(), if (pending.isNotEmpty()) p.amber else p.dim)
      }
      Body("Local mode: works only while this phone's Wi-Fi matches the child device's Wi-Fi, and only while this screen's service is running. No internet-wide (Firebase) backend is connected yet.", size = 12)
    }

    if (pending.isNotEmpty()) GlassCard(accent = p.amber) {
      H("Pairing requests", p.amber)
      pending.forEach { req ->
        Body("${req.deviceModel} (Android ${req.androidVersion}) wants to pair.", p.text)
        Body("Confirm the 6-digit code on this screen matches what you saw when you generated the QR, then approve.", size = 12)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          NeonButton("APPROVE", { c.mobileProtection.repo.approve(req.pairingId) }, accent = p.green)
          NeonButton("REJECT", { c.mobileProtection.repo.reject(req.pairingId) }, accent = p.red)
        }
      }
    }

    NeonButton("+ ADD CHILD DEVICE", { go(Route.AddChildDevice) }, Modifier.fillMaxWidth(), accent = p.green)

    H("Child devices")
    if (devices.isEmpty()) Body("No devices paired yet. Install the \"Services\" app on the child's phone, then Add Child Device here.")
    devices.sortedByDescending { it.online }.forEach { d ->
      GlassCard(accent = if (d.online) p.green else p.dim, onClick = { go(Route.ChildDeviceDetail(d.deviceId)) }) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Dot(d.online)
          Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(d.nickname, color = p.text, fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp))
            Body("${d.model} · Android ${d.androidVersion}" + (d.batteryPercent?.let { " · $it% battery" } ?: ""), size = 12)
          }
          Body(if (d.online) "online" else "last seen ${Fmt.ago(d.lastSeen)}", size = 12)
        }
      }
    }

    GlassCard(accent = p.amber) {
      H("Coming in later updates", p.amber)
      Body("Live location, camera, microphone and screen sharing, app-usage dashboard, screen-time schedules, and an internet-wide (Firebase) backend so pairing works across different networks. This stage only covers pairing and the device list.", size = 12)
    }
  }
}

@Composable
private fun StatBlock(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
  Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
    androidx.compose.material3.Text(value, color = color, fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    Body(label, size = 11)
  }
}
