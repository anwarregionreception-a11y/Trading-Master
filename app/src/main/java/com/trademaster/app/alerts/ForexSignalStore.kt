package com.trademaster.app.alerts

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class FollowedForexSignal(
    val id: String,
    val pair: String,
    val up: Boolean,
    val interval: String,
    val entry: Double,
    val sl: Double,
    val tp1: Double,
    val tp2: Double,
    val foundAt: Long,
    val watchTp1: Boolean,
    val watchTp2: Boolean,
    val watchSl: Boolean,
    val status: String = "ACTIVE",
    val resultAt: Long = 0L,
    val resultPrice: Double = Double.NaN,
)

object ForexSignalStore {
    private const val PREF = "tm_forex_signal_tracker"
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun autoEnabled(c: Context) = prefs(c).getBoolean("auto_enabled", false)
    fun setAutoEnabled(c: Context, enabled: Boolean) { prefs(c).edit().putBoolean("auto_enabled", enabled).apply() }
    fun lastAutoKey(c: Context, key: String) = prefs(c).getString("auto_$key", null)
    fun markAutoKey(c: Context, key: String) { prefs(c).edit().putString("auto_$key", "1").apply() }

    private fun decode(o: JSONObject) = FollowedForexSignal(
        o.optString("id"), o.optString("pair"), o.optBoolean("up"), o.optString("interval"),
        o.optDouble("entry"), o.optDouble("sl"), o.optDouble("tp1"), o.optDouble("tp2"),
        o.optLong("foundAt"), o.optBoolean("watchTp1"), o.optBoolean("watchTp2"), o.optBoolean("watchSl"),
        o.optString("status", "ACTIVE"), o.optLong("resultAt"), o.optDouble("resultPrice", Double.NaN),
    )
    private fun encode(s: FollowedForexSignal) = JSONObject().apply {
        put("id", s.id); put("pair", s.pair); put("up", s.up); put("interval", s.interval)
        put("entry", s.entry); put("sl", s.sl); put("tp1", s.tp1); put("tp2", s.tp2)
        put("foundAt", s.foundAt); put("watchTp1", s.watchTp1); put("watchTp2", s.watchTp2); put("watchSl", s.watchSl)
        put("status", s.status); put("resultAt", s.resultAt)
        if (s.resultPrice.isFinite()) put("resultPrice", s.resultPrice)
    }
    @Synchronized fun all(c: Context): List<FollowedForexSignal> {
        val a = try { JSONArray(prefs(c).getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i -> try { decode(a.getJSONObject(i)) } catch (_: Exception) { null } }
            .sortedByDescending { if (it.status == "ACTIVE") Long.MAX_VALUE else it.resultAt }
    }
    fun active(c: Context) = all(c).filter { it.status == "ACTIVE" }
    fun records(c: Context) = all(c).filter { it.status != "ACTIVE" }
    @Synchronized fun add(c: Context, s: FollowedForexSignal): Boolean {
        val old = all(c)
        if (old.any { it.id == s.id }) return false
        save(c, old + s); return true
    }
    @Synchronized fun finish(c: Context, id: String, status: String, price: Double, at: Long) {
        save(c, all(c).map { if (it.id == id && it.status == "ACTIVE") it.copy(status = status, resultAt = at, resultPrice = price) else it })
    }
    @Synchronized private fun save(c: Context, items: List<FollowedForexSignal>) {
        val a = JSONArray(); items.forEach { a.put(encode(it)) }
        prefs(c).edit().putString("items", a.toString()).apply()
    }
}
