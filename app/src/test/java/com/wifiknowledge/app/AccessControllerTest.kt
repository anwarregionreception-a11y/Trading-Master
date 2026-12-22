package com.wifiknowledge.app

import com.wifiknowledge.app.device_control.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

private class FakeRouter(override val kind: IntegrationKind = IntegrationKind.SIMULATED, override val id: String = "fake") : RouterIntegration {
  override val displayName = "fake"
  var blocked = mutableSetOf<String>(); var failUnblock = false
  override suspend fun block(ip: String, mac: String?, label: String): Result<String> = Result.success("h-$ip").also { blocked += "h-$ip" }
  override suspend fun unblock(handle: String): Result<Unit> = if (failUnblock) Result.failure(Exception("router offline")) else { blocked -= handle; Result.success(Unit) }
}

private class MemStorage(var data: List<PauseRecord> = emptyList()) : PauseStorage {
  override fun load() = data
  override fun save(list: List<PauseRecord>) { data = list }
}

private class FakeScheduler : RestoreScheduler {
  val scheduled = mutableMapOf<String, Long>(); val cancelled = mutableListOf<String>()
  override fun schedule(id: String, delayMs: Long) { scheduled[id] = delayMs }
  override fun cancel(id: String) { cancelled += id }
}

class AccessControllerTest {
  private var now = 1_000_000L
  private val router = FakeRouter(); private val storage = MemStorage(); private val sched = FakeScheduler()
  private fun controller(r: RouterIntegration = router, st: PauseStorage = storage) = AccessController({ r }, st, sched) { now }

  @Test fun unsupportedRouterShowsMessage() = runBlocking {
    val res = controller(NoRouterIntegration()).pause("k", "TV", "10.0.0.5", null, 60_000)
    assertEquals(UNSUPPORTED_MESSAGE, res.exceptionOrNull()?.message)
  }

  @Test fun pauseSchedulesAndResumeRestores() = runBlocking {
    val c = controller()
    val rec = c.pause("k", "TV", "10.0.0.5", null, 5 * 60_000).getOrThrow()
    assertEquals(now + 300_000, rec.restoreAt); assertEquals(300_000L, sched.scheduled[rec.id]); assertTrue(router.blocked.isNotEmpty())
    assertTrue(c.pause("k", "TV", "10.0.0.5", null, 60_000).isFailure) // already paused
    assertTrue(c.resume(rec.id, "manual").isSuccess)
    assertTrue(router.blocked.isEmpty()); assertEquals(PauseStatus.RESTORED, c.records.value.single().status); assertTrue(sched.cancelled.contains(rec.id))
  }

  @Test fun failedRestoreStaysActiveAndKeepsError() = runBlocking {
    val c = controller(); val rec = c.pause("k", "TV", "10.0.0.5", null, 60_000).getOrThrow()
    router.failUnblock = true
    assertTrue(c.resume(rec.id, "timer").isFailure)
    val r = c.records.value.single(); assertEquals(PauseStatus.ACTIVE, r.status); assertEquals("router offline", r.lastError)
  }

  @Test fun recoverAfterRestart() = runBlocking {
    val first = controller(); val a = first.pause("a", "A", "10.0.0.2", null, 60_000).getOrThrow(); val b = first.pause("b", "B", "10.0.0.3", null, 600_000).getOrThrow()
    now += 120_000 // app was dead for 2 minutes
    sched.scheduled.clear()
    val second = controller(st = MemStorage(storage.data)) // new process reads persisted state
    second.recover()
    assertEquals(PauseStatus.RESTORED, second.records.value.first { it.id == a.id }.status)
    assertEquals("timer (late)", second.records.value.first { it.id == a.id }.restoredBy)
    assertEquals(PauseStatus.ACTIVE, second.records.value.first { it.id == b.id }.status)
    assertEquals(480_000L, sched.scheduled[b.id]) // remaining time re-armed
  }

  @Test fun tooShortDurationRejected() = runBlocking { assertTrue(controller().pause("k", "x", "10.0.0.9", null, 10).isFailure) }
}
