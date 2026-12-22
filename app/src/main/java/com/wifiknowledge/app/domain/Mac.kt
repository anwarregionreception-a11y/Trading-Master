package com.wifiknowledge.app.domain

object Mac {
  private val re = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")

  fun normalize(mac: String?): String? {
    val m = mac?.trim() ?: return null
    if (!re.matches(m)) return null
    val n = m.replace('-', ':').uppercase()
    return if (n == "00:00:00:00:00:00" || n == "02:00:00:00:00:00") null else n
  }

  /** Locally-administered bit set: the address is private/randomized and says nothing about the maker. */
  fun isRandomized(mac: String): Boolean = (mac.substring(0, 2).toInt(16) and 0x02) != 0

  // Deliberately small: only prefixes that are certain. "Unknown vendor" never means "unsafe".
  private val oui = mapOf(
    "B8:27:EB" to "Raspberry Pi", "DC:A6:32" to "Raspberry Pi", "E4:5F:01" to "Raspberry Pi",
    "00:50:56" to "VMware", "08:00:27" to "VirtualBox",
    "00:17:88" to "Philips Hue", "18:B4:30" to "Google Nest", "00:1A:11" to "Google",
    "24:0A:C4" to "Espressif", "30:AE:A4" to "Espressif",
    "3C:22:FB" to "Apple", "F0:18:98" to "Apple",
  )

  fun vendor(mac: String?): String? {
    val m = normalize(mac) ?: return null
    if (isRandomized(m)) return null
    return oui[m.substring(0, 8)]
  }
}
