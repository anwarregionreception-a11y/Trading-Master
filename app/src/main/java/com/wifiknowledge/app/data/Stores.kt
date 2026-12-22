package com.wifiknowledge.app.data

import android.content.Context
import com.wifiknowledge.app.domain.*
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.str(k: String): String? = if (has(k) && !isNull(k)) optString(k).ifEmpty { null } else null

class DeviceStore(ctx: Context) {
  private val s = JsonFileStore(ctx, "devices")

  fun load(): List<DeviceRecord> {
    val a = s.read()
    return (0 until a.length()).mapNotNull { runCatching { from(a.getJSONObject(it)) }.getOrNull() }
  }

  fun save(list: List<DeviceRecord>) = s.write(list.toJsonArray { to(it) })
  fun delete() = s.delete()

  private fun to(d: DeviceRecord) = JSONObject().put("key", d.key).put("ip", d.ip).put("mac", d.mac ?: "").put("host", d.hostname ?: "")
    .put("vendor", d.vendor ?: "").put("type", d.type.name).put("conf", d.confidence.name).put("first", d.firstSeen).put("last", d.lastSeen)
    .put("online", d.online).put("missed", d.missed).put("services", JSONArray(d.services)).put("ports", JSONArray(d.openPorts))
    .put("methods", JSONArray(d.methods)).put("resp", d.responseMs ?: -1L).put("name", d.customName ?: "").put("notes", d.notes)
    .put("trust", d.trust.name).put("gw", d.isGateway).put("self", d.isSelf).put("hist", JSONArray(d.history))

  private fun from(o: JSONObject) = DeviceRecord(
    key = o.getString("key"), ip = o.getString("ip"), mac = o.str("mac"), hostname = o.str("host"), vendor = o.str("vendor"),
    type = DeviceType.valueOf(o.getString("type")), confidence = Confidence.valueOf(o.getString("conf")),
    firstSeen = o.getLong("first"), lastSeen = o.getLong("last"), online = o.getBoolean("online"), missed = o.optInt("missed"),
    services = o.optJSONArray("services")?.strings() ?: emptyList(), openPorts = o.optJSONArray("ports")?.ints() ?: emptyList(),
    methods = o.optJSONArray("methods")?.strings() ?: emptyList(), responseMs = o.optLong("resp", -1L).takeIf { it >= 0 },
    customName = o.str("name"), notes = o.optString("notes"), trust = Trust.valueOf(o.optString("trust", "UNSET")),
    isGateway = o.optBoolean("gw"), isSelf = o.optBoolean("self"), history = o.optJSONArray("hist")?.longs() ?: emptyList(),
  )
}

class AlertStore(ctx: Context) {
  private val s = JsonFileStore(ctx, "alerts")

  fun load(): List<AlertItem> {
    val a = s.read()
    return (0 until a.length()).mapNotNull {
      runCatching {
        val o = a.getJSONObject(it)
        AlertItem(o.getString("id"), AlertType.valueOf(o.getString("type")), o.getString("title"), o.getString("msg"), o.getLong("time"), o.optBoolean("read"))
      }.getOrNull()
    }
  }

  fun save(list: List<AlertItem>) = s.write(list.toJsonArray {
    JSONObject().put("id", it.id).put("type", it.type.name).put("title", it.title).put("msg", it.message).put("time", it.time).put("read", it.read)
  })

  fun delete() = s.delete()
}

class SignalStore(ctx: Context) {
  private val s = JsonFileStore(ctx, "signal")

  fun load(): List<SignalSample> {
    val a = s.read()
    return (0 until a.length()).mapNotNull {
      runCatching { val o = a.getJSONObject(it); SignalSample(o.getLong("t"), o.getInt("r"), o.optInt("f", -1).takeIf { f -> f > 0 }) }.getOrNull()
    }
  }

  fun save(list: List<SignalSample>) = s.write(list.toJsonArray { JSONObject().put("t", it.time).put("r", it.rssiDbm).put("f", it.frequencyMhz ?: -1) })
  fun delete() = s.delete()
}

class DiagStore(ctx: Context) {
  private val s = JsonFileStore(ctx, "diagnostics")

  fun load(): List<DiagResult> {
    val a = s.read()
    return (0 until a.length()).mapNotNull {
      runCatching { val o = a.getJSONObject(it); DiagResult(o.getLong("t"), o.getString("n"), o.getBoolean("ok"), o.getString("s")) }.getOrNull()
    }
  }

  fun save(list: List<DiagResult>) = s.write(list.toJsonArray { JSONObject().put("t", it.time).put("n", it.name).put("ok", it.ok).put("s", it.summary) })
  fun delete() = s.delete()
}
