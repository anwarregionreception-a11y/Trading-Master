package com.wifiknowledge.app.network

import android.Manifest
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.wifiknowledge.app.core.Perms
import com.wifiknowledge.app.domain.NetworkSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.Inet4Address

/** Reads the current Wi-Fi connection. Anything Android hides becomes null and is shown as "unavailable", never invented. */
class WifiRepository(context: Context) {
  private val ctx = context.applicationContext
  private val wm = ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager
  private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

  @Suppress("DEPRECATION")
  fun snapshot(now: Long = System.currentTimeMillis()): NetworkSnapshot {
    val net = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
      ?: return NetworkSnapshot(time = now)
    val lp = cm.getLinkProperties(net)
    val caps = cm.getNetworkCapabilities(net)
    val info = try { wm.connectionInfo } catch (_: SecurityException) { null }

    val ssid = info?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && it != "<unknown ssid>" && it != WifiManager.UNKNOWN_SSID }
    val bssid = info?.bssid?.takeIf { it.isNotEmpty() && it != "02:00:00:00:00:00" }
    val rssi = info?.rssi?.takeIf { it in -126..0 }
    val freq = info?.frequency?.takeIf { it > 0 }
    val speed = info?.linkSpeed?.takeIf { it > 0 }
    val v4 = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }
    val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
    val dns = lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()
    val capsText = if (bssid != null && Perms.has(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) {
      try { wm.scanResults.firstOrNull { it.BSSID.equals(bssid, true) }?.capabilities } catch (_: SecurityException) { null }
    } else null

    return NetworkSnapshot(
      connected = true, ssid = ssid, bssid = bssid, localIp = v4?.address?.hostAddress, gatewayIp = gw,
      prefixLength = v4?.prefixLength, dns = dns, frequencyMhz = freq, linkSpeedMbps = speed, rssiDbm = rssi,
      capabilities = capsText, internetValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true, time = now,
    )
  }

  fun stream(periodMs: Long = 2000): Flow<NetworkSnapshot> = flow {
    while (true) { emit(snapshot()); delay(periodMs) }
  }.flowOn(Dispatchers.IO)
}
