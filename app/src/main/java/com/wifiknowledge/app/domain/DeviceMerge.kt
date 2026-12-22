package com.wifiknowledge.app.domain

data class MergeResult(val records: List<DeviceRecord>, val newDevices: List<DeviceRecord>, val gone: List<DeviceRecord>)

object DeviceMerge {
  /** A device is only called "no longer visible" after it was missed by this many scans in a row. */
  const val MISSES_BEFORE_GONE = 2
  const val MAX_HISTORY = 40

  fun keyFor(mac: String?, ip: String): String = if (mac != null) "mac:$mac" else "ip:$ip"

  fun merge(existing: List<DeviceRecord>, hosts: List<DiscoveredHost>, gatewayIp: String?, now: Long): MergeResult {
    val byKey = existing.associateBy { it.key }.toMutableMap()
    val seen = HashSet<String>()
    val fresh = mutableListOf<DeviceRecord>()

    for (h in hosts) {
      val mac = Mac.normalize(h.mac)
      var key = keyFor(mac, h.ip)
      // A device first stored by IP now shows a MAC: move its record to the MAC key.
      if (mac != null && key !in byKey) {
        val ipKey = "ip:${h.ip}"
        val old = byKey[ipKey]
        if (old != null) { byKey.remove(ipKey); byKey[key] = old.copy(key = key) }
      }
      // A device stored by MAC but this scan could not read the MAC: keep matching it by its last IP.
      if (mac == null) {
        val m = byKey.values.firstOrNull { it.mac != null && it.ip == h.ip && it.key !in seen }
        if (m != null) key = m.key
      }
      val isGateway = h.ip == gatewayIp
      val vendor = Mac.vendor(mac ?: byKey[key]?.mac)
      val (type, conf) = ServiceGuess.estimateType(isGateway, h.openPorts, h.mdnsServices, h.hostname, vendor)
      val services = ServiceGuess.serviceList(h.openPorts, h.mdnsServices)
      val old = byKey[key]
      val rec = if (old == null) {
        DeviceRecord(key, h.ip, mac, h.hostname, vendor, type, conf, now, now, true, 0, services, h.openPorts,
          h.methods.sorted(), h.responseMs, null, "", if (h.self) Trust.TRUSTED else Trust.UNSET, isGateway, h.self, listOf(now))
          .also { fresh += it }
      } else old.copy(
        ip = h.ip, mac = mac ?: old.mac, hostname = h.hostname ?: old.hostname, vendor = vendor ?: old.vendor,
        type = type, confidence = conf, lastSeen = now, online = true, missed = 0,
        services = services, openPorts = h.openPorts, methods = h.methods.sorted(), responseMs = h.responseMs ?: old.responseMs,
        isGateway = isGateway, isSelf = h.self || old.isSelf, history = (old.history + now).takeLast(MAX_HISTORY),
      )
      byKey[key] = rec
      seen += key
    }

    val gone = mutableListOf<DeviceRecord>()
    val out = byKey.values.map { r ->
      if (r.key in seen) r else {
        val missed = r.missed + 1
        val nowOffline = r.online && missed >= MISSES_BEFORE_GONE
        val u = r.copy(missed = missed, online = if (missed >= MISSES_BEFORE_GONE) false else r.online)
        if (nowOffline) gone += u
        u
      }
    }.sortedWith(compareByDescending<DeviceRecord> { it.online }.thenBy { Subnet.toInt(it.ip) ?: 0 })
    return MergeResult(out, fresh, gone)
  }
}
