package com.wifiknowledge.app.security

import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.domain.*

class SecurityRepository(private val c: AppContainer) {
  fun evaluate(): SecurityReport {
    val snap = c.wifi.snapshot()
    val aps = c.signal.lastAps.value
    val dupes = aps.filter { it.ssid.isNotBlank() && (snap.ssid == null || it.ssid == snap.ssid) }
      .groupBy { it.ssid }.filter { e -> e.value.map { it.bssid }.distinct().size > 1 }.keys.toList()
    val online = c.discovery.devices.value.filter { it.online }
    val unreviewed = online.count { it.trust == Trust.UNSET && !it.isSelf && !it.isGateway }
    val risky = online.flatMap { SecurityEvaluator.assessPorts(it.ip, it.displayName, it.openPorts, it.isGateway) }
    val day = 24 * 3600_000L
    return SecurityEvaluator.evaluate(SecurityInput(
      security = snap.security, duplicateSsids = dupes, unreviewedDevices = unreviewed, risky = risky,
      gatewayChanged = c.alerts.hasRecent(AlertType.GATEWAY_CHANGED, day), dnsChanged = c.alerts.hasRecent(AlertType.DNS_CHANGED, day),
      scannedDevices = c.discovery.state.value.lastScanAt > 0,
    ))
  }
}
