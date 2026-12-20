package com.trademaster.app.data

import android.content.Context
import com.trademaster.app.engine.ScanSignal
import com.trademaster.app.engine.ScanStatus
import com.trademaster.app.engine.Side
import org.json.JSONArray
import org.json.JSONObject

/** Scanner signals and their results, saved on this phone per ID. */
object ScanStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm_scan", 0)

    fun load(c: Context, uid: String): List<ScanSignal> = try {
        val a = JSONArray(prefs(c).getString("sig_$uid", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            ScanSignal(
                o.getString("id"), o.getString("s"), o.getString("iv"), Side.valueOf(o.getString("sd")),
                o.getDouble("e"), o.getDouble("tp"), o.getDouble("sl"), o.getInt("cf"), o.getLong("t"), o.getLong("f"),
                o.getBoolean("fl"), ScanStatus.valueOf(o.getString("st")), o.getLong("ca"),
                o.optInt("ag", 0), o.optInt("vt", 0), o.optInt("pn", 0), o.optString("who", ""),
            )
        }
    } catch (e: Exception) { emptyList() }

    fun save(c: Context, uid: String, list: List<ScanSignal>) {
        val a = JSONArray()
        for (s in list.take(500)) a.put(
            JSONObject().put("id", s.id).put("s", s.symbol).put("iv", s.interval).put("sd", s.side.name).put("e", s.entry).put("tp", s.tp)
                .put("sl", s.sl).put("cf", s.confirm).put("t", s.time).put("f", s.found).put("fl", s.followed).put("st", s.status.name).put("ca", s.closedAt)
                .put("ag", s.agree).put("vt", s.voters).put("pn", s.panel).put("who", s.who),
        )
        prefs(c).edit().putString("sig_$uid", a.toString()).apply()
    }
}
