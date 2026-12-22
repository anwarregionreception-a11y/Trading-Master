package com.wifiknowledge.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.diagnostics.HopKind

@Composable
fun DiagnosticsScreen(c: AppContainer, back: () -> Unit) {
  val vm = viewModel<DiagVM>()
  val results by c.diagResults.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  val busy = vm.running != null
  ScreenFrame("NETWORK DIAGNOSTICS", back) {
    GlassCard {
      H("Target")
      WkField(vm.host, { vm.host = it.trim() }, "Host or IP (only test destinations you are allowed to)")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton("PING", { vm.ping() }, Modifier.weight(1f), enabled = !busy)
        NeonButton("DNS LOOKUP", { vm.dns() }, Modifier.weight(1f), enabled = !busy, accent = pal.cyan)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton("LATENCY / LOSS", { vm.latency() }, Modifier.weight(1f), enabled = !busy, accent = pal.cyan)
        NeonButton("TRACEROUTE", { vm.trace() }, Modifier.weight(1f), enabled = !busy)
      }
      vm.running?.let { Body(it, pal.amber) }
    }
    GlassCard {
      H("One-tap tests")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton("GATEWAY", { vm.gateway() }, Modifier.weight(1f), enabled = !busy)
        NeonButton("INTERNET", { vm.internet() }, Modifier.weight(1f), enabled = !busy)
      }
      NeonButton("STABILITY TEST (30 s)", { vm.stability() }, Modifier.fillMaxWidth(), enabled = !busy, accent = pal.cyan)
      NeonButton("EXPORT NETWORK INFO", {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.exportText())
        ctx.startActivity(Intent.createChooser(i, "Share network info").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }, Modifier.fillMaxWidth(), accent = pal.cyan)
    }
    if (vm.hops.isNotEmpty()) GlassCard {
      H("Traceroute")
      vm.hops.forEach { h -> Body("${h.ttl}.  " + if (h.kind == HopKind.NONE) "* no answer" else "${h.ip}  ${h.ms?.let { String.format("%.1f ms", it) } ?: ""}" + if (h.kind == HopKind.REACHED) "  (target)" else "", pal.text, 12) }
    }
    H("Results")
    if (results.isEmpty()) Body("No tests run yet.")
    results.takeLast(30).reversed().forEach { r ->
      GlassCard(accent = if (r.ok) pal.green else pal.red) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(if (r.ok) "OK" else "FAIL", if (r.ok) pal.green else pal.red); Text(r.name, color = pal.text, fontSize = 14.sp) }
        Body(r.summary); Body(Fmt.time(r.time), size = 11)
      }
    }
  }
}
