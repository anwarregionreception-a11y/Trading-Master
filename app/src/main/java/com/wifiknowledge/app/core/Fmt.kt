package com.wifiknowledge.app.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {
  fun bytes(n: Long): String {
    val v = n.toDouble()
    return when {
      v < 1024 -> "$n B"
      v < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", v / 1024)
      v < 1024.0 * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", v / 1024 / 1024)
      else -> String.format(Locale.US, "%.2f GB", v / 1024 / 1024 / 1024)
    }
  }

  fun speed(bps: Long): String = bytes(bps) + "/s"

  fun time(ms: Long): String = if (ms <= 0) "-" else SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()).format(Date(ms))

  fun clock(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))

  fun ago(ms: Long, now: Long = System.currentTimeMillis()): String {
    if (ms <= 0) return "never"
    val s = (now - ms) / 1000
    return when {
      s < 60 -> "${s}s ago"
      s < 3600 -> "${s / 60} min ago"
      s < 86400 -> "${s / 3600} h ago"
      else -> "${s / 86400} d ago"
    }
  }

  fun countdown(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
  }
}
