package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.device_control.*
import kotlinx.coroutines.delay

@Composable
fun AccessScreen(c: AppContainer, preselect: String?, back: () -> Unit, go: (Route) -> Unit) {
  val vm = viewModel<AccessVM>()
  LaunchedEffect(preselect) { if (preselect != null) vm.selected = preselect }
  val devices by c.discovery.devices.collectAsStateWithLifecycle()
  val records by vm.records.collectAsStateWithLifecycle()
  val router = remember { c.router() }
  val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
  val sel = devices.firstOrNull { it.key == vm.selected }
  val active = records.filter { it.status == PauseStatus.ACTIVE }
  var confirmPause by remember { mutableStateOf(false) }
  var confirmResume by remember { mutableStateOf<PauseRecord?>(null) }
  val p = pal

  ScreenFrame("DEVICE ACCESS CONTROL", back) {
    GlassCard(accent = when (router.kind) { IntegrationKind.NONE -> p.red; IntegrationKind.SIMULATED -> p.amber; else -> p.green }) {
      H("Router integration")
      KV("Integration", router.displayName)
      when (router.kind) {
        IntegrationKind.NONE -> { Body(UNSUPPORTED_MESSAGE, p.red); Body("Android cannot block another device by itself. Pausing works only through your router's official API. Set one up in Settings > Router.", size = 12) }
        IntegrationKind.SIMULATED -> Pill("SIMULATED · NO REAL DEVICE IS BLOCKED", p.amber)
        IntegrationKind.DOCUMENTED_API -> Body("Uses the router's documented API. Implemented from the documentation and not yet verified on real hardware.", p.amber, 12)
      }
      NeonButton("ROUTER SETTINGS", { go(Route.Settings) }, accent = p.cyan)
    }

    GlassCard {
      H("1 · Select device")
      val choices = devices.filter { !it.isSelf && !it.isGateway }
      if (choices.isEmpty()) Body("No devices yet. Run a scan in Devices first.")
      choices.forEach { d ->
        Row(Modifier.fillMaxWidth()) {
          Chip("${d.displayName} · ${d.ip}", vm.selected == d.key) { vm.selected = d.key }
        }
      }
      Body("The router rule is applied to the device's current IP address. If your router gives the device a new IP later, reserve its address in the router first.", size = 12)
    }

    GlassCard {
      H("2 · Duration")
      ChipRow {
        for ((m, l) in listOf(1 to "1 min", 5 to "5 min", 10 to "10 min", 30 to "30 min", 60 to "1 hour")) Chip(l, vm.minutes == m && vm.customText.isEmpty()) { vm.minutes = m; vm.customText = "" }
      }
      WkField(vm.customText, { vm.customText = it.filter(Char::isDigit).take(4) }, "Custom minutes (1-1440)", number = true)
      val can = sel != null && router.kind != IntegrationKind.NONE && vm.selected?.let { k -> active.none { it.deviceKey == k } } == true && !vm.busy
      NeonButton("PAUSE INTERNET", { confirmPause = true }, Modifier.fillMaxWidth(), enabled = can, accent = p.red)
      vm.message?.let { Body(it, p.text) }
    }

    GlassCard(accent = p.amber) {
      H("Active pauses", p.amber)
      if (active.isEmpty()) Body("None.")
      active.forEach { r ->
        Text(r.deviceName + " · " + r.ip, color = p.text, fontSize = 15.sp)
        KV("Time left", Fmt.countdown(r.restoreAt - now), p.amber)
        KV("Restoration", if (r.restoreAt <= now) "overdue - retrying" else "scheduled for ${Fmt.clock(r.restoreAt)}")
        if (r.lastError.isNotEmpty()) Body("Last error: ${r.lastError}", p.red, 12)
        NeonButton("RESUME INTERNET", { confirmResume = r }, enabled = !vm.busy)
      }
      Body("Restoration runs from a timer inside the app and from Android background work. If the phone is off, offline or the router cannot be reached, restoration is retried when possible and, if it fails, you are alerted. Remove the rule on the router in that case.", size = 12)
    }

    GlassCard {
      H("History")
      val hist = records.sortedByDescending { it.startedAt }.take(25)
      if (hist.isEmpty()) Body("No pauses yet.")
      hist.forEach { r ->
        Body("${Fmt.time(r.startedAt)} · paused ${r.deviceName} for ${r.durationMs / 60000} min", pal.text, 12)
        Body(if (r.status == PauseStatus.RESTORED) "   resumed ${Fmt.time(r.restoredAt)} (${r.restoredBy})" else "   still paused", size = 12)
      }
      if (hist.isNotEmpty()) NeonButton("CLEAR FINISHED HISTORY", { c.access.clearHistory() }, accent = p.cyan)
    }

    if (confirmPause && sel != null) {
      val m = vm.customText.toIntOrNull()?.takeIf { it in 1..1440 } ?: vm.minutes
      Confirm("Pause internet?", "Ask the router (${router.displayName}) to block ${sel.displayName} (${sel.ip}) for $m minute(s)? Only do this on a network you own. Access is restored automatically afterwards.", "Pause",
        { vm.pause(sel); confirmPause = false }, { confirmPause = false })
    }
    confirmResume?.let { r -> Confirm("Resume internet?", "Remove the block for ${r.deviceName} now?", "Resume", { vm.resume(r.id); confirmResume = null }, { confirmResume = null }) }
  }
}
