package com.wifiknowledge.app.domain

data class Baseline(val ssid: String, val gateway: String?, val dns: List<String>)

object BaselineCheck {
  /** [lastSsid] is the network we were on at the previous check; [known] is the stored baseline of the current network. */
  fun compare(lastSsid: String?, known: Baseline?, cur: NetworkSnapshot): List<AlertDraft> {
    if (!cur.connected) return emptyList()
    val out = mutableListOf<AlertDraft>()
    val ssid = cur.ssid
    if (lastSsid != null && ssid != null && lastSsid != ssid) {
      out += AlertDraft(AlertType.WIFI_CHANGED, "Wi-Fi network changed", "Connected network changed from \"$lastSsid\" to \"$ssid\".")
    }
    if (known != null) {
      val gw = cur.gatewayIp
      if (gw != null && known.gateway != null && gw != known.gateway) {
        out += AlertDraft(AlertType.GATEWAY_CHANGED, "Gateway changed", "On \"${known.ssid}\" the gateway was ${known.gateway} and is now $gw.")
      }
      if (cur.dns.isNotEmpty() && known.dns.isNotEmpty() && cur.dns.toSet() != known.dns.toSet()) {
        out += AlertDraft(AlertType.DNS_CHANGED, "DNS servers changed", "On \"${known.ssid}\" DNS was ${known.dns.joinToString()} and is now ${cur.dns.joinToString()}.")
      }
    }
    return out
  }

  fun baselineOf(cur: NetworkSnapshot): Baseline? = cur.ssid?.let { Baseline(it, cur.gatewayIp, cur.dns) }
}
