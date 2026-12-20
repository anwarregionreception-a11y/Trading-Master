package com.trademaster.app.data

import android.content.Context
import com.trademaster.app.engine.Dir
import com.trademaster.app.engine.Market
import com.trademaster.app.engine.PaperAccount
import com.trademaster.app.engine.PaperPosition
import com.trademaster.app.engine.PaperTrade
import org.json.JSONArray
import org.json.JSONObject

/** Practice account saved on this phone, one per signed-in ID. */
object PaperStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm_paper", 0)

    private fun JSONObject.dbl(k: String): Double? = if (isNull(k) || !has(k)) null else getDouble(k)

    fun load(c: Context, uid: String): PaperAccount = try {
        val o = JSONObject(prefs(c).getString("acc_$uid", null) ?: return PaperAccount())
        val ps = o.getJSONArray("pos")
        val hs = o.getJSONArray("his")
        PaperAccount(
            o.getDouble("bal"),
            List(ps.length()) { i ->
                val p = ps.getJSONObject(i)
                PaperPosition(p.getLong("id"), p.getString("s"), Market.valueOf(p.getString("m")), Dir.valueOf(p.getString("d")), p.getInt("lev"),
                    p.getDouble("e"), p.getDouble("q"), p.getDouble("mg"), p.dbl("tp"), p.dbl("sl"), p.dbl("liq"), p.getDouble("ef"), p.getLong("ot"), p.getLong("cu"))
            },
            List(hs.length()) { i ->
                val t = hs.getJSONObject(i)
                PaperTrade(t.getString("s"), Market.valueOf(t.getString("m")), Dir.valueOf(t.getString("d")), t.getInt("lev"), t.getDouble("e"), t.getDouble("x"),
                    t.getDouble("q"), t.getDouble("mg"), t.getDouble("pnl"), t.getString("r"), t.getLong("ot"), t.getLong("ct"))
            },
        )
    } catch (e: Exception) { PaperAccount() }

    fun save(c: Context, uid: String, a: PaperAccount) {
        val ps = JSONArray()
        for (p in a.positions) ps.put(JSONObject().put("id", p.id).put("s", p.symbol).put("m", p.market.name).put("d", p.dir.name).put("lev", p.leverage)
            .put("e", p.entry).put("q", p.qty).put("mg", p.margin).put("tp", p.tp ?: JSONObject.NULL).put("sl", p.sl ?: JSONObject.NULL)
            .put("liq", p.liq ?: JSONObject.NULL).put("ef", p.entryFee).put("ot", p.openTime).put("cu", p.checkedUntil))
        val hs = JSONArray()
        for (t in a.history.take(300)) hs.put(JSONObject().put("s", t.symbol).put("m", t.market.name).put("d", t.dir.name).put("lev", t.leverage)
            .put("e", t.entry).put("x", t.exit).put("q", t.qty).put("mg", t.margin).put("pnl", t.pnl).put("r", t.reason).put("ot", t.openTime).put("ct", t.closeTime))
        prefs(c).edit().putString("acc_$uid", JSONObject().put("bal", a.balance).put("pos", ps).put("his", hs).toString()).apply()
    }
}
