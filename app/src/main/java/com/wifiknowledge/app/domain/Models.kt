package com.wifiknowledge.app.domain

enum class SecurityType(val label: String) {
  OPEN("Open (no encryption)"), WEP("WEP"), WPA("WPA (legacy)"), WPA2("WPA2"),
  WPA2_WPA3("WPA2/WPA3 transition"), WPA3("WPA3"), UNKNOWN("Unknown")
}

data class SecurityInfo(val type: SecurityType, val tkipOnly: Boolean, val wps: Boolean)

data class NetworkSnapshot(
  val connected: Boolean = false,
  val ssid: String? = null,
  val bssid: String? = null,
  val localIp: String? = null,
  val gatewayIp: String? = null,
  val prefixLength: Int? = null,
  val dns: List<String> = emptyList(),
  val frequencyMhz: Int? = null,
  val linkSpeedMbps: Int? = null,
  val rssiDbm: Int? = null,
  val capabilities: String? = null,
  val internetValidated: Boolean = false,
  val time: Long = 0L,
) {
  val channel: Int? get() = frequencyMhz?.let { SignalMath.channelOf(it) }
  val band: String? get() = frequencyMhz?.let { SignalMath.band(it) }
  val security: SecurityInfo? get() = capabilities?.let { SecurityEvaluator.parseCapabilities(it) }
  val subnetText: String?
    get() {
      val ip = localIp ?: return null
      val p = prefixLength ?: return null
      return "${Subnet.networkAddress(ip, p)}/$p (mask ${Subnet.mask(p)})"
    }
}

enum class DeviceType(val label: String) {
  ROUTER("Router / gateway"), COMPUTER("Computer"), PHONE("Phone / tablet"), MEDIA("TV / media"),
  PRINTER("Printer"), CAMERA("Camera"), IOT("Smart-home / IoT"), SERVER("Server / NAS"), UNKNOWN("Unknown")
}

enum class Confidence(val label: String) { HIGH("High"), MEDIUM("Medium"), LOW("Low") }
enum class Trust(val label: String) { UNSET("Not reviewed"), TRUSTED("Known / trusted"), REVIEW("Needs review") }

/** What one scan saw for one IP address. */
data class DiscoveredHost(
  val ip: String,
  val mac: String? = null,
  val hostname: String? = null,
  val openPorts: List<Int> = emptyList(),
  val mdnsServices: List<String> = emptyList(),
  val responseMs: Long? = null,
  val methods: Set<String> = emptySet(),
  val self: Boolean = false,
)

data class DeviceRecord(
  val key: String,
  val ip: String,
  val mac: String?,
  val hostname: String?,
  val vendor: String?,
  val type: DeviceType,
  val confidence: Confidence,
  val firstSeen: Long,
  val lastSeen: Long,
  val online: Boolean,
  val missed: Int,
  val services: List<String>,
  val openPorts: List<Int>,
  val methods: List<String>,
  val responseMs: Long?,
  val customName: String?,
  val notes: String,
  val trust: Trust,
  val isGateway: Boolean,
  val isSelf: Boolean,
  val history: List<Long>,
) {
  val displayName: String get() = customName?.takeIf { it.isNotBlank() } ?: hostname ?: vendor?.let { "$it device" } ?: ip
}

enum class AlertType(val label: String) {
  NEW_DEVICE("New device"), DEVICE_GONE("Device no longer visible"), WIFI_CHANGED("Wi-Fi network changed"),
  GATEWAY_CHANGED("Gateway changed"), DNS_CHANGED("DNS changed"), WEAK_SECURITY("Weak security"),
  CONNECTIVITY("Connectivity failure"), ACCESS("Access control")
}

data class AlertDraft(val type: AlertType, val title: String, val message: String)
data class AlertItem(val id: String, val type: AlertType, val title: String, val message: String, val time: Long, val read: Boolean)

enum class Severity(val label: String) { INFO("Info"), LOW("Low"), MEDIUM("Medium"), HIGH("High") }

data class Finding(val severity: Severity, val title: String, val detail: String, val recommendation: String, val deduction: Int = 0)
data class SecurityReport(val score: Int, val grade: String, val findings: List<Finding>, val explanation: String)

data class AccessPoint(val ssid: String, val bssid: String, val frequencyMhz: Int, val rssiDbm: Int, val capabilities: String) {
  val channel: Int? get() = SignalMath.channelOf(frequencyMhz)
}

data class SignalSample(val time: Long, val rssiDbm: Int, val frequencyMhz: Int?)
data class TrafficSample(val time: Long, val rxBps: Long, val txBps: Long)
data class DiagResult(val time: Long, val name: String, val ok: Boolean, val summary: String)
