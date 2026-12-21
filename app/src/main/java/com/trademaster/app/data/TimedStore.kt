package com.trademaster.app.data

import android.content.Context
import com.trademaster.app.engine.TStatus
import com.trademaster.app.engine.TimedAccount
import com.trademaster.app.engine.TimedTrade
import org.json.JSONArray
import org.json.JSONObject

object TimedStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm_forex", 0)

    fun load(c: Context, uid: String): TimedAccount = try {
        val o = JSONObject(prefs(c).getString("acc_$uid", null) ?: return TimedAccount())
        val a = o.getJSONArray("t")
        TimedAccount(o.getDouble("bal"), List(a.length()) { i ->
            val t = a.getJSONObject(i)
            TimedTrade(t.getLong("id"), t.getString("p"), t.getBoolean("u"), t.getDouble("s"), t.getInt("po"), t.getDouble("e"), t.getLong("ot"), t.getInt("m"),
                TStatus.valueOf(t.getString("st")), if (t.isNull("x")) null else t.getDouble("x"), t.getDouble("pnl"), t.optLong("ea", 0L))
        })
    } catch (e: Exception) { TimedAccount() }

    fun save(c: Context, uid: String, a: TimedAccount) {
        val arr = JSONArray()
        for (t in a.trades.take(400)) arr.put(JSONObject().put("id", t.id).put("p", t.pair).put("u", t.up).put("s", t.stake).put("po", t.payoutPct).put("e", t.entry)
            .put("ot", t.openTime).put("m", t.expiryMin).put("st", t.status.name).put("x", t.exit ?: JSONObject.NULL).put("pnl", t.pnl).put("ea", t.expiryAt))
        prefs(c).edit().putString("acc_$uid", JSONObject().put("bal", a.balance).put("t", arr).toString()).apply()
    }
}
