package com.wifiknowledge.app.diagnostics

import com.wifiknowledge.app.domain.DiagResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit

class Diagnostics {
  companion object {
    private val hostRe = Regex("^[A-Za-z0-9._:-]{1,253}$")
    fun validHost(h: String) = hostRe.matches(h.trim())
  }

  /** One ICMP ping run through the system ping tool; falls back to a timed TCP connect if the tool is unavailable. */
  private suspend fun runPing(host: String, count: Int, ttl: Int? = null, waitSec: Int = 2): String? = withContext(Dispatchers.IO) {
    if (!validHost(host)) return@withContext null
    try {
      val cmd = mutableListOf("/system/bin/ping", "-c", count.toString(), "-W", waitSec.toString())
      if (ttl != null) { cmd += "-t"; cmd += ttl.toString() }
      cmd += host.trim()
      val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
      val out = p.inputStream.bufferedReader().readText()
      if (!p.waitFor((count * (waitSec + 1) + 5).toLong(), TimeUnit.SECONDS)) { p.destroyForcibly(); return@withContext null }
      out
    } catch (_: Exception) { null }
  }

  private suspend fun tcpTimes(host: String, count: Int): List<Double> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Double>()
    repeat(count) {
      val t0 = System.nanoTime()
      try { Socket().use { it.connect(InetSocketAddress(host, 443), 2000) }; out += (System.nanoTime() - t0) / 1e6 } catch (_: Exception) {}
      delay(200)
    }
    out
  }

  suspend fun ping(host: String, count: Int = 4): DiagResult {
    val now = System.currentTimeMillis()
    if (!validHost(host)) return DiagResult(now, "Ping $host", false, "Not a valid host name or IP address.")
    val raw = runPing(host, count)
    if (raw != null) {
      val s = PingParser.parse(raw)
      if (s.sent > 0) return DiagResult(now, "Ping $host", s.received > 0, summary(s, "ICMP"))
    }
    val t = tcpTimes(host, count)
    val s = PingStats(count, t.size, t.minOrNull(), t.takeIf { it.isNotEmpty() }?.average(), t.maxOrNull(), PingParser.jitter(t), t)
    return DiagResult(now, "Ping $host", t.isNotEmpty(), summary(s, "TCP-443 fallback (ICMP ping tool unavailable)"))
  }

  fun summary(s: PingStats, method: String): String {
    fun f(v: Double?) = v?.let { String.format("%.1f", it) } ?: "-"
    return "${s.received}/${s.sent} replies, loss ${String.format("%.0f", s.lossPercent)}%, min ${f(s.minMs)} / avg ${f(s.avgMs)} / max ${f(s.maxMs)} ms, jitter ${f(s.jitterMs)} ms [$method]"
  }

  /** One round-trip time in ms, or null if no answer. */
  suspend fun pingMs(host: String): Double? {
    if (!validHost(host)) return null
    val raw = runPing(host, 1, waitSec = 1)
    if (raw != null) PingParser.parse(raw).times.firstOrNull()?.let { return it }
    return tcpTimes(host, 1).firstOrNull()
  }

  suspend fun dnsLookup(name: String): DiagResult = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    if (!validHost(name)) return@withContext DiagResult(now, "DNS $name", false, "Not a valid host name.")
    val t0 = System.nanoTime()
    try {
      val a = InetAddress.getAllByName(name.trim())
      val ms = (System.nanoTime() - t0) / 1e6
      DiagResult(now, "DNS $name", true, "${a.joinToString { it.hostAddress ?: "?" }} in ${String.format("%.0f", ms)} ms")
    } catch (e: Exception) { DiagResult(now, "DNS $name", false, "Lookup failed: ${e.javaClass.simpleName}") }
  }

  suspend fun gateway(ip: String?): DiagResult {
    if (ip == null) return DiagResult(System.currentTimeMillis(), "Gateway test", false, "No gateway address available (not connected to Wi-Fi?).")
    val r = ping(ip, 4)
    return r.copy(name = "Gateway test ($ip)")
  }

  suspend fun internet(): DiagResult = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    val t0 = System.nanoTime()
    try {
      val c = URL("https://connectivitycheck.gstatic.com/generate_204").openConnection() as HttpURLConnection
      c.connectTimeout = 4000; c.readTimeout = 4000; c.instanceFollowRedirects = false
      val code = c.responseCode
      c.disconnect()
      val ms = (System.nanoTime() - t0) / 1e6
      when (code) {
        204 -> DiagResult(now, "Internet test", true, "Internet reachable (HTTP 204 in ${String.format("%.0f", ms)} ms).")
        in 300..399 -> DiagResult(now, "Internet test", false, "Redirected (HTTP $code): probably a captive portal that needs a login.")
        else -> DiagResult(now, "Internet test", false, "Unexpected answer HTTP $code.")
      }
    } catch (e: Exception) { DiagResult(now, "Internet test", false, "No internet: ${e.javaClass.simpleName}") }
  }

  suspend fun latency(host: String = "1.1.1.1"): DiagResult {
    val r = ping(host, 10)
    return r.copy(name = "Latency / packet loss ($host)")
  }

  /** Probes once per second; reports loss and jitter over the whole run. */
  suspend fun stability(host: String, seconds: Int, onProgress: (Int) -> Unit): DiagResult {
    val times = mutableListOf<Double>()
    var sent = 0
    val start = System.currentTimeMillis()
    repeat(seconds) { i ->
      val t0 = System.currentTimeMillis()
      val raw = runPing(host, 1, waitSec = 1)
      sent++
      val s = raw?.let { PingParser.parse(it) }
      if (s != null && s.received > 0) times += s.times
      else if (raw == null) { val t = tcpTimes(host, 1); if (t.isNotEmpty()) times += t }
      onProgress(i + 1)
      val wait = 1000 - (System.currentTimeMillis() - t0)
      if (wait > 0) delay(wait)
    }
    val st = PingStats(sent, times.size, times.minOrNull(), times.takeIf { it.isNotEmpty() }?.average(), times.maxOrNull(), PingParser.jitter(times), times)
    val ok = st.received > 0 && st.lossPercent < 5
    return DiagResult(start, "Stability $host (${seconds}s)", ok, summary(st, "1 probe/s"))
  }

  suspend fun traceroute(host: String, maxHops: Int = 20, onHop: (Hop) -> Unit): DiagResult {
    val now = System.currentTimeMillis()
    if (!validHost(host)) return DiagResult(now, "Traceroute $host", false, "Not a valid host name or IP address.")
    var reached = false
    var any = false
    var hops = 0
    for (ttl in 1..maxHops) {
      val raw = runPing(host, 1, ttl, 2) ?: return DiagResult(now, "Traceroute $host", false, "The system ping tool is not available on this phone, so traceroute is unsupported here.")
      val hop = PingParser.parseHop(ttl, raw)
      onHop(hop); hops = ttl
      if (hop.kind != HopKind.NONE) any = true
      if (hop.kind == HopKind.REACHED) { reached = true; break }
    }
    return DiagResult(now, "Traceroute $host", reached, if (reached) "Reached in $hops hops." else if (any) "Did not reach the target within $maxHops hops (some routers do not answer)." else "No hop answered.")
  }
}
