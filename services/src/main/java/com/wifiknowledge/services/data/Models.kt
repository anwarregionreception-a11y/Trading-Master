package com.wifiknowledge.services.data

data class PairingQr(val ip: String, val port: Int, val pairingId: String, val token: String, val code: String, val parentNickname: String)

enum class LinkState { NOT_PAIRED, PAIRING, PAIRED }

object PairingQrCodec {
  fun parse(raw: String): PairingQr? = try {
    val o = org.json.JSONObject(raw)
    PairingQr(o.getString("ip"), o.getInt("port"), o.getString("pid"), o.getString("tok"), o.getString("code"), o.optString("parent", "Parent"))
  } catch (_: Exception) { null }
}
