package com.wifiknowledge.app.device_control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class PauseStatus { ACTIVE, RESTORED }

data class PauseRecord(
  val id: String, val deviceKey: String, val deviceName: String, val ip: String,
  val startedAt: Long, val durationMs: Long, val restoreAt: Long, val handle: String, val integrationId: String,
  val status: PauseStatus, val restoredAt: Long = 0, val restoredBy: String = "", val lastError: String = "",
)

interface PauseStorage { fun load(): List<PauseRecord>; fun save(list: List<PauseRecord>) }
interface RestoreScheduler { fun schedule(id: String, delayMs: Long); fun cancel(id: String) }
fun interface Clock { fun now(): Long }

/**
 * Pause / resume with automatic restoration. State lives in [PauseStorage] so [recover] can finish
 * restorations after the app or phone restarted. Restoration depends on the router being reachable.
 */
class AccessController(
  private val router: () -> RouterIntegration,
  private val storage: PauseStorage,
  private val scheduler: RestoreScheduler,
  private val clock: Clock = Clock { System.currentTimeMillis() },
) {
  private val lock = Mutex()
  private val _records = MutableStateFlow(storage.load())
  val records: StateFlow<List<PauseRecord>> = _records

  fun active(): List<PauseRecord> = _records.value.filter { it.status == PauseStatus.ACTIVE }
  fun activeFor(deviceKey: String) = active().firstOrNull { it.deviceKey == deviceKey }

  private fun commit(list: List<PauseRecord>) { _records.value = list.takeLast(200); storage.save(_records.value) }

  suspend fun pause(deviceKey: String, name: String, ip: String, mac: String?, durationMs: Long): Result<PauseRecord> {
    val r = router()
    if (r.kind == IntegrationKind.NONE) return Result.failure(UnsupportedRouterException())
    if (durationMs < 1000) return Result.failure(IllegalArgumentException("Duration too short"))
    if (activeFor(deviceKey) != null) return Result.failure(IllegalStateException("This device is already paused"))
    val handle = r.block(ip, mac, name).getOrElse { return Result.failure(it) }
    val now = clock.now()
    val rec = PauseRecord("p$now-${deviceKey.hashCode().toUInt()}", deviceKey, name, ip, now, durationMs, now + durationMs, handle, r.id, PauseStatus.ACTIVE)
    commit(_records.value + rec)
    scheduler.schedule(rec.id, durationMs)
    return Result.success(rec)
  }

  /** [by] is "manual" or "timer". On failure the pause stays ACTIVE with the error, so nothing is lost silently. */
  suspend fun resume(id: String, by: String): Result<Unit> = lock.withLock {
    val rec = _records.value.firstOrNull { it.id == id } ?: return@withLock Result.failure(IllegalArgumentException("Unknown pause"))
    if (rec.status != PauseStatus.ACTIVE) return@withLock Result.success(Unit)
    val r = router()
    if (r.id != rec.integrationId) return@withLock Result.failure(IllegalStateException("Router integration changed since the pause; restore the access on the router itself."))
    val res = r.unblock(rec.handle)
    if (res.isSuccess) {
      commit(_records.value.map { if (it.id == id) it.copy(status = PauseStatus.RESTORED, restoredAt = clock.now(), restoredBy = by, lastError = "") else it })
      scheduler.cancel(id)
    } else {
      commit(_records.value.map { if (it.id == id) it.copy(lastError = res.exceptionOrNull()?.message ?: "failed") else it })
    }
    res
  }

  /** Call at app start and from the worker: restores overdue pauses and re-arms the timers of the others. */
  suspend fun recover() {
    val now = clock.now()
    for (rec in active()) {
      if (rec.restoreAt <= now) resume(rec.id, "timer (late)") else scheduler.schedule(rec.id, rec.restoreAt - now)
    }
  }

  fun clearHistory() { commit(_records.value.filter { it.status == PauseStatus.ACTIVE }) }
}
