package com.wifiknowledge.services.data

import android.content.Context

/** Everything this app needs to remember once paired: who the parent is and this device's credentials. */
class ChildStore(ctx: Context) {
  private val p = ctx.getSharedPreferences("services_store", Context.MODE_PRIVATE)

  var parentIp: String? get() = p.getString("ip", null); set(v) { p.edit().putString("ip", v).apply() }
  var parentPort: Int get() = p.getInt("port", -1); set(v) { p.edit().putInt("port", v).apply() }
  var deviceId: String? get() = p.getString("id", null); set(v) { p.edit().putString("id", v).apply() }
  var secret: String? get() = p.getString("secret", null); set(v) { p.edit().putString("secret", v).apply() }
  var parentNickname: String? get() = p.getString("parentName", null); set(v) { p.edit().putString("parentName", v).apply() }
  var nickname: String
    get() = p.getString("nickname", android.os.Build.MODEL) ?: android.os.Build.MODEL
    set(v) { p.edit().putString("nickname", v).apply() }

  val isPaired: Boolean get() = deviceId != null && secret != null && parentIp != null && parentPort > 0

  fun clear() { p.edit().clear().apply() }
}
