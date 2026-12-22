package com.wifiknowledge.app.device_control

import android.content.Context
import androidx.work.*
import com.wifiknowledge.app.WkApp
import com.wifiknowledge.app.domain.AlertDraft
import com.wifiknowledge.app.domain.AlertType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Restores in-process while the app lives, and through WorkManager if the app is killed (timing is then "about", not exact). */
class AndroidRestoreScheduler(
  private val ctx: Context, private val scope: CoroutineScope, private val access: () -> AccessController,
) : RestoreScheduler {
  private val jobs = HashMap<String, Job>()

  @Synchronized
  override fun schedule(id: String, delayMs: Long) {
    jobs.remove(id)?.cancel()
    jobs[id] = scope.launch {
      delay(delayMs)
      val ok = access().resume(id, "timer").isSuccess
      if (!ok) RestoreWorker.enqueue(ctx, id, 15_000)
    }
    RestoreWorker.enqueue(ctx, id, delayMs + 5_000)
  }

  @Synchronized
  override fun cancel(id: String) {
    jobs.remove(id)?.cancel()
    WorkManager.getInstance(ctx).cancelUniqueWork("restore-$id")
  }
}

class RestoreWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
  companion object {
    fun enqueue(ctx: Context, id: String, delayMs: Long) {
      val req = OneTimeWorkRequestBuilder<RestoreWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        .setInputData(workDataOf("id" to id)).build()
      WorkManager.getInstance(ctx).enqueueUniqueWork("restore-$id", ExistingWorkPolicy.REPLACE, req)
    }
  }

  override suspend fun doWork(): Result {
    val id = inputData.getString("id") ?: return Result.failure()
    val c = (applicationContext as WkApp).container
    val rec = c.access.records.value.firstOrNull { it.id == id } ?: return Result.success()
    if (rec.status == PauseStatus.RESTORED) return Result.success()
    val res = c.access.resume(id, "timer")
    return if (res.isSuccess) {
      c.alerts.add(AlertDraft(AlertType.ACCESS, "Internet access restored", "${rec.deviceName} (${rec.ip}) was restored automatically."))
      Result.success()
    } else if (runAttemptCount < 5) Result.retry()
    else {
      c.alerts.add(AlertDraft(AlertType.ACCESS, "Could not restore access", "${rec.deviceName} (${rec.ip}) is still paused. Remove the rule on the router yourself. Reason: ${res.exceptionOrNull()?.message}"))
      Result.failure()
    }
  }
}
