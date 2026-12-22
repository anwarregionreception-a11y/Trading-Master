package com.wifiknowledge.app.traffic_monitor

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.Process
import com.wifiknowledge.app.domain.TrafficSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

data class AppUsage(val uid: Int, val name: String, val rx: Long, val tx: Long) { val total get() = rx + tx }

class TrafficRepository(context: Context) {
  private val ctx = context.applicationContext
  private var baseRx = -1L
  private var baseTx = -1L

  /** Speeds of THIS phone only (all of its interfaces). Other devices on the Wi-Fi are not visible. */
  fun stream(): Flow<TrafficSample> = flow {
    var lastRx = TrafficStats.getTotalRxBytes()
    var lastTx = TrafficStats.getTotalTxBytes()
    if (baseRx < 0) { baseRx = lastRx; baseTx = lastTx }
    var lastT = System.currentTimeMillis()
    while (true) {
      delay(1000)
      val now = System.currentTimeMillis()
      val rx = TrafficStats.getTotalRxBytes()
      val tx = TrafficStats.getTotalTxBytes()
      if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) { emit(TrafficSample(now, 0, 0)); continue }
      val dt = (now - lastT).coerceAtLeast(1)
      emit(TrafficSample(now, ((rx - lastRx) * 1000 / dt).coerceAtLeast(0), ((tx - lastTx) * 1000 / dt).coerceAtLeast(0)))
      lastRx = rx; lastTx = tx; lastT = now
    }
  }.flowOn(Dispatchers.IO)

  /** Bytes moved by this phone since the monitor was first opened. */
  fun sessionTotals(): Pair<Long, Long> {
    val rx = TrafficStats.getTotalRxBytes(); val tx = TrafficStats.getTotalTxBytes()
    if (baseRx < 0 || rx < 0) return 0L to 0L
    return (rx - baseRx).coerceAtLeast(0) to (tx - baseTx).coerceAtLeast(0)
  }

  fun hasUsageAccess(): Boolean {
    val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
  }

  /** Wi-Fi bytes per app since [since] (needs the special "Usage access" permission). */
  @Suppress("DEPRECATION")
  suspend fun wifiUsage(since: Long): List<AppUsage> = withContext(Dispatchers.IO) {
    if (!hasUsageAccess()) return@withContext emptyList()
    val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
    val rx = HashMap<Int, Long>(); val tx = HashMap<Int, Long>()
    try {
      val stats = nsm.querySummary(ConnectivityManager.TYPE_WIFI, null, since, System.currentTimeMillis())
      val b = NetworkStats.Bucket()
      while (stats.hasNextBucket()) {
        stats.getNextBucket(b)
        rx[b.uid] = (rx[b.uid] ?: 0L) + b.rxBytes
        tx[b.uid] = (tx[b.uid] ?: 0L) + b.txBytes
      }
      stats.close()
    } catch (_: Exception) { return@withContext emptyList() }
    (rx.keys + tx.keys).map { AppUsage(it, nameOf(it), rx[it] ?: 0, tx[it] ?: 0) }.sortedByDescending { it.total }
  }

  private fun nameOf(uid: Int): String {
    when (uid) { 0 -> return "Root / kernel"; 1000 -> return "Android system"; NetworkStats.Bucket.UID_REMOVED -> return "Removed apps"; NetworkStats.Bucket.UID_TETHERING -> return "Tethering" }
    val pm = ctx.packageManager
    val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return "UID $uid"
    return try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: PackageManager.NameNotFoundException) { pkg }
  }
}
