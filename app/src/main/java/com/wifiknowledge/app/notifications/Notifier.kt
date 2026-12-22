package com.wifiknowledge.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wifiknowledge.app.domain.AlertItem

object Notifier {
  private const val CH = "wk_alerts"

  fun createChannel(ctx: Context) {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CH, "Security alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
      description = "New devices, gateway/DNS changes and other network alerts"
    })
  }

  @Suppress("MissingPermission")
  fun show(ctx: Context, a: AlertItem) {
    val nm = NotificationManagerCompat.from(ctx)
    if (!nm.areNotificationsEnabled()) return
    val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle(a.title).setContentText(a.message).setStyle(NotificationCompat.BigTextStyle().bigText(a.message))
      .setAutoCancel(true).build()
    try { nm.notify(a.id.hashCode(), n) } catch (_: SecurityException) {}
  }
}
