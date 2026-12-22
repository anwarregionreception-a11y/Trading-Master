package com.wifiknowledge.app.domain

import kotlin.math.sqrt

data class Congestion(val score: Int, val label: String, val sameChannel: Int, val overlapping: Int)

object SignalMath {
  /** Rough estimate, not a measured quality: -100 dBm = 0 %, -50 dBm = 100 %. */
  fun quality(dbm: Int): Int = (2 * (dbm + 100)).coerceIn(0, 100)

  fun label(dbm: Int): String = when {
    dbm >= -50 -> "Excellent"
    dbm >= -60 -> "Good"
    dbm >= -70 -> "Fair"
    else -> "Weak"
  }

  fun channelOf(freq: Int): Int? = when (freq) {
    2484 -> 14
    in 2412..2472 -> (freq - 2407) / 5
    in 5160..5885 -> (freq - 5000) / 5
    in 5955..7115 -> (freq - 5950) / 5
    else -> null
  }

  fun band(freq: Int): String = when {
    freq < 3000 -> "2.4 GHz"
    freq < 5925 -> "5 GHz"
    else -> "6 GHz"
  }

  /**
   * Congestion estimate from the access points Android let us see. It is an estimate only: Android
   * throttles scans and hides some networks, and channel width is ignored.
   */
  fun congestion(freq: Int, others: List<Pair<Int, Int>>): Congestion {
    val ch = channelOf(freq) ?: return Congestion(0, "Unknown", 0, 0)
    val is24 = freq < 3000
    var same = 0
    var overlap = 0
    var load = 0.0
    for ((f, rssi) in others) {
      val c = channelOf(f) ?: continue
      if ((f < 3000) != is24) continue
      val w = ((rssi + 100) / 60.0).coerceIn(0.0, 1.0)
      if (c == ch) { same++; load += w }
      else if (is24 && kotlin.math.abs(c - ch) <= 4) { overlap++; load += w * 0.6 }
    }
    val score = (load * 25).toInt().coerceIn(0, 100)
    val label = when { score < 25 -> "Low"; score < 60 -> "Medium"; else -> "High" }
    return Congestion(score, label, same, overlap)
  }

  /** Best of the non-overlapping 2.4 GHz channels (1, 6, 11) by the same estimate. */
  fun bestChannel24(aps: List<Pair<Int, Int>>): Int =
    listOf(1, 6, 11).minByOrNull { congestion(2407 + it * 5, aps).score } ?: 1

  data class Stability(val label: String, val stdDev: Double)

  fun stability(values: List<Int>): Stability? {
    if (values.size < 5) return null
    val mean = values.average()
    val sd = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
    return Stability(if (sd <= 3) "Stable" else if (sd <= 6) "Variable" else "Unstable", sd)
  }
}
