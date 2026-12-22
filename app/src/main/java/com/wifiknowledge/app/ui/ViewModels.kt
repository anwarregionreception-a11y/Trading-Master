package com.wifiknowledge.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.WkApp
import com.wifiknowledge.app.device_control.*
import com.wifiknowledge.app.diagnostics.Hop
import com.wifiknowledge.app.domain.*
import com.wifiknowledge.app.signal_analyzer.ScanOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

abstract class BaseVM(app: Application) : AndroidViewModel(app) {
  val c: AppContainer get() = (getApplication<Application>() as WkApp).container
}

class DevicesVM(app: Application) : BaseVM(app) {
  var query by mutableStateOf("")
  var filter by mutableStateOf("all")
  val liveMs = mutableStateListOf<Float>()
  var monitoring by mutableStateOf(false)
  var lastPing by mutableStateOf<String?>(null)
  private var job: Job? = null

  fun scan() { viewModelScope.launch { c.discovery.scan() } }
  fun update(key: String, f: (DeviceRecord) -> DeviceRecord) = c.discovery.update(key, f)
  fun remove(key: String) = c.discovery.remove(key)

  fun filtered(all: List<DeviceRecord>): List<DeviceRecord> = all.filter {
    val q = query.trim().lowercase()
    (q.isEmpty() || listOf(it.displayName, it.ip, it.mac, it.vendor, it.type.label, it.hostname).any { s -> s?.lowercase()?.contains(q) == true }) &&
      when (filter) {
        "online" -> it.online; "trusted" -> it.trust == Trust.TRUSTED; "review" -> it.trust == Trust.REVIEW
        "unreviewed" -> it.trust == Trust.UNSET && !it.isSelf; else -> true
      }
  }

  fun pingOnce(ip: String) {
    lastPing = "Pinging…"
    viewModelScope.launch { lastPing = c.diagnostics.ping(ip, 4).let { (if (it.ok) "OK: " else "No reply: ") + it.summary } }
  }

  /** Round-trip time to this device only. Nothing about its traffic is visible. */
  fun toggleMonitor(ip: String) {
    if (monitoring) { stopMonitor(); return }
    monitoring = true; liveMs.clear()
    job = viewModelScope.launch {
      while (true) {
        val ms = c.diagnostics.pingMs(ip)
        liveMs.add(ms?.toFloat() ?: 0f); if (liveMs.size > 40) liveMs.removeAt(0)
        delay(1500)
      }
    }
  }

  fun stopMonitor() { job?.cancel(); monitoring = false }
  override fun onCleared() { job?.cancel() }
}

class AccessVM(app: Application) : BaseVM(app) {
  var selected by mutableStateOf<String?>(null)
  var minutes by mutableStateOf(5)
  var customText by mutableStateOf("")
  var message by mutableStateOf<String?>(null)
  var busy by mutableStateOf(false)

  val records = c.access.records

  fun pause(d: DeviceRecord) {
    val m = customText.toIntOrNull()?.takeIf { it in 1..1440 } ?: minutes
    busy = true; message = null
    viewModelScope.launch {
      val r = c.access.pause(d.key, d.displayName, d.ip, d.mac, m * 60_000L)
      message = r.fold({ "Paused ${d.displayName} for $m min. It will be restored automatically." }, { it.message ?: "Failed" })
      if (r.isSuccess) c.alerts.add(AlertDraft(AlertType.ACCESS, "Internet paused", "${d.displayName} (${d.ip}) paused for $m min."))
      busy = false
    }
  }

  fun resume(id: String) {
    busy = true; message = null
    viewModelScope.launch {
      val r = c.access.resume(id, "manual")
      message = r.fold({ "Access restored." }, { "Could not restore: ${it.message}. Remove the rule on the router if it stays blocked." })
      busy = false
    }
  }
}

class TrafficVM(app: Application) : BaseVM(app) {
  val samples: StateFlow<List<TrafficSample>> = c.traffic.stream().runningFold(emptyList<TrafficSample>()) { acc, s -> (acc + s).takeLast(120) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), emptyList())
  var usage by mutableStateOf<List<com.wifiknowledge.app.traffic_monitor.AppUsage>>(emptyList())
  var days by mutableStateOf(1)
  var loading by mutableStateOf(false)

  fun loadUsage() {
    loading = true
    viewModelScope.launch {
      val since = System.currentTimeMillis() - days * 86_400_000L
      usage = c.traffic.wifiUsage(since); loading = false
    }
  }
}

