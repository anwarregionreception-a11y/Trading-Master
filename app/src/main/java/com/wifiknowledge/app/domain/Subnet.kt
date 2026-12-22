package com.wifiknowledge.app.domain

object Subnet {
  fun toInt(ip: String): Int? {
    val p = ip.split(".")
    if (p.size != 4) return null
    var r = 0
    for (s in p) {
      val n = s.toIntOrNull() ?: return null
      if (n !in 0..255) return null
      r = (r shl 8) or n
    }
    return r
  }

  fun fromInt(i: Int): String = "${(i ushr 24) and 255}.${(i ushr 16) and 255}.${(i ushr 8) and 255}.${i and 255}"

  private fun maskInt(prefix: Int): Int = if (prefix <= 0) 0 else if (prefix >= 32) -1 else (-1 shl (32 - prefix))

  fun mask(prefix: Int): String = fromInt(maskInt(prefix))

  fun networkAddress(ip: String, prefix: Int): String = fromInt((toInt(ip) ?: 0) and maskInt(prefix))

  /** Networks larger than a /24 are not swept completely: only the /24 around this phone is scanned. */
  fun effectivePrefix(prefix: Int): Int = maxOf(prefix, 24)

  fun isTruncated(prefix: Int): Boolean = prefix < 24

  /** Host addresses to probe (excludes network, broadcast and the phone itself). */
  fun hosts(ip: String, prefix: Int): List<String> {
    val me = toInt(ip) ?: return emptyList()
    val eff = effectivePrefix(prefix)
    if (eff >= 31) return emptyList()
    val base = me and maskInt(eff)
    val size = 1 shl (32 - eff)
    val out = ArrayList<String>(size)
    for (i in 1 until size - 1) {
      val a = base + i
      if (a != me) out.add(fromInt(a))
    }
    return out
  }

  fun isPrivate(ip: String): Boolean {
    val v = toInt(ip) ?: return false
    val a = (v ushr 24) and 255
    val b = (v ushr 16) and 255
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
  }
}
