package com.trademaster.app.alerts

import android.content.Context
import com.trademaster.app.engine.Combo
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.Strategy
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/** One alert shown as a popup and (when the app is not open) as a phone notification. */
data class AlertEvent(
    val symbol: String,
    val title: String,
    val text: String,
    /** "BUY", "SELL" or null. Only used for colour. */
    val side: String?,
    val time: Long = System.currentTimeMillis(),
)

/** A coin + candle size + strategy (or MIX) the user wants to be told about. */
data class Watch(val symbol: String, val interval: String, val strategyId: Int) {
    val key get() = "$symbol|$interval|$strategyId"
}

object AlertBus {
    val events = MutableSharedFlow<AlertEvent>(extraBufferCapacity = 16)
    @Volatile var foreground = false
    val recent = CopyOnWriteArrayList<AlertEvent>()

    fun emit(e: AlertEvent) {
        recent.add(0, e)
        while (recent.size > 40) recent.removeAt(recent.size - 1)
        events.tryEmit(e)
    }
}

/** Small settings kept on the phone. */
object AlertStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm", 0)

    fun unusualOn(c: Context) = prefs(c).getBoolean("unusual_on", true)
    fun setUnusualOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("unusual_on", on).apply()

    fun scanOn(c: Context) = prefs(c).getBoolean("scan_on", false)

    fun watches(c: Context): List<Watch> = try {
        val a = JSONArray(prefs(c).getString("watch", "[]"))
        List(a.length()) { val o = a.getJSONObject(it); Watch(o.getString("s"), o.getString("i"), o.getInt("id")) }
    } catch (e: Exception) { emptyList() }

    fun setWatches(c: Context, list: List<Watch>) {
        val a = JSONArray()
        for (w in list) a.put(JSONObject().put("s", w.symbol).put("i", w.interval).put("id", w.strategyId))
        prefs(c).edit().putString("watch", a.toString()).apply()
    }

    /** Time of the signal candle we already told the user about, per watch. */
    fun lastAlerted(c: Context, key: String): Long = try {
        JSONObject(prefs(c).getString("watch_last", "{}")).optLong(key, 0L)
    } catch (e: Exception) { 0L }

    fun setLastAlerted(c: Context, key: String, t: Long) {
        val o = try { JSONObject(prefs(c).getString("watch_last", "{}")) } catch (e: Exception) { JSONObject() }
        o.put(key, t)
        prefs(c).edit().putString("watch_last", o.toString()).apply()
    }

    fun combos(c: Context): List<Combo> = try {
        val arr = JSONArray(prefs(c).getString("combos", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val ids = o.getJSONArray("ids")
            Combo(o.getInt("id"), o.getString("name"), List(ids.length()) { ids.getInt(it) }, o.getInt("need"))
        }
    } catch (e: Exception) { emptyList() }

    fun resolve(c: Context, id: Int): Strategy =
        if (id >= 1000) combos(c).firstOrNull { it.id == id } ?: Strategies.byId(1) else Strategies.byId(id)
}
