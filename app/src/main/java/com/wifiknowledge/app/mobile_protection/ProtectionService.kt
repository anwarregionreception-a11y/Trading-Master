package com.wifiknowledge.app.mobile_protection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.wifiknowledge.app.WkApp
import kotlinx.coroutines.*

/**
 * Foreground service that keeps the local pairing server alive and periodically marks stale
 * child devices offline. Must be running on the Parent phone for pairing or heartbeats to work.
 */
class ProtectionService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var watchdog: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    val c = (application as WkApp).container
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CH, "Mobile Protection", NotificationManager.IMPORTANCE_LOW))
    val n: Notification = NotificationCompat.Builder(this, CH).setSmallIcon(android.R.drawable.ic_lock_idle_lock)
      .setContentTitle("Mobile Protection active").setContentText("Listening for paired child devices on this Wi-Fi").setOngoing(true).build()
    if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTIF_ID, n)
    c.mobileProtection.server.start(scope)
    watchdog = scope.launch { while (isActive) { delay(20_000); c.mobileProtection.repo.checkOffline() } }
  }

  override fun onDestroy() {
    watchdog?.cancel()
    val c = (application as WkApp).container
    c.mobileProtection.server.stop()
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val CH = "wk_protection"
    private const val NOTIF_ID = 9001
    fun start(ctx: Context) { androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, ProtectionService::class.java)) }
    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, ProtectionService::class.java)) }
  }
}
