package com.wifiknowledge.app.device_discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.wifiknowledge.app.domain.ServiceGuess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

data class MdnsService(val name: String, val type: String, val ip: String?)

/** Android NSD (mDNS) discovery of a fixed list of common service types. */
class MdnsDiscovery(context: Context) {
  private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

  @Suppress("DEPRECATION")
  suspend fun discover(durationMs: Long = 5000): List<MdnsService> = withContext(Dispatchers.IO) {
    val found = Collections.synchronizedList(mutableListOf<NsdServiceInfo>())
    val listeners = ServiceGuess.mdnsTypes.map { type ->
      object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(t: String?) {}
        override fun onDiscoveryStopped(t: String?) {}
        override fun onStartDiscoveryFailed(t: String?, e: Int) {}
        override fun onStopDiscoveryFailed(t: String?, e: Int) {}
        override fun onServiceFound(s: NsdServiceInfo) { found += s }
        override fun onServiceLost(s: NsdServiceInfo) {}
      } to type
    }
    listeners.forEach { (l, t) -> try { nsd.discoverServices(t, NsdManager.PROTOCOL_DNS_SD, l) } catch (_: Exception) {} }
    delay(durationMs)
    listeners.forEach { (l, _) -> try { nsd.stopServiceDiscovery(l) } catch (_: Exception) {} }

    val out = mutableListOf<MdnsService>()
    for (info in found.toList().distinctBy { it.serviceName + it.serviceType }.take(30)) {
      val r = withTimeoutOrNull(2000) {
        suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
          try {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
              override fun onResolveFailed(s: NsdServiceInfo?, e: Int) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
              override fun onServiceResolved(s: NsdServiceInfo?) { if (cont.isActive) cont.resumeWith(Result.success(s)) }
            })
          } catch (_: Exception) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
        }
      }
      out += MdnsService(info.serviceName, info.serviceType.trim('.'), r?.host?.hostAddress)
    }
    out
  }
}
