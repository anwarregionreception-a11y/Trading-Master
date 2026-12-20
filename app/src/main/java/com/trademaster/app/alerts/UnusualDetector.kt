package com.trademaster.app.alerts

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * Watches every USDT coin through Binance's all-coins ticker stream.
 * "Unusual" here means: in the last ~5 minutes the traded volume was at least 5 times the normal 5-minute
 * amount AND the price moved 1% or more. Up = unusual buying, down = unusual selling.
 * This is a volume-spike rule on public data, not real order-book or wallet data.
 */
class UnusualDetector(private val onEvent: (AlertEvent) -> Unit) {
    private class Sample(val t: Long, val q: Double, val c: Double)

    private val hist = HashMap<String, java.util.ArrayDeque<Sample>>()
    private val cooldown = HashMap<String, Long>()
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    @Volatile private var stopped = false
    @Volatile private var socket: WebSocket? = null
    @Volatile private var hostIndex = 0
    private val hosts get() = if (com.trademaster.app.data.Binance.futures) listOf("wss://fstream.binance.com/ws/!miniTicker@arr") else listOf(
        "wss://stream.binance.com:443/ws/!miniTicker@arr",
        "wss://data-stream.binance.vision/ws/!miniTicker@arr",
        "wss://stream.binance.com:9443/ws/!miniTicker@arr",
    )
    private val skip = setOf("USDC", "FDUSD", "TUSD", "USDP", "DAI", "EUR", "AEUR", "BUSD", "USDE", "XUSD", "PAXG")

    fun start() = connect()

    fun stop() {
        stopped = true
        socket?.cancel()
        client.dispatcher.executorService.shutdown()
    }

    private fun retry() {
        if (stopped) return
        hostIndex++
        Thread {
            try { Thread.sleep(2000) } catch (_: InterruptedException) { return@Thread }
            if (!stopped) connect()
        }.start()
    }

    private fun connect() {
        if (stopped) return
        socket = client.newWebSocket(Request.Builder().url(hosts[hostIndex % hosts.size]).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try { handle(JSONArray(text)) } catch (_: Exception) {}
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry()
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry()
        })
    }

    private fun handle(arr: JSONArray) {
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val s = o.getString("s")
            if (!s.endsWith("USDT")) continue
            val base = s.removeSuffix("USDT")
            if (base in skip || base.endsWith("UP") || base.endsWith("DOWN") || base.endsWith("BULL") || base.endsWith("BEAR")) continue
            val c = o.getString("c").toDoubleOrNull() ?: continue
            val q = o.getString("q").toDoubleOrNull() ?: continue
            if (c <= 0.0 || q < 2_000_000.0) continue
            val d = hist.getOrPut(s) { java.util.ArrayDeque() }
            if (d.isEmpty() || now - d.peekLast()!!.t >= 10_000) d.addLast(Sample(now, q, c))
            while (d.isNotEmpty() && now - d.peekFirst()!!.t > 6 * 60_000) d.removeFirst()
            val first = d.peekFirst() ?: continue
            val ageMs = now - first.t
            if (ageMs < 4 * 60_000) continue
            if (now - (cooldown[s] ?: 0L) < 30 * 60_000) continue
            val delta = q - first.q
            val normal = q / (24 * 60 * 60_000.0 / ageMs) // volume we would expect in this time
            if (normal <= 0.0 || delta < 150_000.0) continue
            val ratio = delta / normal
            val move = (c - first.c) / first.c * 100.0
            if (ratio < 5.0 || kotlin.math.abs(move) < 1.0) continue
            cooldown[s] = now
            val buying = move > 0
            val mins = (ageMs / 60_000.0)
            val text = String.format(
                java.util.Locale.US,
                "%s/USDT price %+.2f%% in %.0f min, volume %.1fx normal (about $%s traded). Tap to open the live chart.",
                base, move, mins, ratio, human(delta),
            )
            onEvent(AlertEvent(s, if (buying) "UNUSUAL BUYING: $base" else "UNUSUAL SELLING: $base", text, if (buying) "BUY" else "SELL"))
        }
    }

    private fun human(v: Double) = when {
        v >= 1e6 -> String.format(java.util.Locale.US, "%.1fM", v / 1e6)
        else -> String.format(java.util.Locale.US, "%.0fK", v / 1e3)
    }
}
