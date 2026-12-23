package com.wifiknowledge.app.mobile_protection

import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * A minimal HTTP/1.1 server, hand-written with plain sockets (no framework). It only understands a
 * handful of fixed JSON endpoints used by the Services (child) app over the home Wi-Fi. It is not
 * encrypted (plain HTTP): do not use this over a public or untrusted network.
 */
class LocalPairingServer(private val repo: PairingRepository) {
  private var serverSocket: ServerSocket? = null
  private var job: Job? = null
  var boundPort: Int = -1; private set

  fun start(scope: CoroutineScope, preferredPort: Int = PortRange.DEFAULT) {
    if (job?.isActive == true) return
    job = scope.launch(Dispatchers.IO) {
      val ss = try { ServerSocket(preferredPort) } catch (_: Exception) { ServerSocket(0) }
      ss.reuseAddress = true
      serverSocket = ss
      boundPort = ss.localPort
      while (isActive) {
        val client = try { ss.accept() } catch (_: Exception) { break }
        launch(Dispatchers.IO) { handle(client) }
      }
    }
  }

  fun stop() {
    job?.cancel()
    try { serverSocket?.close() } catch (_: Exception) {}
    serverSocket = null; boundPort = -1
  }

  private fun handle(socket: Socket) {
    socket.use {
      try {
        it.soTimeout = 5000
        val reader = BufferedReader(InputStreamReader(it.getInputStream()))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0]; val path = parts[1]
        var contentLength = 0
        while (true) {
          val line = reader.readLine() ?: break
          if (line.isEmpty()) break
          if (line.startsWith("Content-Length:", true)) contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
        }
        val body = if (contentLength > 0) { val buf = CharArray(contentLength); reader.read(buf, 0, contentLength); String(buf) } else ""
        val remoteIp = it.inetAddress?.hostAddress
        val (code, json) = route(method, path, body, remoteIp)
        respond(it.getOutputStream(), code, json)
      } catch (_: SocketTimeoutException) {
      } catch (_: Exception) {}
    }
  }

  private fun route(method: String, path: String, body: String, remoteIp: String?): Pair<Int, String> {
    if (method != "POST") return 405 to err("Method not allowed")
    return try {
      val b = if (body.isNotBlank()) JSONObject(body) else JSONObject()
      when (path) {
        "/pair/request" -> {
          val r = repo.onPairRequest(b.getString("pid"), b.getString("tok"), b.optString("model", "Unknown device"),
            b.optString("ver", "Unknown"), b.optString("nickname", "Child device"))
          r.fold({ 200 to JSONObject().put("ok", true).put("pollToken", it).toString() }, { 400 to err(it.message ?: "rejected") })
        }
        "/pair/status" -> {
          val p = repo.pollStatus(b.getString("pid"), b.getString("pollToken")) ?: return 404 to err("not found")
          val o = JSONObject().put("state", p.state.name)
          if (p.state == PendingState.APPROVED) o.put("deviceId", p.issuedDeviceId).put("secret", p.issuedSecret)
          200 to o.toString()
        }
        "/heartbeat" -> {
          val ok = repo.onHeartbeat(b.getString("deviceId"), b.getString("secret"), b.optInt("battery", -1).takeIf { it >= 0 }, remoteIp)
          if (ok) 200 to JSONObject().put("ok", true).toString() else 401 to err("unlinked")
        }
        "/unpair" -> { repo.onUnpairRequest(b.getString("deviceId"), b.getString("secret")); 200 to JSONObject().put("ok", true).toString() }
        else -> 404 to err("unknown endpoint")
      }
    } catch (e: Exception) { 400 to err(e.message ?: "bad request") }
  }

  private fun err(msg: String) = JSONObject().put("ok", false).put("error", msg).toString()

  private fun respond(out: OutputStream, code: Int, json: String) {
    val status = if (code == 200) "200 OK" else if (code == 400) "400 Bad Request" else if (code == 401) "401 Unauthorized" else if (code == 404) "404 Not Found" else "405 Method Not Allowed"
    val bytes = json.toByteArray(Charsets.UTF_8)
    out.write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
    out.write(bytes); out.flush()
  }
}
