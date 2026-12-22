package com.wifiknowledge.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.domain.DeviceRecord
import com.wifiknowledge.app.domain.Trust

@Composable
fun DeviceRow(d: DeviceRecord, onClick: () -> Unit) {
  val p = pal
  GlassCard(accent = if (d.online) p.green else p.dim, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Dot(d.online)
      Column(Modifier.weight(1f)) {
        Text(d.displayName + if (d.isSelf) " (this phone)" else "", color = p.text, fontSize = 15.sp)
        Body("${d.ip} · ${d.type.label} (${d.confidence.label.lowercase()} confidence)", size = 12)
      }
      when (d.trust) { Trust.TRUSTED -> Pill("KNOWN", p.green); Trust.REVIEW -> Pill("REVIEW", p.amber); else -> {} }
    }
  }
}

@Composable
fun DevicesScreen(c: AppContainer, back: () -> Unit, go: (Route) -> Unit) {
  val vm = viewModel<DevicesVM>()
  val all by c.discovery.devices.collectAsStateWithLifecycle()
  val st by c.discovery.state.collectAsStateWithLifecycle()
  val list = vm.filtered(all)
  ScreenFrame("CONNECTED DEVICES", back) {
    GlassCard {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton(if (st.scanning) "SCANNING…" else "SCAN NETWORK", { vm.scan() }, Modifier.weight(1f), enabled = !st.scanning)
        NeonButton("REFRESH", { vm.scan() }, Modifier.weight(1f), enabled = !st.scanning, accent = pal.cyan)
      }
      if (st.scanning) LinearProgressIndicator(progress = { if (st.total == 0) 0f else st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth(), color = pal.green)
      st.message?.let { Body(it, pal.amber) }
      Body(if (st.lastScanAt > 0) "Last scan: ${Fmt.time(st.lastScanAt)}" else "No scan yet. Press SCAN NETWORK (takes about 10-20 seconds).")
      Body(if (c.settings.scanIntervalMin > 0) "Automatic scan: every ${c.settings.scanIntervalMin} min (Android decides the exact time to save battery)." else "Automatic scan is off (Settings).", size = 12)
    }
    WkField(vm.query, { vm.query = it }, "Search name, IP, type, vendor")
    ChipRow {
      for ((k, l) in listOf("all" to "All", "online" to "Online", "trusted" to "Known", "review" to "Needs review", "unreviewed" to "Not reviewed")) Chip(l, vm.filter == k) { vm.filter = k }
    }
    if (list.isEmpty()) Body(if (all.isEmpty()) "No devices yet." else "No device matches the filter.")
    list.forEach { d -> DeviceRow(d) { go(Route.DeviceDetail(d.key)) } }
    GlassCard(accent = pal.amber) {
      H("Why a device may be missing", pal.amber)
      Body("The list is an estimate. Devices can be hidden by router client isolation or guest-network rules, firewalls that ignore pings, phones sleeping their Wi-Fi, randomized (private) MAC addresses, and Android permission limits. A device that is not listed is not proof that it is absent, and a listed device is only known to have answered a check.")
      st.notes.forEach { Body("• $it", size = 12) }
    }
  }
}

