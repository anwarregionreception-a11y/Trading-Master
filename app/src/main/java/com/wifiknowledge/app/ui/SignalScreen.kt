package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.domain.SignalMath

@Composable
fun SignalScreen(c: AppContainer, back: () -> Unit) {
  val vm = viewModel<SignalVM>()
  val s by c.snapshots.collectAsStateWithLifecycle()
  val hist by c.signal.history.collectAsStateWithLifecycle()
  val aps by c.signal.lastAps.collectAsStateWithLifecycle()
  val p = pal
  val r = s.rssiDbm
  val color = when { r == null -> p.dim; r >= -50 -> p.green; r >= -60 -> p.cyan; r >= -70 -> p.amber; else -> p.red }
  val recent = hist.takeLast(60).map { it.rssiDbm }
  val stab = SignalMath.stability(recent)
  ScreenFrame("WI-FI SIGNAL ANALYZER", back) {
    GlassCard(accent = color) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Gauge(r?.let { SignalMath.quality(it) } ?: 0, r?.let { "$it dBm" } ?: "—", "quality (estimate)", color)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Pill(r?.let { SignalMath.label(it).uppercase() } ?: "UNAVAILABLE", color)
          Body(r?.let { "${SignalMath.quality(it)} % estimated quality" } ?: "No signal reading")
          stab?.let { Body("${it.label} (±${String.format("%.1f", it.stdDev)} dB over ${recent.size} samples)") }
        }
      }
      KV("Frequency", s.frequencyMhz?.let { "$it MHz · ${SignalMath.band(it)}" }); KV("Channel", s.channel?.toString()); KV("Link speed", s.linkSpeedMbps?.let { "$it Mbps" })
    }
    GlassCard {
      H("Signal history (dBm)")
      LineChart(listOf(hist.takeLast(300).map { it.rssiDbm.toFloat() }), listOf(color), minY = -100f, maxY = -30f)
      Body(if (hist.size < 2) "Collecting samples… stay on this screen." else "${hist.size} samples · ${Fmt.time(hist.first().time)} to ${Fmt.time(hist.last().time)}", size = 12)
    }
    GlassCard {
      H("Nearby access points")
      NeonButton(if (vm.scanning) "SCANNING…" else "SCAN NEARBY NETWORKS", { vm.scan() }, enabled = !vm.scanning, accent = p.cyan)
      vm.outcome?.let { Body(it.note, if (it.denied) p.red else p.dim, 12) }
      if (aps.isEmpty()) Body("No results yet.")
      aps.sortedByDescending { it.rssiDbm }.take(25).forEach { a ->
        KV((a.ssid.ifBlank { "(hidden)" }) + if (a.bssid.equals(s.bssid, true)) "  ← connected" else "", "${a.rssiDbm} dBm · ch ${a.channel ?: "?"} · ${SignalMath.band(a.frequencyMhz)}")
      }
    }
    val f = s.frequencyMhz
    if (f != null) {
      val others = aps.filter { !it.bssid.equals(s.bssid, true) }.map { it.frequencyMhz to it.rssiDbm }
      val cg = SignalMath.congestion(f, others)
      GlassCard(accent = p.amber) {
        H("Channel congestion (estimate)", p.amber)
        KV("Your channel", "${s.channel} · congestion ${cg.label}")
        KV("Other APs on same channel", cg.sameChannel.toString()); if (f < 3000) KV("APs on overlapping channels", cg.overlapping.toString())
        if (f < 3000 && aps.isNotEmpty()) KV("Least busy of 1 / 6 / 11", SignalMath.bestChannel24(others).toString())
        Body("Android throttles Wi-Fi scans and hides some networks, so this sees only part of the neighbourhood. Channel width is not considered. Treat it as a hint, not a measurement.", size = 12)
      }
    }
  }
}
