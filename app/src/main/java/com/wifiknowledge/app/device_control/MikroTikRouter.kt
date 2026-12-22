package com.wifiknowledge.app.device_control

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * MikroTik RouterOS v7 REST API (documented by MikroTik). Adds a firewall "drop" rule at the top of the
 * forward chain for the device's IP and removes it again on resume.
 *
 * NOT TESTED against real hardware. HTTPS is mandatory; self-signed certificates are accepted only when
 * their SHA-256 fingerprint equals the one the user confirmed in Settings.
 */
class MikroTikRouter(
  private val host: String,
  private val user: String,
  private val pass: String,
  private val pinnedSha256: String,
) : RouterIntegration {
  override val id = "mikrotik"
  override val displayName = "MikroTik RouterOS v7 (REST API)"
  override val kind = IntegrationKind.DOCUMENTED_API

  private fun open(path: String, method: String): HttpsURLConnection {
    val c = URL("https://$host/rest$path").openConnection() as HttpsURLConnection
    c.sslSocketFactory = pinnedContext(pinnedSha256).socketFactory
    c.hostnameVerifier = HostnameVerifier { _, _ -> true } // identity is proven by the pinned fingerprint
    c.requestMethod = method
    c.connectTimeout = 5000; c.readTimeout = 8000
    c.setRequestProperty("Authorization", "Basic " + Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP))
    c.setRequestProperty("Content-Type", "application/json")
    return c
  }

  override suspend fun block(ip: String, mac: String?, label: String): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      if (pinnedSha256.isEmpty()) error("Router certificate is not confirmed yet (Settings > Router).")
      val body = JSONObject().put("chain", "forward").put("src-address", ip).put("action", "drop")
        .put("place-before", "0").put("comment", "WifiKnowledge pause: ${label.take(30)}")
      val c = open("/ip/firewall/filter/add", "POST")
      c.doOutput = true
      c.outputStream.use { it.write(body.toString().toByteArray()) }
      val code = c.responseCode
      val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
      c.disconnect()
      if (code !in 200..299) error("Router answered HTTP $code")
      JSONObject(text).getString("ret")
    }
  }

  override suspend fun unblock(handle: String): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val c = open("/ip/firewall/filter/${handle}", "DELETE")
      val code = c.responseCode
      c.disconnect()
      if (code !in 200..299 && code != 404) error("Router answered HTTP $code") // 404 = rule already gone
    }
  }

  /** Reads the router identity: proves host, login and fingerprint work. */
  suspend fun test(): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      if (pinnedSha256.isEmpty()) error("Fetch and confirm the certificate fingerprint first.")
      val c = open("/system/identity", "GET")
      val code = c.responseCode
      val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
      c.disconnect()
      if (code == 401) error("Login rejected (HTTP 401)")
      if (code !in 200..299) error("Router answered HTTP $code")
      JSONObject(text).optString("name", "router")
    }
  }

  companion object {
    fun sha256(cert: X509Certificate): String =
      MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

    private fun pinnedContext(pin: String): SSLContext {
      val tm = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
          if (pin.isEmpty() || !sha256(chain[0]).equals(pin, true)) throw java.security.cert.CertificateException("Certificate does not match the confirmed fingerprint")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
      }
      return SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), SecureRandom()) }
    }

    /** Reads the router's certificate fingerprint WITHOUT sending credentials, so the user can confirm it. */
    suspend fun fetchFingerprint(host: String): Result<String> = withContext(Dispatchers.IO) {
      runCatching {
        var fp: String? = null
        val tm = object : X509TrustManager {
          override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
          override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) { fp = sha256(chain[0]) }
          override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), SecureRandom()) }
        ctx.socketFactory.createSocket(host, 443).use { s -> (s as javax.net.ssl.SSLSocket).startHandshake() }
        fp ?: error("No certificate received")
      }
    }
  }
}