@Composable
fun DeviceDetailScreen(c: AppContainer, key: String, back: () -> Unit, go: (Route) -> Unit) {
  val vm = viewModel<DevicesVM>()
  val all by c.discovery.devices.collectAsStateWithLifecycle()
  val d = all.firstOrNull { it.key == key }
  DisposableEffect(Unit) { onDispose { vm.stopMonitor() } }
  ScreenFrame("DEVICE", back) {
    if (d == null) { Body("This record no longer exists."); return@ScreenFrame }
    var name by remember(d.key) { mutableStateOf(d.customName ?: "") }
    var notes by remember(d.key) { mutableStateOf(d.notes) }
    var confirmRemove by remember { mutableStateOf(false) }
    GlassCard(accent = if (d.online) pal.green else pal.dim) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Dot(d.online); Text(d.displayName, color = pal.text, fontSize = 18.sp) }
      KV("Status", if (d.online) "Online (answered the last scan)" else "Not seen in the last scans")
      KV("IP address", d.ip); KV("MAC address", d.mac ?: "unavailable (Android blocks it / private address)")
      KV("Hostname", d.hostname); KV("Manufacturer (estimate)", d.vendor ?: "unknown")
      KV("Device type (estimate)", "${d.type.label} · ${d.confidence.label} confidence")
      KV("Discovery method", d.methods.joinToString().ifEmpty { null }); KV("Response time", d.responseMs?.let { "$it ms" })
      KV("First seen", Fmt.time(d.firstSeen)); KV("Last seen", Fmt.time(d.lastSeen))
      KV("Services", d.services.joinToString().ifEmpty { "none found on the ports checked" })
    }
    GlassCard {
      H("Inventory")
      WkField(name, { name = it }, "Custom name")
      WkField(notes, { notes = it }, "Notes", single = false)
      NeonButton("SAVE NAME / NOTES", { vm.update(d.key) { it.copy(customName = name.trim().ifEmpty { null }, notes = notes.trim()) } }, accent = pal.cyan)
      ChipRow {
        Chip("Known / trusted", d.trust == Trust.TRUSTED) { vm.update(d.key) { it.copy(trust = Trust.TRUSTED) } }
        Chip("Needs review", d.trust == Trust.REVIEW) { vm.update(d.key) { it.copy(trust = Trust.REVIEW) } }
        Chip("Not reviewed", d.trust == Trust.UNSET) { vm.update(d.key) { it.copy(trust = Trust.UNSET) } }
      }
      Body("An unknown device is not automatically a threat. Many phones use a private address.", size = 12)
    }
    GlassCard {
      H("Connectivity diagnostics")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton("PING", { vm.pingOnce(d.ip) }, Modifier.weight(1f), accent = pal.cyan)
        NeonButton(if (vm.monitoring) "STOP LIVE" else "LIVE MONITOR", { vm.toggleMonitor(d.ip) }, Modifier.weight(1f))
      }
      vm.lastPing?.let { Body(it, pal.text) }
      if (vm.monitoring || vm.liveMs.isNotEmpty()) {
        LineChart(listOf(vm.liveMs.toList()), listOf(pal.green), minY = 0f)
        Body("Round-trip time to this device in ms (0 = no answer). This is all the app can see: it cannot see what the device does online.", size = 12)
      }
      Body("Domain information unavailable on this network.", pal.amber)
    }
    GlassCard {
      H("Seen at (last ${d.history.size} scans)")
      Body(d.history.takeLast(8).reversed().joinToString("\n") { Fmt.time(it) })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      NeonButton("PAUSE INTERNET…", { go(Route.Access(d.key)) }, Modifier.weight(1f), accent = pal.amber, enabled = !d.isSelf)
      NeonButton("REMOVE RECORD", { confirmRemove = true }, Modifier.weight(1f), accent = pal.red)
    }
    if (confirmRemove) Confirm("Remove record?", "The inventory entry for ${d.displayName} will be deleted. It will reappear if the device is found again.", "Remove", { vm.remove(d.key); confirmRemove = false; back() }, { confirmRemove = false })
  }
}

@Composable
fun InventoryScreen(c: AppContainer, back: () -> Unit) {
  val all by c.discovery.devices.collectAsStateWithLifecycle()
  var days by remember { mutableIntStateOf(c.settings.retentionDays) }
  var confirm by remember { mutableStateOf(false) }
  val vm = viewModel<DevicesVM>()
  ScreenFrame("DEVICE INVENTORY", back) {
    GlassCard {
      Body("${all.size} records · ${all.count { it.trust == Trust.TRUSTED }} known · ${all.count { it.trust == Trust.REVIEW }} need review")
      Body("Records not seen for $days days (and not marked known) are removed:", size = 12)
      ChipRow { for (d in listOf(7, 30, 90)) Chip("$d days", days == d) { days = d } }
      NeonButton("REMOVE OLD RECORDS", { confirm = true }, accent = pal.red)
    }
    all.sortedByDescending { it.lastSeen }.forEach { d ->
      GlassCard(accent = if (d.trust == Trust.TRUSTED) pal.green else if (d.trust == Trust.REVIEW) pal.amber else pal.cyan) {
        Text(d.displayName, color = pal.text, fontSize = 15.sp)
        Body("${d.ip} · last seen ${Fmt.ago(d.lastSeen)} · ${d.trust.label}", size = 12)
        if (d.notes.isNotBlank()) Body("Note: ${d.notes}", size = 12)
        NeonButton("DELETE", { vm.remove(d.key) }, accent = pal.red)
      }
    }
    if (confirm) Confirm("Remove old records?", "Delete records older than $days days that are not marked known?", "Remove", { c.discovery.removeOlderThan(days); confirm = false }, { confirm = false })
  }
}
