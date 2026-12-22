package com.wifiknowledge.app.domain

object ServiceGuess {
  /** Ports checked with a plain TCP connect (no payload is sent). */
  val scanPorts = listOf(21, 22, 23, 53, 80, 139, 443, 445, 554, 3389, 8080, 9100)
  val quickPorts = listOf(443, 80, 445)

  private val names = mapOf(
    21 to "FTP", 22 to "SSH", 23 to "Telnet", 53 to "DNS", 80 to "HTTP", 139 to "NetBIOS", 443 to "HTTPS",
    445 to "SMB file sharing", 554 to "RTSP video", 3389 to "Remote Desktop", 8080 to "HTTP (alt)", 9100 to "Printer (RAW)",
  )

  fun portName(port: Int): String = names[port] ?: "TCP $port"

  val mdnsTypes = listOf(
    "_http._tcp", "_ipp._tcp", "_printer._tcp", "_airplay._tcp", "_googlecast._tcp", "_hap._tcp",
    "_smb._tcp", "_ssh._tcp", "_spotify-connect._tcp", "_workstation._tcp",
  )

  fun mdnsName(type: String): String = when (type.trim('.').substringBefore("._tcp")) {
    "_http" -> "Web (mDNS)"; "_ipp" -> "IPP printing"; "_printer" -> "Printer"; "_airplay" -> "AirPlay"
    "_googlecast" -> "Google Cast"; "_hap" -> "HomeKit"; "_smb" -> "SMB (mDNS)"; "_ssh" -> "SSH (mDNS)"
    "_spotify-connect" -> "Spotify Connect"; "_workstation" -> "Workstation"; else -> type.trim('.')
  }

  /** Best-effort guess. It is always an estimate and the confidence says how much evidence there was. */
  fun estimateType(
    isGateway: Boolean, ports: List<Int>, mdns: List<String>, hostname: String?, vendor: String?,
  ): Pair<DeviceType, Confidence> {
    val h = hostname?.lowercase().orEmpty()
    val m = mdns.joinToString(" ").lowercase()
    return when {
      isGateway -> DeviceType.ROUTER to Confidence.HIGH
      "ipp" in m || "printer" in m || 9100 in ports -> DeviceType.PRINTER to Confidence.HIGH
      "cast" in m || "airplay" in m || "spotify" in m || "tv" in h -> DeviceType.MEDIA to Confidence.MEDIUM
      "homekit" in m || vendor in listOf("Philips Hue", "Google Nest", "Espressif") -> DeviceType.IOT to Confidence.MEDIUM
      listOf("iphone", "ipad", "android", "galaxy", "pixel", "redmi", "oppo", "vivo").any { it in h } -> DeviceType.PHONE to Confidence.MEDIUM
      554 in ports -> DeviceType.CAMERA to Confidence.LOW
      3389 in ports || vendor == "VMware" || vendor == "VirtualBox" -> DeviceType.COMPUTER to Confidence.MEDIUM
      vendor == "Raspberry Pi" -> DeviceType.COMPUTER to Confidence.MEDIUM
      445 in ports || 139 in ports -> DeviceType.SERVER to Confidence.LOW
      22 in ports -> DeviceType.SERVER to Confidence.LOW
      vendor == "Apple" -> DeviceType.PHONE to Confidence.LOW
      else -> DeviceType.UNKNOWN to Confidence.LOW
    }
  }

  fun serviceList(ports: List<Int>, mdns: List<String>): List<String> =
    (ports.sorted().map { portName(it) } + mdns.map { mdnsName(it) }).distinct()
}
