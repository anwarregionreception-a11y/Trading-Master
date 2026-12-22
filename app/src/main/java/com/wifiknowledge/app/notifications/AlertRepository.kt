package com.wifiknowledge.app.notifications

import android.content.Context
import com.wifiknowledge.app.data.AlertStore
import com.wifiknowledge.app.data.Settings
import com.wifiknowledge.app.domain.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

class AlertRepository(private val ctx: Context, private val settings: Settings) {
  private val store = AlertStore(ctx)
  private val _alerts = MutableStateFlow(store.load())
  val alerts: StateFlow<List<AlertItem>> = _alerts

  @Synchronized
  fun add(d: AlertDraft, now: Long = System.currentTimeMillis()): AlertItem? {
    if (_alerts.value.any { it.type == d.type && it.message == d.message && now - it.time < 10 * 60_000 }) return null
    val item = AlertItem(UUID.randomUUID().toString(), d.type, d.title, d.message, now, false)
    _alerts.value = (listOf(item) + _alerts.value).take(500)
    store.save(_alerts.value)
    if (settings.notifications && d.type !in settings.mutedTypes) Notifier.show(ctx, item)
    return item
  }

  @Synchronized fun markAllRead() { _alerts.value = _alerts.value.map { it.copy(read = true) }; store.save(_alerts.value) }
  @Synchronized fun clear() { _alerts.value = emptyList(); store.delete() }

  @Synchronized fun prune(days: Int, now: Long = System.currentTimeMillis()) {
    val cut = now - days * 86_400_000L
    val kept = _alerts.value.filter { it.time >= cut }
    if (kept.size != _alerts.value.size) { _alerts.value = kept; store.save(kept) }
  }

  fun hasRecent(type: AlertType, withinMs: Long, now: Long = System.currentTimeMillis()) =
    _alerts.value.any { it.type == type && now - it.time <= withinMs }
}
