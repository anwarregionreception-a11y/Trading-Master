package com.wifiknowledge.app

import android.content.Context
import com.wifiknowledge.app.data.DiagStore
import com.wifiknowledge.app.data.Settings
import com.wifiknowledge.app.device_control.*
import com.wifiknowledge.app.device_discovery.DiscoveryRepository
import com.wifiknowledge.app.device_discovery.ScanWorker
import com.wifiknowledge.app.diagnostics.Diagnostics
import com.wifiknowledge.app.domain.*
import com.wifiknowledge.app.mobile_protection.MobileProtectionContainer
import com.wifiknowledge.app.network.WifiRepository
import com.wifiknowledge.app.notifications.AlertRepository
import com.wifiknowledge.app.security.CredentialVault
import com.wifiknowledge.app.security.SecurityRepository
import com.wifiknowledge.app.signal_analyzer.SignalRepository
import com.wifiknowledge.app.traffic_monitor.TrafficRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Manual dependency injection: one place that builds and shares the repositories. */
class AppContainer(val app: Context) {
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  val settings = Settings(app)
  val wifi = WifiRepository(app)
  val signal = SignalRepository(app)
  val traffic = TrafficRepository(app)
  val alerts = AlertRepository(app, settings)
  val discovery = DiscoveryRepository(app, settings, wifi, alerts)
  val diagnostics = Diagnostics()
  val security = SecurityRepository(this)
  val mobileProtection = MobileProtectionContainer(app, alerts)
  val theme = MutableStateFlow(settings.theme)

  private val diagStore = DiagStore(app)
  private val _diag = MutableStateFlow(diagStore.load())
  val diagResults: StateFlow<List<DiagResult>> = _diag

  fun addDiag(r: DiagResult) { _diag.value = (_diag.value + r).takeLast(100); diagStore.save(_diag.value) }

  private val pauseStorage = JsonPauseStorage(app)
  val access: AccessController by lazy {
    AccessController({ router() }, pauseStorage, AndroidRestoreScheduler(app, scope) { access })
  }

  fun router(): RouterIntegration = when (settings.routerType) {
    "demo" -> DemoRouter()
    "mikrotik" -> if (settings.routerHost.isBlank()) NoRouterIntegration() else MikroTikRouter(
      settings.routerHost, CredentialVault.decrypt(settings.routerUserEnc), CredentialVault.decrypt(settings.routerPassEnc), settings.routerPin)
    else -> NoRouterIntegration()
  }

  private val weakAlerted = HashSet<String>()
  private var badCount = 0

  /** Compares the live network with what was seen before on the same Wi-Fi; raises alerts. */
  fun checkBaseline(s: NetworkSnapshot) {
    if (!s.connected) { badCount = 0; return }
    if (s.internetValidated) badCount = 0 else if (++badCount == 5) {
      alerts.add(AlertDraft(AlertType.CONNECTIVITY, "Unexpected connectivity failure", "Wi-Fi is connected but Android reports no working internet."))
    }
    val ssid = s.ssid ?: return
    BaselineCheck.compare(settings.lastSsid, settings.baseline(ssid), s).forEach { alerts.add(it) }
    BaselineCheck.baselineOf(s)?.takeIf { it.gateway != null }?.let { settings.saveBaseline(it) }
    settings.lastSsid = ssid
    val sec = s.security
    if (sec != null && sec.type in listOf(SecurityType.OPEN, SecurityType.WEP, SecurityType.WPA) && weakAlerted.add(ssid)) {
      alerts.add(AlertDraft(AlertType.WEAK_SECURITY, "Weak Wi-Fi security", "\"$ssid\" uses ${sec.type.label}. Consider WPA2 or WPA3."))
    }
  }

  val snapshots: StateFlow<NetworkSnapshot> = wifi.stream()
    .onEach { signal.record(it); checkBaseline(it) }
    .stateIn(scope, SharingStarted.WhileSubscribed(5000), NetworkSnapshot())

  val securityReport: StateFlow<SecurityReport?> = combine(
    snapshots.map { it.ssid to it.capabilities }.distinctUntilChanged(), discovery.devices, alerts.alerts, signal.lastAps,
  ) { _, _, _, _ -> security.evaluate() }.flowOn(Dispatchers.Default)
    .stateIn(scope, SharingStarted.WhileSubscribed(5000), null)

  fun prune() {
    val d = settings.retentionDays
    alerts.prune(d); signal.prune(d); discovery.removeOlderThan(d)
  }

  fun applyScanSchedule() = ScanWorker.apply(app, if (settings.consent) settings.scanIntervalMin else 0)

  fun reportData(): com.wifiknowledge.app.reports.ReportData = com.wifiknowledge.app.reports.ReportData(
    System.currentTimeMillis(), wifi.snapshot(), discovery.devices.value, signal.history.value, diagResults.value, security.evaluate(), signal.lastAps.value)

  /** Removes everything this app stored: devices, alerts, history, router credentials, settings. */
  fun deleteAllData() {
    discovery.clear(); alerts.clear(); signal.clear(); _diag.value = emptyList(); diagStore.delete()
    pauseStorage.delete(); CredentialVault.deleteKey(); settings.clearAll()
    ScanWorker.apply(app, 0); theme.value = settings.theme
  }
}
