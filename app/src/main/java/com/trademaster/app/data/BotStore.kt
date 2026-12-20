package com.trademaster.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class BotOutcome { OPEN, TP, SL, WIN_AT_EXPIRY, LOSS_AT_EXPIRY }

/** One signal the bot gave (never WAIT) and what the market actually did afterwards. */
data class BotRecord(
    val id: String, val symbol: String, val buy: Boolean, val derivatives: Boolean, val horizonMin: Int,
    val entry: Double, val sl: Double, val tp1: Double, val costPct: Double,
    val generatedAt: Long, val expiresAt: Long, val regime: String, val confidence: String, val tfs: String,
    val outcome: BotOutcome = BotOutcome.OPEN, val closePrice: Double = 0.0,
)

object BotStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm_bot", 0)

    fun history(c: Context, uid: String): List<BotRecord> = try {
        val a = JSONArray(prefs(c).getString("h_$uid", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            BotRecord(o.getString("id"), o.getString("s"), o.getBoolean("b"), o.getBoolean("d"), o.getInt("h"), o.getDouble("e"), o.getDouble("sl"), o.getDouble("tp"),
                o.getDouble("c"), o.getLong("g"), o.getLong("x"), o.getString("r"), o.getString("cf"), o.getString("tf"), BotOutcome.valueOf(o.getString("o")), o.getDouble("cp"))
        }
    } catch (e: Exception) { emptyList() }

    fun saveHistory(c: Context, uid: String, list: List<BotRecord>) {
        val a = JSONArray()
        for (r in list.take(500)) a.put(JSONObject().put("id", r.id).put("s", r.symbol).put("b", r.buy).put("d", r.derivatives).put("h", r.horizonMin)
            .put("e", r.entry).put("sl", r.sl).put("tp", r.tp1).put("c", r.costPct).put("g", r.generatedAt).put("x", r.expiresAt)
            .put("r", r.regime).put("cf", r.confidence).put("tf", r.tfs).put("o", r.outcome.name).put("cp", r.closePrice))
        prefs(c).edit().putString("h_$uid", a.toString()).apply()
    }

    fun list(c: Context, key: String): List<String> =
        (prefs(c).getString(key, "") ?: "").split(",").filter { it.isNotBlank() }

    fun saveList(c: Context, key: String, v: List<String>) { prefs(c).edit().putString(key, v.joinToString(",")).apply() }

    fun int(c: Context, key: String, def: Int) = prefs(c).getInt(key, def)
    fun saveInt(c: Context, key: String, v: Int) { prefs(c).edit().putInt(key, v).apply() }
    fun bool(c: Context, key: String, def: Boolean) = prefs(c).getBoolean(key, def)
    fun saveBool(c: Context, key: String, v: Boolean) { prefs(c).edit().putBoolean(key, v).apply() }
}
