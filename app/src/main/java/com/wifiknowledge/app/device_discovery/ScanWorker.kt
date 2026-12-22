package com.wifiknowledge.app.device_discovery

import android.content.Context
import androidx.work.*
import com.wifiknowledge.app.WkApp
import java.util.concurrent.TimeUnit

/** Periodic background scan. Runs only on unmetered networks with battery not low, never faster than every 15 minutes. */
class ScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
  override suspend fun doWork(): Result {
    val c = (applicationContext as WkApp).container
    if (!c.settings.consent) return Result.success()
    c.checkBaseline(c.wifi.snapshot())
    c.discovery.scan()
    c.access.recover()
    c.prune()
    return Result.success()
  }

  companion object {
    private const val NAME = "wk_periodic_scan"

    fun apply(ctx: Context, minutes: Int) {
      val wm = WorkManager.getInstance(ctx)
      if (minutes <= 0) { wm.cancelUniqueWork(NAME); return }
      val req = PeriodicWorkRequestBuilder<ScanWorker>(minutes.toLong().coerceAtLeast(15), TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()).build()
      wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
  }
}
