package com.trademaster.app.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.trademaster.app.MainActivity
import com.trademaster.app.R

object Notifier {
    const val ALERT_CHANNEL = "tm_alerts_v1"
    const val MONITOR_CHANNEL = "tm_monitor"

    fun init(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val ch = NotificationChannel(ALERT_CHANNEL, "Signal and volume alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Unusual buying/selling and your coin alerts"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 150, 300)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        }
        nm.createNotificationChannel(ch)
        nm.createNotificationChannel(
            NotificationChannel(MONITOR_CHANNEL, "Market watching", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows that Trading Master is watching the market for you"
            },
        )
    }

    private fun openIntent(context: Context, symbol: String?, code: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (symbol != null) putExtra("symbol", symbol)
        }
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun monitorNotification(context: Context): Notification =
        NotificationCompat.Builder(context, MONITOR_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Trading Master is watching")
            .setContentText("Looking for unusual volume and your coin alerts")
            .setOngoing(true)
            .setContentIntent(openIntent(context, null, 1))
            .build()

    /** One-shot heads-up notification for strict high-quality AI signals. */
    @SuppressLint("MissingPermission")
    fun signal(context: Context, e: AlertEvent) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val id = 30_000 + (e.symbol.hashCode() and 0xFFFF)
        val n = NotificationCompat.Builder(app, ALERT_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(e.title)
            .setContentText(e.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(e.text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openIntent(app, e.symbol, id))
            .build()
        try { NotificationManagerCompat.from(app).notify(id, n) } catch (_: Exception) {}
    }

    /** Posts the alert, then again after 15 s and 30 s so it is noticed (3 times in all). */
    @SuppressLint("MissingPermission")
    fun alert(context: Context, e: AlertEvent) {
        val app = context.applicationContext
        val id = 1000 + (e.symbol.hashCode() and 0xFFFF)
        fun post() {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val n = NotificationCompat.Builder(app, ALERT_CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(e.title)
                .setContentText(e.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(e.text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setOnlyAlertOnce(false)
                .setAutoCancel(true)
                .setContentIntent(openIntent(app, e.symbol, id))
                .build()
            try { NotificationManagerCompat.from(app).notify(id, n) } catch (_: Exception) {}
        }
        post()
        val h = Handler(Looper.getMainLooper())
        h.postDelayed({ post() }, 15_000)
        h.postDelayed({ post() }, 30_000)
    }

    /** A louder three-beep warning plus a long buzz, used for the signal scanner popup. */
    fun warning(context: Context) {
        val app = context.applicationContext
        try {
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 90)
            tg.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
            Handler(Looper.getMainLooper()).postDelayed({ try { tg.release() } catch (_: Exception) {} }, 1500)
        } catch (_: Exception) {}
        try {
            val v = app.getSystemService(Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= 26) v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250, 120, 450), -1))
            else @Suppress("DEPRECATION") v?.vibrate(longArrayOf(0, 250, 120, 250, 120, 450), -1)
        } catch (_: Exception) {}
    }

    /** Sound and buzz for the popup while the app is open. */
    fun beep(context: Context) {
        val app = context.applicationContext
        try { RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() } catch (_: Exception) {}
        try {
            val v = app.getSystemService(Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= 26) v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
            else @Suppress("DEPRECATION") v?.vibrate(longArrayOf(0, 300, 150, 300), -1)
        } catch (_: Exception) {}
    }
}
