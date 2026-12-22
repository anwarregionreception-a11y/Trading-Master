package com.wifiknowledge.app.device_discovery

import android.content.Context
import com.wifiknowledge.app.data.DeviceStore
import com.wifiknowledge.app.data.Settings
import com.wifiknowledge.app.domain.*
import com.wifiknowledge.app.network.WifiRepository
import com.wifiknowledge.app.notifications.AlertRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

data class ScanState(
  val scanning: Boolean = false, val done: Int = 0, val total: Int = 0,
  val lastScanAt: Long = 0, val notes: List<String> = emptyList(), val message: String? = null,
)

class DiscoveryRepository(
  context: Context, private val settings: Settings, private val wifi: WifiRepository, private val alerts: AlertRepository,
) {
  private val scanner = LanScanner(context)
  private val store = DeviceStore(context)
  private val mutex = Mutex()

  private val _devices = MutableStateFlow(store.load())
  val devices: StateFlow<List<DeviceRecord>> = _devices
  private val _state = MutableStateFlow(ScanState(lastScanAt = _devices.value.maxOfOrNull { it.lastSeen } ?: 0))
  val state: StateFlow<ScanState> = _state

  /** Returns false if scanning was refused (no consent, already running, no Wi-Fi). */
  suspend fun scan(): Boolean {
    if (!settings.consent) { _state.update { it.copy(message = "Scanning is disabled until you confirm consent.") }; return false }
    if (!mutex.tryLock()) return false
    try {
      val snap = wifi.snapshot()
      if (!snap.connected || snap.localIp == null) { _state.update { it.copy(message = "Connect to a Wi-Fi network first.") }; return false }
      _state.update { it.copy(scanning = true, done = 0, total = 0, message = null) }
      val r = scanner.scan(snap) { d, t -> _state.update { s -> s.copy(done = d, total = t) } }
      val now = System.currentTimeMillis()
      val first = _devices.value.isEmpty()
      val m = DeviceMerge.merge(_devices.value, r.hosts, snap.gatewayIp, now)
      _devices.value = m.records
      store.save(m.records)
      // First ever scan: everything is "new", so summarise instead of one alert per device.
      if (first && m.newDevices.size > 1) {
        alerts.add(AlertDraft(AlertType.NEW_DEVICE, "Initial device scan", "${m.newDevices.size} devices were seen on \"${snap.ssid ?: "this network"}\". Review them in Devices."))
      } else m.newDevices.filter { !it.isSelf }.forEach {
        alerts.add(AlertDraft(AlertType.NEW_DEVICE, "New device discovered", "${it.displayName} (${it.ip}) appeared on the network. Type guess: ${it.type.label}."))
      }
      m.gone.filter { it.trust == Trust.TRUSTED && !it.isSelf }.forEach {
        alerts.add(AlertDraft(AlertType.DEVICE_GONE, "Device no longer visible", "${it.displayName} (${it.ip}) was missed by ${DeviceMerge.MISSES_BEFORE_GONE} scans. It may be asleep or have left."))
      }
      _state.value = ScanState(false, 0, 0, now, r.notes, null)
      return true
    } finally { mutex.unlock(); _state.update { it.copy(scanning = false) } }
  }

  fun update(key: String, f: (DeviceRecord) -> DeviceRecord) {
    _devices.value = _devices.value.map { if (it.key == key) f(it) else it }
    store.save(_devices.value)
  }

  fun remove(key: String) { _devices.value = _devices.value.filter { it.key != key }; store.save(_devices.value) }

  fun removeOlderThan(days: Int, now: Long = System.currentTimeMillis()) {
    val cut = now - days * 86_400_000L
    val kept = _devices.value.filter { it.lastSeen >= cut || it.trust == Trust.TRUSTED }
    if (kept.size != _devices.value.size) { _devices.value = kept; store.save(kept) }
  }

  fun clear() { _devices.value = emptyList(); store.delete(); _state.value = ScanState() }
}
