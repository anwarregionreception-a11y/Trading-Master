package com.wifiknowledge.app.data

import android.content.Context
import com.wifiknowledge.app.domain.AlertType
import com.wifiknowledge.app.domain.Baseline
import org.json.JSONArray
import org.json.JSONObject

class Settings(ctx: Context) {
  private val p = ctx.getSharedPreferences("wk_settings", Context.MODE_PRIVATE)

  var consent: Boolean
    get() = p.getBoolean("consent", false)
    set(v) { p.edit().putBoolean("consent", v).apply() }

  /** Separate agreement before per-app Wi-Fi usage data (Traffic Monitor's app-level breakdown) can be viewed. */
  var trafficConsent: Boolean
    get() = p.getBoolean("traffic_consent", false)
    set(v) { p.edit().putBoolean("traffic_consent", v).apply() }

  /** 0 = automatic scanning off. Android's minimum for background work is 15 minutes. */
  var scanIntervalMin: Int
    get() = p.getInt("scan_interval", 0)
    set(v) { p.edit().putInt("scan_interval", v).apply() }

  var notifications: Boolean
    get() = p.getBoolean("notifications", true)
    set(v) { p.edit().putBoolean("notifications", v).apply() }

  var mutedTypes: Set<AlertType>
    get() = (p.getStringSet("muted", emptySet()) ?: emptySet()).mapNotNull { runCatching { AlertType.valueOf(it) }.getOrNull() }.toSet()
    set(v) { p.edit().putStringSet("muted", v.map { it.name }.toSet()).apply() }

  var theme: String
    get() = p.getString("theme", "dark") ?: "dark"
    set(v) { p.edit().putString("theme", v).apply() }

  var retentionDays: Int
    get() = p.getInt("retention", 30)
    set(v) { p.edit().putInt("retention", v).apply() }

  var routerType: String
    get() = p.getString("router_type", "none") ?: "none"
    set(v) { p.edit().putString("router_type", v).apply() }
  var routerHost: String
    get() = p.getString("router_host", "") ?: ""
    set(v) { p.edit().putString("router_host", v).apply() }
  var routerUserEnc: String
    get() = p.getString("router_user", "") ?: ""
    set(v) { p.edit().putString("router_user", v).apply() }
  var routerPassEnc: String
    get() = p.getString("router_pass", "") ?: ""
    set(v) { p.edit().putString("router_pass", v).apply() }
  var routerPin: String
    get() = p.getString("router_pin", "") ?: ""
    set(v) { p.edit().putString("router_pin", v).apply() }

  var lastSsid: String?
    get() = p.getString("last_ssid", null)
    set(v) { p.edit().putString("last_ssid", v).apply() }

  fun baseline(ssid: String): Baseline? {
    val o = try { JSONObject(p.getString("baselines", "{}") ?: "{}") } catch (_: Exception) { return null }
    val b = o.optJSONObject(ssid) ?: return null
    return Baseline(ssid, b.optString("gw").ifEmpty { null }, b.optJSONArray("dns")?.strings() ?: emptyList())
  }

  fun saveBaseline(b: Baseline) {
    val o = try { JSONObject(p.getString("baselines", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
    o.put(b.ssid, JSONObject().put("gw", b.gateway ?: "").put("dns", JSONArray(b.dns)))
    p.edit().putString("baselines", o.toString()).apply()
  }

  fun clearAll() { p.edit().clear().apply() }
}
