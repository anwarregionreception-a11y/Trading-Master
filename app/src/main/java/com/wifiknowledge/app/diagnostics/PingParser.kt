package com.wifiknowledge.app.diagnostics

import kotlin.math.abs

data class PingStats(val sent: Int, val received: Int, val minMs: Double?, val avgMs: Double?, val maxMs: Double?, val jitterMs: Double?, val times: List<Double>) {
  val lossPercent: Double get() = if (sent == 0) 100.0 else (sent - received) * 100.0 / sent
}

enum class HopKind { TTL_EXCEEDED, REACHED, NONE }
data class Hop(val ttl: Int, val kind: HopKind, val ip: String?, val ms: Double?)

object PingParser {
  private val timeRe = Regex("time[=<]([0-9.]+) ?ms")
  private val statRe = Regex("(\\d+) packets transmitted, (\\d+) (?:packets )?received")
  private val rttRe = Regex("= ([0-9.]+)/([0-9.]+)/([0-9.]+)")
  private val fromRe = Regex("[Ff]rom ([0-9a-fA-F.:]+)")
  private val bytesFromRe = Regex("bytes from ([0-9a-fA-F.:]+)")

  fun parse(output: String): PingStats {
    val times = timeRe.findAll(output).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
    val st = statRe.find(output)
    val sent = st?.groupValues?.get(1)?.toIntOrNull() ?: times.size
    val rec = st?.groupValues?.get(2)?.toIntOrNull() ?: times.size
    val rtt = rttRe.find(output)
    val min = rtt?.groupValues?.get(1)?.toDoubleOrNull() ?: times.minOrNull()
    val avg = rtt?.groupValues?.get(2)?.toDoubleOrNull() ?: times.takeIf { it.isNotEmpty() }?.average()
    val max = rtt?.groupValues?.get(3)?.toDoubleOrNull() ?: times.maxOrNull()
    return PingStats(sent, rec, min, avg, max, jitter(times), times)
  }

  /** Mean absolute difference between consecutive round-trip times. */
  fun jitter(t: List<Double>): Double? = if (t.size < 2) null else t.zipWithNext { a, b -> abs(b - a) }.average()

  fun parseHop(ttl: Int, output: String): Hop {
    val time = timeRe.find(output)?.groupValues?.get(1)?.toDoubleOrNull()
    bytesFromRe.find(output)?.let { return Hop(ttl, HopKind.REACHED, it.groupValues[1].trimEnd(':'), time) }
    if (output.contains("Time to live exceeded", true) || output.contains("ttl exceeded", true)) {
      fromRe.find(output)?.let { return Hop(ttl, HopKind.TTL_EXCEEDED, it.groupValues[1].trimEnd(':'), time) }
    }
    return Hop(ttl, HopKind.NONE, null, null)
  }
}
