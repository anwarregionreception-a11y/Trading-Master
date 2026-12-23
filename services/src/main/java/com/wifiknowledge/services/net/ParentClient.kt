package com.wifiknowledge.services.net

import com.wifiknowledge.services.data.ChildStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException

/**
 * Talks to the Parent app's local pairing server. Plain HTTP, home Wi-Fi only (see docs/MOBILE_PROTECTION.md).
 * This only works while this phone is on the SAME Wi-Fi as the parent's phone and the Parent app's
 * Mobile Protection screen/service is open there.
 */
class ParentClient {
  private fun post(ip: String, port: Int, path: String, body: JSONObject, timeoutMs: Int = 6000): Result<JSONObject> {
    return try {
      val c = URL("http://$ip:$port$path").openConnection() as HttpURLConnection
      c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
      c.setRequestProperty("Content-Type", "application/json")
      c.outputStream.use { it.write(body.toString().toByteArray()) }
      val code = c.responseCode
      val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "{}"
      c.disconnect()
      val json = JSONObject(text)
      if (code in 200..299) Result.success(json) else Result.failure(Exception(json.optString("error", "HTTP $code")))
    } catch (e: SocketTimeoutException) { Result.failure(Exception("Parent phone did not answer. Is it on the same Wi-Fi and is Mobile Protection open?"))
    } catch (e: Exception) { Result.failure(e) }
  }

  suspend fun pairRequest(ip: String, port: Int, pairingId: String, token: String, model: String, ver: String, nickname: String): Result<String> =
    withContext(Dispatchers.IO) {
      post(ip, port, "/pair/request", JSONObject().put("pid", pairingId).put("tok", token).put("model", model).put("ver", ver).put("nickname", nickname))
        .map { it.getString("pollToken") }
    }

  suspend fun pairStatus(ip: String, port: Int, pairingId: String, pollToken: String): Result<JSONObject> = withContext(Dispatchers.IO) {
    post(ip, port, "/pair/status", JSONObject().put("pid", pairingId).put("pollToken", pollToken))
  }

  suspend fun heartbeat(store: ChildStore, battery: Int?): Result<Unit> = withContext(Dispatchers.IO) {
    val ip = store.parentIp; val port = store.parentPort; val id = store.deviceId; val secret = store.secret
    if (ip == null || port <= 0 || id == null || secret == null) return@withContext Result.failure(IllegalStateException("not paired"))
    post(ip, port, "/heartbeat", JSONObject().put("deviceId", id).put("secret", secret).put("battery", battery ?: -1)).map { }
  }

  suspend fun unpair(store: ChildStore): Result<Unit> = withContext(Dispatchers.IO) {
    val ip = store.parentIp; val port = store.parentPort; val id = store.deviceId; val secret = store.secret
    if (ip == null || port <= 0 || id == null || secret == null) return@withContext Result.success(Unit)
    post(ip, port, "/unpair", JSONObject().put("deviceId", id).put("secret", secret), 3000).map { }
  }
}
