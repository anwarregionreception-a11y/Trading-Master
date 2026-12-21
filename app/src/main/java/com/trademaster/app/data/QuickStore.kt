package com.trademaster.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A signal the user followed in the Quick Signal window, with how it ended after its expiry. */
class Followed(val code: String, val up: Boolean, val entry: Double, val time: Long, val expiryMin: Int, var status: String = "OPEN", var exit: Double? = null)

object QuickStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tm_quick", 0)

    fun load(c: Context): MutableList<Followed> = try {
        val a = JSONArray(prefs(c).getString("f", "[]"))
        MutableList(a.length()) { i -> val o = a.getJSONObject(i); Followed(o.getString("c"), o.getBoolean("u"), o.getDouble("e"), o.getLong("t"), o.getInt("m"), o.getString("s"), if (o.isNull("x")) null else o.getDouble("x")) }
    } catch (e: Exception) { mutableListOf() }

    fun save(c: Context, list: List<Followed>) {
        val a = JSONArray()
        for (f in list.takeLast(300)) a.put(JSONObject().put("c", f.code).put("u", f.up).put("e", f.entry).put("t", f.time).put("m", f.expiryMin).put("s", f.status).put("x", f.exit ?: JSONObject.NULL))
        prefs(c).edit().putString("f", a.toString()).apply()
    }
}
