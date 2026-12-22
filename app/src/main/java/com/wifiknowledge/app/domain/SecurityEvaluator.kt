package com.wifiknowledge.app.domain

data class RiskyService(val ip: String, val deviceName: String, val port: Int, val severity: Severity, val title: String, val advice: String)

data class SecurityInput(
  val security: SecurityInfo?,
  val duplicateSsids: List<String>,
  val unreviewedDevices: Int,
  val risky: List<RiskyService>,
  val gatewayChanged: Boolean,
  val dnsChanged: Boolean,
  val scannedDevices: Boolean,
)

object SecurityEvaluator {
  fun parseCapabilities(caps: String): SecurityInfo {
    val c = caps.uppercase()
    val sae = "SAE" in c
    val psk = "PSK" in c
    val type = when {
      "WEP" in c -> SecurityType.WEP
      sae && psk -> SecurityType.WPA2_WPA3
      sae -> SecurityType.WPA3
      "WPA2" in c || "RSN" in c -> SecurityType.WPA2
      "WPA-" in c || "[WPA]" in c -> SecurityType.WPA
      "EAP" in c -> SecurityType.WPA2
      "ESS" in c -> SecurityType.OPEN
      else -> SecurityType.UNKNOWN
    }
    return SecurityInfo(type, tkipOnly = "TKIP" in c && "CCMP" !in c, wps = "WPS" in c)
  }

  fun assessPorts(ip: String, name: String, ports: List<Int>, isGateway: Boolean): List<RiskyService> {
    val out = mutableListOf<RiskyService>()
    for (p in ports) when (p) {
      23 -> out += RiskyService(ip, name, p, Severity.HIGH, "Telnet open", "Telnet sends passwords in clear text. Disable it and use SSH if remote access is needed.")
      21 -> out += RiskyService(ip, name, p, Severity.MEDIUM, "FTP open", "FTP is unencrypted. Prefer SFTP/FTPS or turn the service off.")
      3389 -> out += RiskyService(ip, name, p, Severity.MEDIUM, "Remote Desktop open", "Make sure it needs a strong password and is not exposed to the internet.")
      445, 139 -> out += RiskyService(ip, name, p, Severity.LOW, "File sharing (SMB) open", "Normal on a PC or NAS. Check that shares need a password.")
      80 -> if (isGateway) out += RiskyService(ip, name, p, Severity.LOW, "Router admin page over HTTP", "Use HTTPS for the router admin page if it offers it, and set a strong admin password.")
    }
    return out
  }

  fun evaluate(i: SecurityInput): SecurityReport {
    val f = mutableListOf<Finding>()
    val s = i.security
    when {
      s == null -> f += Finding(Severity.INFO, "Wi-Fi security type unavailable",
        "Android only reveals it when location permission is granted and Location is on.", "Grant the permission from the Dashboard to include it in the score.")
      s.type == SecurityType.OPEN -> f += Finding(Severity.HIGH, "Open network", "Traffic on this Wi-Fi is not encrypted.",
        "Switch the router to WPA2 or WPA3, or use a VPN on this network.", 40)
      s.type == SecurityType.WEP -> f += Finding(Severity.HIGH, "WEP encryption", "WEP can be broken in minutes.", "Change the router to WPA2 or WPA3.", 40)
      s.type == SecurityType.WPA -> f += Finding(Severity.HIGH, "Outdated WPA", "Original WPA is deprecated.", "Change the router to WPA2 or WPA3.", 25)
      s.type == SecurityType.WPA2 && s.tkipOnly -> f += Finding(Severity.MEDIUM, "WPA2 with TKIP", "TKIP is outdated; AES (CCMP) is the modern cipher.", "Set the cipher to AES/CCMP.", 10)
      s.type == SecurityType.WPA2 -> f += Finding(Severity.INFO, "WPA2", "Acceptable. WPA3 is stronger if all your devices support it.", "Consider WPA2/WPA3 transition mode.")
      else -> f += Finding(Severity.INFO, s.type.label, "Modern Wi-Fi security.", "No action needed.")
    }
    if (s != null && s.wps) f += Finding(Severity.LOW, "WPS enabled", "WPS push-button/PIN setup widens the attack surface on some routers.", "Turn WPS off in the router if you do not use it.", 5)
    if (i.duplicateSsids.isNotEmpty()) {
      val d = minOf(10, 5 * i.duplicateSsids.size)
      f += Finding(Severity.LOW, "Same network name on several access points: ${i.duplicateSsids.joinToString()}",
        "Normal for mesh systems and range extenders. A fake access point would also look like this.", "Check that the BSSIDs belong to your own equipment.", d)
    }
    if (i.scannedDevices && i.unreviewedDevices > 0) {
      f += Finding(Severity.LOW, "${i.unreviewedDevices} device(s) not reviewed",
        "An unknown device is not necessarily a threat; many phones use a private address.", "Open Devices and mark each one as known or needs review.", minOf(10, 2 * i.unreviewedDevices))
    }
    var riskyLoss = 0
    for (r in i.risky) {
      val d = when (r.severity) { Severity.HIGH -> 10; Severity.MEDIUM -> 5; else -> 2 }
      riskyLoss += d
      f += Finding(r.severity, "${r.title} on ${r.deviceName} (port ${r.port})", "Found by a plain TCP connect check on ${r.ip}.", r.advice, minOf(d, 25 - minOf(25, riskyLoss - d)))
    }
    if (i.gatewayChanged) f += Finding(Severity.HIGH, "Gateway address changed", "The router address differs from the one seen before on this network.",
      "Make sure you did not replace the router. If not, someone may be impersonating it.", 15)
    if (i.dnsChanged) f += Finding(Severity.MEDIUM, "DNS servers changed", "DNS servers differ from the ones seen before on this network.", "Confirm the change was intended (e.g. a new router setting).", 10)
    if (!i.scannedDevices) f += Finding(Severity.INFO, "Device scan not run yet", "Unknown devices and exposed services could not be checked.", "Run Scan Network in Devices.")

    val total = f.sumOf { it.deduction }
    val score = (100 - total).coerceIn(0, 100)
    val grade = when { score >= 90 -> "A"; score >= 75 -> "B"; score >= 60 -> "C"; score >= 40 -> "D"; else -> "F" }
    val expl = "Score starts at 100. Each finding below subtracts the points shown on it (open/WEP network 40, legacy WPA 25, " +
      "gateway change 15, DNS change 10, risky service 2-10, unreviewed devices up to 10). Findings that could not be checked subtract nothing. " +
      "It is a rule-of-thumb summary, not a security audit."
    return SecurityReport(score, grade, f.sortedByDescending { it.severity.ordinal }, expl)
  }
}
