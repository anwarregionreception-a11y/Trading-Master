package com.wifiknowledge.app.device_control

import android.content.Context
import com.wifiknowledge.app.data.JsonFileStore
import com.wifiknowledge.app.data.toJsonArray
import org.json.JSONObject

class JsonPauseStorage(ctx: Context) : PauseStorage {
  private val s = JsonFileStore(ctx, "pauses")

  override fun load(): List<PauseRecord> {
    val a = s.read()
    return (0 until a.length()).mapNotNull {
      runCatching {
        val o = a.getJSONObject(it)
        PauseRecord(o.getString("id"), o.getString("key"), o.getString("name"), o.getString("ip"), o.getLong("start"), o.getLong("dur"),
          o.getLong("restoreAt"), o.getString("handle"), o.getString("integ"), PauseStatus.valueOf(o.getString("status")),
          o.optLong("restoredAt"), o.optString("by"), o.optString("err"))
      }.getOrNull()
    }
  }

  override fun save(list: List<PauseRecord>) = s.write(list.toJsonArray {
    JSONObject().put("id", it.id).put("key", it.deviceKey).put("name", it.deviceName).put("ip", it.ip).put("start", it.startedAt).put("dur", it.durationMs)
      .put("restoreAt", it.restoreAt).put("handle", it.handle).put("integ", it.integrationId).put("status", it.status.name)
      .put("restoredAt", it.restoredAt).put("by", it.restoredBy).put("err", it.lastError)
  })

  fun delete() = s.delete()
}
