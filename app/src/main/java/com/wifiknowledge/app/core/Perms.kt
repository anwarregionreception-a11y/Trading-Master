package com.wifiknowledge.app.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

object Perms {
  /** Runtime permissions this app asks for on a given Android version. */
  fun required(sdk: Int): List<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (sdk >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
  }

  fun explanation(permission: String): String = when (permission) {
    Manifest.permission.ACCESS_FINE_LOCATION ->
      "Android treats the Wi-Fi name (SSID), the access-point address (BSSID) and nearby-network scans as location data. " +
        "Wifi Knowledge never reads your GPS position or stores it."
    Manifest.permission.POST_NOTIFICATIONS -> "Used only to show the security alerts you enable (new device, gateway change, ...)."
    else -> permission
  }

  fun title(permission: String): String = when (permission) {
    Manifest.permission.ACCESS_FINE_LOCATION -> "Location (for Wi-Fi details)"
    Manifest.permission.POST_NOTIFICATIONS -> "Notifications"
    else -> permission
  }

  fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

  fun missing(ctx: Context, sdk: Int): List<String> = required(sdk).filter { !has(ctx, it) }
}