class SignalVM(app: Application) : BaseVM(app) {
  var outcome by mutableStateOf<ScanOutcome?>(null)
  var scanning by mutableStateOf(false)
  fun scan() { scanning = true; viewModelScope.launch { outcome = c.signal.scanNearby(); scanning = false } }
}

class DiagVM(app: Application) : BaseVM(app) {
  var host by mutableStateOf("1.1.1.1")
  var running by mutableStateOf<String?>(null)
  val hops = mutableStateListOf<Hop>()

  private fun run(label: String, f: suspend () -> DiagResult) {
    if (running != null) return
    running = label
    viewModelScope.launch { c.addDiag(f()); running = null }
  }

  fun ping() = run("Ping…") { c.diagnostics.ping(host) }
  fun dns() = run("DNS…") { c.diagnostics.dnsLookup(host) }
  fun gateway() = run("Gateway…") { c.diagnostics.gateway(c.wifi.snapshot().gatewayIp) }
  fun internet() = run("Internet…") { c.diagnostics.internet() }
  fun latency() = run("Measuring latency (10 pings)…") { c.diagnostics.latency(host) }
  fun stability() = run("Stability 30 s…") { c.diagnostics.stability(host, 30) { running = "Stability test ${it}/30 s" } }
  fun trace() { hops.clear(); run("Traceroute…") { c.diagnostics.traceroute(host) { h -> hops.add(h) } } }

  fun exportText(): String {
    val s = c.wifi.snapshot()
    return buildString {
      appendLine("Wifi Knowledge - network information")
      appendLine("SSID: ${s.ssid ?: "unavailable"}"); appendLine("BSSID: ${s.bssid ?: "unavailable"}")
      appendLine("Local IP: ${s.localIp}"); appendLine("Gateway: ${s.gatewayIp}"); appendLine("Subnet: ${s.subnetText}")
      appendLine("DNS: ${s.dns.joinToString()}"); appendLine("Frequency: ${s.frequencyMhz} MHz, channel ${s.channel}")
      appendLine("Link speed: ${s.linkSpeedMbps} Mbps"); appendLine("Signal: ${s.rssiDbm} dBm")
      appendLine("Security: ${s.security?.type?.label ?: "unavailable"}")
    }
  }
}

class SettingsVM(app: Application) : BaseVM(app) {
  var routerType by mutableStateOf(c.settings.routerType)
  var host by mutableStateOf(c.settings.routerHost)
  var user by mutableStateOf(com.wifiknowledge.app.security.CredentialVault.decrypt(c.settings.routerUserEnc))
  var pass by mutableStateOf("")
  var pin by mutableStateOf(c.settings.routerPin)
  var fetched by mutableStateOf<String?>(null)
  var routerMsg by mutableStateOf<String?>(null)

  fun saveRouter() {
    val v = com.wifiknowledge.app.security.CredentialVault
    c.settings.routerType = routerType; c.settings.routerHost = host.trim()
    c.settings.routerUserEnc = v.encrypt(user)
    if (pass.isNotEmpty()) c.settings.routerPassEnc = v.encrypt(pass)
    c.settings.routerPin = pin
    pass = ""; routerMsg = "Saved. Password is stored encrypted with a key in the Android Keystore."
  }

  fun fetchPin() {
    routerMsg = "Contacting router…"
    viewModelScope.launch {
      MikroTikRouter.fetchFingerprint(host.trim()).fold({ fetched = it; routerMsg = "Compare this fingerprint with the one on your router, then trust it." }, { routerMsg = "Could not read certificate: ${it.message}" })
    }
  }

  fun trustFetched() { pin = fetched ?: return; fetched = null; routerMsg = "Fingerprint trusted. Press Save." }

  fun test() {
    saveRouter()
    routerMsg = "Testing…"
    viewModelScope.launch {
      val r = c.router()
      routerMsg = if (r is MikroTikRouter) r.test().fold({ "Connected to router \"$it\"." }, { "Test failed: ${it.message}" }) else "Nothing to test for this option."
    }
  }
}
