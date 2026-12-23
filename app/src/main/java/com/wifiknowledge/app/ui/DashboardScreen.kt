package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Perms
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.domain.SignalMath

@Composable
fun DashboardScreen(c: AppContainer, missing: List<String>, requestPerm: (String) -> Unit, go: (Route) -> Unit) {
  val s by c.snapshots.collectAsStateWithLifecycle()
  val devices by c.discovery.devices.collectAsStateWithLifecycle()
  val scan by c.discovery.state.collectAsStateWithLifecycle()
  val alerts by c.alerts.alerts.collectAsStateWithLifecycle()
  val sec by c.securityReport.collectAsStateWithLifecycle()
  val traffic = viewModel<TrafficVM>()
  val samples by traffic.samples.collectAsStateWithLifecycle()
  val online = devices.count { it.online }
  val p = pal

  ScreenFrame("WIFI KNOWLEDGE", null) {
    GlassCard {
      Radar(online, s.connected)
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dot(s.connected)
        Text2(if (s.connected) (s.ssid ?: "Wi-Fi connected (name hidden)") else "Not connected to Wi-Fi")
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(if (s.connected) "CONNECTED" else "OFFLINE", if (s.connected) p.green else p.red)
        if (s.connected) Pill(if (s.internetValidated) "INTERNET OK" else "NO INTERNET", if (s.internetValidated) p.cyan else p.amber)
      }
    }

    for (perm in missing) {
      GlassCard(accent = p.amber) {
        H(Perms.title(perm), p.amber)
        Body(Perms.explanation(perm))
        NeonButton("ALLOW", { requestPerm(perm) }, accent = p.amber)
      }
    }
    if (s.connected && s.ssid == null && missing.none { it.endsWith("FINE_LOCATION") }) {
      GlassCard(accent = p.amber) { Body("The Wi-Fi name is hidden. Android only shows it while the phone's Location switch is on (Settings > Location).") }
    }

    GlassCard {
      H("1 · Network information")
      KV("SSID", s.ssid); KV("BSSID", s.bssid); KV("Local IP", s.localIp); KV("Gateway", s.gatewayIp)
      KV("Subnet", s.subnetText); KV("DNS", s.dns.joinToString().ifEmpty { null })
      KV("Frequency", s.frequencyMhz?.let { "$it MHz (${SignalMath.band(it)})" }); KV("Channel", s.channel?.toString())
      KV("Link speed", s.linkSpeedMbps?.let { "$it Mbps" })
      KV("Signal", s.rssiDbm?.let { "$it dBm · ${SignalMath.label(it)}" })
      KV("Signal quality (estimate)", s.rssiDbm?.let { "${SignalMath.quality(it)} %" })
      KV("Security", s.security?.type?.label)
    }

    SummaryCard("2 · Connected devices", go = { go(Route.Devices) }, accent = p.green) {
      Body("$online online of ${devices.size} known" + if (scan.lastScanAt > 0) " · scanned ${Fmt.ago(scan.lastScanAt)}" else " · no scan yet")
    }
    SummaryCard("3 · Network security", go = { go(Route.Security) }, accent = sec?.let { if (it.score >= 75) p.green else if (it.score >= 50) p.amber else p.red } ?: p.cyan) {
      Body(sec?.let { "Score ${it.score}/100 (grade ${it.grade}) · ${it.findings.count { f -> f.deduction > 0 }} issue(s)" } ?: "Calculating…")
    }
    SummaryCard("4 · Traffic monitor (this phone)", go = { go(Route.Traffic) }) {
      val l = samples.lastOrNull()
      Body(if (l == null) "Measuring…" else "↓ ${Fmt.speed(l.rxBps)}   ↑ ${Fmt.speed(l.txBps)}")
    }
    SummaryCard("5 · Wi-Fi signal analyzer", go = { go(Route.Signal) }) {
      Body(s.rssiDbm?.let { "$it dBm · ${SignalMath.label(it)} (quality is an estimate)" } ?: "Signal unavailable")
    }
    SummaryCard("6 · Network diagnostics", go = { go(Route.Diagnostics) }) { Body("Ping · DNS · gateway · internet · traceroute · stability") }
    val unread = alerts.count { !it.read }
    SummaryCard("7 · Security alerts", go = { go(Route.Alerts) }, accent = if (unread > 0) p.amber else p.cyan) {
      Body(if (unread > 0) "$unread unread alert(s)" else "No unread alerts · ${alerts.size} in history")
    }
    val children by c.mobileProtection.repo.devices.collectAsStateWithLifecycle()
    SummaryCard("8 · Mobile Protection (parental control)", go = { go(Route.MobileProtection) }, accent = p.green) {
      Body(if (children.isEmpty()) "No child devices paired yet" else "${children.count { it.online }} online of ${children.size} child device(s)")
    }

    H("More")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      NeonButton("ACCESS CONTROL", { go(Route.Access()) }, Modifier.weight(1f), accent = p.amber)
      NeonButton("INVENTORY", { go(Route.Inventory) }, Modifier.weight(1f), accent = p.cyan)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      NeonButton("REPORTS", { go(Route.Reports) }, Modifier.weight(1f), accent = p.cyan)
      NeonButton("SETTINGS", { go(Route.Settings) }, Modifier.weight(1f), accent = p.cyan)
    }
  }
}

@Composable
fun Text2(t: String) = androidx.compose.material3.Text(t, color = pal.text, fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)

@Composable
fun SummaryCard(title: String, go: () -> Unit, accent: Color = pal.cyan, content: @Composable ColumnScope.() -> Unit) {
  GlassCard(accent = accent, onClick = go) { H(title, accent); content() }
}
