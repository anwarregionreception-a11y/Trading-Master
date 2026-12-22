package com.wifiknowledge.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.core.Fmt

@Composable
fun TrafficScreen(back: () -> Unit) {
  val vm = viewModel<TrafficVM>()
  val samples by vm.samples.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  var hasAccess by remember { mutableStateOf(vm.c.traffic.hasUsageAccess()) }
  LifecycleResumeEffect(Unit) { hasAccess = vm.c.traffic.hasUsageAccess(); if (hasAccess) vm.loadUsage(); onPauseOrDispose {} }
  val last = samples.lastOrNull()
  val (rxT, txT) = remember(samples.size) { vm.c.traffic.sessionTotals() }
  ScreenFrame("TRAFFIC MONITOR", back) {
    GlassCard {
      H("Live speed · this phone")
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column { Body("DOWNLOAD"); androidx.compose.material3.Text(Fmt.speed(last?.rxBps ?: 0), color = pal.green, fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)) }
        Column { Body("UPLOAD"); androidx.compose.material3.Text(Fmt.speed(last?.txBps ?: 0), color = pal.cyan, fontSize = androidx.compose.ui.unit.TextUnit(22f, androidx.compose.ui.unit.TextUnitType.Sp)) }
      }
      LineChart(listOf(samples.map { it.rxBps.toFloat() }, samples.map { it.txBps.toFloat() }), listOf(pal.green, pal.cyan), minY = 0f)
      Body("Last ${samples.size} seconds (history is kept while this screen is open).", size = 12)
      KV("Downloaded since opened", Fmt.bytes(rxT)); KV("Uploaded since opened", Fmt.bytes(txT))
      KV("Connection", if (vm.c.snapshots.value.connected) "Wi-Fi connected" else "Not on Wi-Fi")
    }
    GlassCard {
      H("Wi-Fi usage per app")
      if (!hasAccess) {
        Body("Android shows per-app data only after you grant \"Usage access\" to Wifi Knowledge. It is used only to read data counters for the apps on this phone.")
        NeonButton("OPEN USAGE ACCESS SETTINGS", { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, accent = pal.amber)
      } else {
        ChipRow { Chip("Today", vm.days == 1) { vm.days = 1; vm.loadUsage() }; Chip("7 days", vm.days == 7) { vm.days = 7; vm.loadUsage() } }
        if (vm.loading) Body("Loading…")
        val tot = vm.usage.sumOf { it.total }
        Body("Total over Wi-Fi: ${Fmt.bytes(tot)}", pal.text)
        vm.usage.take(12).forEach { u -> KV(u.name, "↓${Fmt.bytes(u.rx)} ↑${Fmt.bytes(u.tx)}") }
        if (vm.usage.isEmpty() && !vm.loading) Body("No data returned by Android for this period.")
      }
    }
    GlassCard(accent = pal.amber) {
      H("What this does not show", pal.amber)
      Body("Only this phone's own traffic is visible. Wifi Knowledge cannot see how much other devices on your Wi-Fi download, which sites they visit or what they send. It never captures packets or browsing.")
    }
  }
}
