package com.wifiknowledge.app.reports

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.wifiknowledge.app.core.Fmt
import com.wifiknowledge.app.domain.*
import java.io.File

data class ReportData(
  val generatedAt: Long, val network: NetworkSnapshot, val devices: List<DeviceRecord>, val signal: List<SignalSample>,
  val diagnostics: List<DiagResult>, val security: SecurityReport?, val nearby: List<AccessPoint>,
)

object ReportBuilder {
  fun csvCell(s: String): String {
    var v = s
    if (v.isNotEmpty() && v[0] in "=+-@\t\r") v = "'$v" // stop spreadsheet formula injection
    return if (v.any { it == ',' || it == '"' || it == '\n' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
  }

  private fun row(vararg c: Any?) = c.joinToString(",") { csvCell(it?.toString() ?: "") }

  fun csv(d: ReportData): String = buildString {
    val n = d.network
    appendLine("# Wifi Knowledge report"); appendLine(row("generated", Fmt.time(d.generatedAt)))
    appendLine(); appendLine("# Network configuration")
    appendLine(row("ssid", n.ssid ?: "unavailable")); appendLine(row("bssid", n.bssid ?: "unavailable")); appendLine(row("local_ip", n.localIp))
    appendLine(row("gateway", n.gatewayIp)); appendLine(row("subnet", n.subnetText)); appendLine(row("dns", n.dns.joinToString(" ")))
    appendLine(row("frequency_mhz", n.frequencyMhz)); appendLine(row("channel", n.channel)); appendLine(row("link_speed_mbps", n.linkSpeedMbps))
    appendLine(row("rssi_dbm", n.rssiDbm)); appendLine(row("security", n.security?.type?.label ?: "unavailable"))
    appendLine(); appendLine("# Discovered devices")
    appendLine(row("name", "ip", "mac", "vendor", "type_estimate", "confidence", "online", "first_seen", "last_seen", "services", "discovery", "trust", "notes"))
    d.devices.forEach { appendLine(row(it.displayName, it.ip, it.mac ?: "unavailable", it.vendor ?: "", it.type.label, it.confidence.label, it.online, Fmt.time(it.firstSeen), Fmt.time(it.lastSeen), it.services.joinToString("; "), it.methods.joinToString("; "), it.trust.label, it.notes)) }
    appendLine(); appendLine("# Signal history"); appendLine(row("time", "rssi_dbm", "frequency_mhz"))
    d.signal.forEach { appendLine(row(Fmt.time(it.time), it.rssiDbm, it.frequencyMhz)) }
    appendLine(); appendLine("# Diagnostic results"); appendLine(row("time", "test", "ok", "summary"))
    d.diagnostics.forEach { appendLine(row(Fmt.time(it.time), it.name, it.ok, it.summary)) }
    appendLine(); appendLine("# Security findings")
    d.security?.let { s ->
      appendLine(row("score", s.score, "grade", s.grade)); appendLine(row("severity", "title", "detail", "recommendation", "points_deducted"))
      s.findings.forEach { appendLine(row(it.severity.label, it.title, it.detail, it.recommendation, it.deduction)) }
    } ?: appendLine("not evaluated")
  }

  fun lines(d: ReportData): List<String> = buildList {
    val n = d.network
    add("WIFI KNOWLEDGE - NETWORK REPORT"); add("Generated: ${Fmt.time(d.generatedAt)}"); add("")
    add("NETWORK CONFIGURATION")
    add("SSID: ${n.ssid ?: "unavailable"}   BSSID: ${n.bssid ?: "unavailable"}")
    add("Local IP: ${n.localIp ?: "-"}   Gateway: ${n.gatewayIp ?: "-"}"); add("Subnet: ${n.subnetText ?: "-"}"); add("DNS: ${n.dns.joinToString().ifEmpty { "-" }}")
    add("Frequency: ${n.frequencyMhz ?: "-"} MHz  Channel: ${n.channel ?: "-"}  Link speed: ${n.linkSpeedMbps ?: "-"} Mbps  Signal: ${n.rssiDbm ?: "-"} dBm")
    add("Security: ${n.security?.type?.label ?: "unavailable"}"); add("")
    add("DISCOVERED DEVICES (${d.devices.size}) - estimates; hidden devices are possible")
    d.devices.forEach { add("${it.ip}  ${it.displayName}  [${it.type.label}, ${it.confidence.label}]  ${if (it.online) "online" else "offline"}  ${it.trust.label}"); add("   first ${Fmt.time(it.firstSeen)}  last ${Fmt.time(it.lastSeen)}  via ${it.methods.joinToString()}") }
    add("")
    add("SIGNAL HISTORY (${d.signal.size} samples)")
    if (d.signal.isNotEmpty()) { val r = d.signal.map { it.rssiDbm }; add("min ${r.min()} / avg ${r.average().toInt()} / max ${r.max()} dBm, ${Fmt.time(d.signal.first().time)} to ${Fmt.time(d.signal.last().time)}") }
    add(""); add("DIAGNOSTICS")
    d.diagnostics.takeLast(30).forEach { add("${Fmt.time(it.time)}  ${if (it.ok) "OK  " else "FAIL"}  ${it.name}: ${it.summary}") }
    add(""); add("SECURITY")
    d.security?.let { s -> add("Score ${s.score}/100 (grade ${s.grade})"); add(s.explanation); s.findings.forEach { add("[${it.severity.label}] ${it.title}  (-${it.deduction})"); add("   ${it.recommendation}") } } ?: add("Not evaluated")
  }

  private fun dir(ctx: Context) = File(ctx.cacheDir, "reports").apply { mkdirs() }

  fun writeCsv(ctx: Context, d: ReportData): File = File(dir(ctx), "wifi-knowledge-report.csv").also { it.writeText(csv(d)) }

  fun writePdf(ctx: Context, d: ReportData): File {
    val f = File(dir(ctx), "wifi-knowledge-report.pdf")
    val doc = PdfDocument()
    val paint = Paint().apply { textSize = 9f }
    val wrapped = lines(d).flatMap { wrap(it, 95) }
    val perPage = 62
    wrapped.chunked(perPage).ifEmpty { listOf(listOf("")) }.forEachIndexed { i, chunk ->
      val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
      chunk.forEachIndexed { j, l -> page.canvas.drawText(l, 36f, 50f + j * 12.5f, paint) }
      doc.finishPage(page)
    }
    f.outputStream().use { doc.writeTo(it) }
    doc.close()
    return f
  }

  fun wrap(s: String, w: Int): List<String> {
    if (s.length <= w) return listOf(s)
    val out = mutableListOf<String>(); var rest = s
    while (rest.length > w) { val cut = rest.lastIndexOf(' ', w).takeIf { it > 10 } ?: w; out += rest.substring(0, cut); rest = "   " + rest.substring(cut).trimStart() }
    out += rest
    return out
  }
}
