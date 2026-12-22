package com.wifiknowledge.app.signal_analyzer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.wifiknowledge.app.data.SignalStore
import com.wifiknowledge.app.domain.AccessPoint
import com.wifiknowledge.app.domain.NetworkSnapshot
import com.wifiknowledge.app.domain.SignalSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ScanOutcome(val aps: List<AccessPoint>, val startedNewScan: Boolean, val denied: Boolean, val note: String)

class SignalRepository(context: Context) {
  private val ctx = context.applicationContext
  private val wm = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
  private val store = SignalStore(ctx)
  private var lastSaved = 0L

  private val _history = MutableStateFlow(store.load())
  val history: StateFlow<List<SignalSample>> = _history

  private val _aps = MutableStateFlow<List<AccessPoint>>(emptyList())
  val lastAps: StateFlow<List<AccessPoint>> = _aps

  @Synchronized
  fun record(s: NetworkSnapshot) {
    val r = s.rssiDbm ?: return
    val list = (_history.value + SignalSample(s.time, r, s.frequencyMhz)).takeLast(600)
    _history.value = list
    if (s.time - lastSaved > 15_000) { lastSaved = s.time; store.save(list) }
  }

  @Synchronized fun prune(days: Int, now: Long = System.currentTimeMillis()) {
    _history.value = _history.value.filter { it.time >= now - days * 86_400_000L }
    store.save(_history.value)
  }

  @Synchronized fun clear() { _history.value = emptyList(); _aps.value = emptyList(); store.delete() }

  @Suppress("DEPRECATION")
  suspend fun scanNearby(): ScanOutcome = withContext(Dispatchers.Main.immediate) {
    try {
      var started = false
      val got = withTimeoutOrNull(8000) {
        suspendCancellableCoroutine<Boolean> { cont ->
          val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
              try { ctx.unregisterReceiver(this) } catch (_: Exception) {}
              if (cont.isActive) cont.resumeWith(Result.success(true))
            }
          }
          ContextCompat.registerReceiver(ctx, rx, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
          started = try { wm.startScan() } catch (_: SecurityException) { false }
          if (!started) { try { ctx.unregisterReceiver(rx) } catch (_: Exception) {}; if (cont.isActive) cont.resumeWith(Result.success(false)) }
          cont.invokeOnCancellation { try { ctx.unregisterReceiver(rx) } catch (_: Exception) {} }
        }
      }
      val results = wm.scanResults.map { AccessPoint(it.SSID.orEmpty(), it.BSSID.orEmpty(), it.frequency, it.level, it.capabilities.orEmpty()) }
      _aps.value = results
      val note = when {
        got == true -> "Fresh scan completed."
        else -> "Android limits Wi-Fi scans (about 4 per 2 minutes in the foreground), so these are the most recent results it already had."
      }
      ScanOutcome(results, started, false, note)
    } catch (_: SecurityException) {
      ScanOutcome(emptyList(), false, true, "Location permission is needed to list nearby networks.")
    }
  }
}
