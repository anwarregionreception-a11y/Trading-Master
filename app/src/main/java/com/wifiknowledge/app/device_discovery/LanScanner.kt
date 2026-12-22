package com.wifiknowledge.app.device_discovery

import android.content.Context
import com.wifiknowledge.app.domain.*
import com.wifiknowledge.app.diagnostics.PingParser
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class LanScanResult(val hosts: List<DiscoveredHost>, val notes: List<String>, val arpAvailable: Boolean)

class LanScanner(context: Context) {
  private val mdns = MdnsDiscovery(context)

  private class Probe(val alive: Boolean, val ports: List<Int>, val ms: Long?, val methods: Set<String>)

  suspend fun scan(s: NetworkSnapshot, onProgress: (Int, Int) -> Unit): LanScanResult = coroutineScope {
    val ip = s.localIp; val prefix = s.prefixLength
    if (ip == null || prefix == null) return@coroutineScope LanScanResult(emptyList(), listOf("Not connected to a Wi-Fi network."), false)
    val notes = mutableListOf<String>()
    if (Subnet.isTruncated(prefix)) notes += "This network is larger than /24; only the /24 around your phone was scanned."
    if (!Subnet.isPrivate(ip)) notes += "The address $ip is not a private LAN address; scan skipped for safety."
    if (!Subnet.isPrivate(ip)) return@coroutineScope LanScanResult(emptyList(), notes, false)

    val targets = Subnet.hosts(ip, prefix)
    val mdnsJob = async { runCatching { mdns.discover() }.getOrDefault(emptyList()) }
    val sem = Semaphore(32)
    val done = AtomicInteger(0)
    val probes = targets.map { t ->
      async(Dispatchers.IO) {
        sem.withPermit { probe(t) }.also { onProgress(done.incrementAndGet(), targets.size) }
      }
    }.awaitAll()

    val arp = readArp()
    val services = mdnsJob.await()
    val hosts = mutableListOf<DiscoveredHost>()
    for ((i, p) in probes.withIndex()) {
      val t = targets[i]
      if (!p.alive && t !in arp) continue
      val methods = p.methods.toMutableSet().also { if (t in arp) it += "ARP" }
      val mine = services.filter { it.ip == t }
      if (mine.isNotEmpty()) methods += "mDNS"
      val host = withTimeoutOrNull(900) { withContext(Dispatchers.IO) { runCatching { InetAddress.getByName(t).canonicalHostName }.getOrNull() } }
        ?.takeIf { it != t }
      hosts += DiscoveredHost(t, arp[t], host, p.ports, mine.map { it.type }.distinct(), p.ms, methods)
    }
    // Devices only seen through mDNS
    for ((ipm, list) in services.filter { it.ip != null && it.ip != ip && Subnet.isPrivate(it.ip!!) }.groupBy { it.ip!! }) {
      if (hosts.none { it.ip == ipm }) hosts += DiscoveredHost(ipm, arp[ipm], null, emptyList(), list.map { it.type }.distinct(), null, setOf("mDNS"))
    }
    hosts += DiscoveredHost(ip, null, null, emptyList(), emptyList(), 0, setOf("This device"), self = true)
    if (arp.isEmpty()) notes += "MAC addresses are unavailable: Android 10+ blocks apps from reading the ARP table. Devices are identified by IP address."
    notes += "Devices with client isolation, a firewall or sleeping Wi-Fi may not answer. A missing device is not proof it is absent."
    LanScanResult(hosts.sortedBy { Subnet.toInt(it.ip) ?: 0 }, notes, arp.isNotEmpty())
  }

  private suspend fun probe(ip: String): Probe = coroutineScope {
    val icmp = async { pingOnce(ip) }
    val quick = ServiceGuess.quickPorts.map { port -> async { tcp(ip, port) } }.awaitAll()
    val icmpMs = icmp.await()
    val open = ServiceGuess.quickPorts.filterIndexed { i, _ -> quick[i].first == TcpState.OPEN }.toMutableList()
    val refused = quick.any { it.first == TcpState.REFUSED }
    val alive = icmpMs != null || open.isNotEmpty() || refused
    val methods = mutableSetOf<String>()
    if (icmpMs != null) methods += "ICMP ping"
    if (open.isNotEmpty() || refused) methods += "TCP check"
    if (alive) {
      for (p in ServiceGuess.scanPorts) if (p !in ServiceGuess.quickPorts && tcp(ip, p, 250).first == TcpState.OPEN) open += p
    }
    val tcpMs = quick.filter { it.first != TcpState.TIMEOUT }.minOfOrNull { it.second }
    Probe(alive, open.sorted(), icmpMs?.toLong() ?: tcpMs, methods)
  }

  private enum class TcpState { OPEN, REFUSED, TIMEOUT }

  /** Plain connect(); no data is ever sent. A refusal still proves the host is up. */
  private suspend fun tcp(ip: String, port: Int, timeout: Int = 300): Pair<TcpState, Long> = withContext(Dispatchers.IO) {
    val t0 = System.nanoTime()
    val st = try {
      Socket().use { it.connect(InetSocketAddress(ip, port), timeout) }; TcpState.OPEN
    } catch (e: ConnectException) { TcpState.REFUSED } catch (_: Exception) { TcpState.TIMEOUT }
    st to (System.nanoTime() - t0) / 1_000_000
  }

  private suspend fun pingOnce(ip: String): Double? = withContext(Dispatchers.IO) {
    try {
      val p = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", ip).redirectErrorStream(true).start()
      val out = p.inputStream.bufferedReader().readText()
      if (!p.waitFor(3, TimeUnit.SECONDS)) { p.destroyForcibly(); return@withContext null }
      val s = PingParser.parse(out)
      if (s.received > 0) s.avgMs ?: 1.0 else null
    } catch (_: Exception) { null }
  }

  private fun readArp(): Map<String, String> = try {
    File("/proc/net/arp").readLines().drop(1).mapNotNull { l ->
      val c = l.trim().split(Regex("\\s+"))
      if (c.size >= 4 && c[2] == "0x2") Mac.normalize(c[3])?.let { c[0] to it } else null
    }.toMap()
  } catch (_: Exception) { emptyMap() }
}
