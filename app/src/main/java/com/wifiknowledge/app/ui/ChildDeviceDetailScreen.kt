package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt

@Composable
fun ChildDeviceDetailScreen(c: AppContainer, deviceId: String, back: () -> Unit) {
  val devices by c.mobileProtection.repo.devices.collectAsStateWithLifecycle()
  val d = devices.firstOrNull { it.deviceId == deviceId }
  var name by remember(deviceId) { mutableStateOf(d?.nickname ?: "") }
  var confirmUnlink by remember { mutableStateOf(false) }
  ScreenFrame("CHILD DEVICE", back) {
    if (d == null) { Body("This device is no longer paired."); return@ScreenFrame }
    GlassCard(accent = if (d.online) pal.green else pal.dim) {
      Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Dot(d.online); androidx.compose.material3.Text(d.nickname, color = pal.text, fontSize = 18.sp) }
      KV("Status", if (d.online) "Online" else "Offline (last seen ${Fmt.ago(d.lastSeen)})")
      KV("Model", d.model); KV("Android version", d.androidVersion)
      KV("Battery", d.batteryPercent?.let { "$it%" }); KV("Paired", Fmt.time(d.pairedAt)); KV("Last seen", Fmt.time(d.lastSeen))
      KV("Network address", d.ip)
    }
    GlassCard {
      H("Rename")
      WkField(name, { name = it }, "Device nickname")
      NeonButton("SAVE", { c.mobileProtection.repo.rename(d.deviceId, name.trim().ifEmpty { d.model }) }, accent = pal.cyan)
    }
    GlassCard(accent = pal.amber) {
      H("Not available in this stage", pal.amber)
      Body("Live location, camera, microphone, screen sharing, app usage and screen-time rules are not built yet for this device. They will appear here in a later update.", size = 12)
    }
    NeonButton("UNLINK DEVICE", { confirmUnlink = true }, accent = pal.red)
    if (confirmUnlink) Confirm("Unlink this device?", "${d.nickname} will stop being protected until paired again. The child app keeps its own copy of the credentials until it next tries to connect and is rejected.", "Unlink", {
      c.mobileProtection.repo.unlink(d.deviceId); confirmUnlink = false; back()
    }, { confirmUnlink = false })
  }
}
