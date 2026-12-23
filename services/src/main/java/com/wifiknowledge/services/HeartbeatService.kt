package com.wifiknowledge.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

/** Keeps the parent informed that this device is online, once every ~30 seconds, while paired. */
class HeartbeatService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var job: Job? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    val nm = getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CH, "Protection active", NotificationManager.IMPORTANCE_LOW))
    val n: Notification = NotificationCompat.Builder(this, CH).setSmallIcon(android.R.drawable.ic_lock_idle_lock)
      .setContentTitle("Protection active").setContentText("Connected to parent on this Wi-Fi").setOngoing(true).build()
    if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(NOTIF_ID, n)
    val app = application as ServicesApp
    job = scope.launch {
      while (isActive) {
        if (app.store.isPaired) {
          val bm = getSystemService(BatteryManager::class.java)
          val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
          app.client.heartbeat(app.store, pct)
        } else stopSelf()
        delay(30_000)
      }
    }
  }

  override fun onDestroy() { job?.cancel(); scope.cancel(); super.onDestroy() }

  companion object {
    private const val CH = "services_hb"
    private const val NOTIF_ID = 7001
    fun start(ctx: Context) { androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, HeartbeatService::class.java)) }
    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, HeartbeatService::class.java)) }
  }
}
