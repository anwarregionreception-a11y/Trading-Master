package com.trademaster.app.data

import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.CandleValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class Coin(
    val symbol: String,
    val base: String,
    val price: Double,
    val changePct: Double,
    val quoteVolume: Double,
)

/** Binance public market data (no account and no key needed). */
object Binance {
    private val spotHosts = listOf("https://api.binance.com", "https://data-api.binance.vision")
    private val futuresHosts = listOf("https://fapi.binance.com")

    /** true = USDT-margined perpetual futures data, false = spot data. Every call below follows this switch. */
    @Volatile var futures: Boolean = false
        private set

    fun loadSource(c: android.content.Context) { futures = c.applicationContext.getSharedPreferences("tm", 0).getBoolean("data_futures", false) }
    fun chooseSource(c: android.content.Context, f: Boolean) { futures = f; c.applicationContext.getSharedPreferences("tm", 0).edit().putBoolean("data_futures", f).apply() }

    private fun route(path: String): String = if (!futures) path else when {
        path.startsWith("/api/v3/ticker/price") -> "/fapi/v1/ticker/price"
        else -> path.replace("/api/v3/", "/fapi/v1/")
    }

    private fun checkedCandles(candles: List<Candle>, interval: String): List<Candle> {
        val report = CandleValidation.validate(candles, interval)
        if (!report.valid) throw IOException(report.errors.joinToString("; "))
        return candles
    }

    private fun get(rawPath: String): String {
        var last: Exception? = null
        val path = route(rawPath)
        for (host in (if (futures) futuresHosts else spotHosts)) {
            try {
                val c = URL(host + path).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 15000
                if (c.responseCode in 200..299) return c.inputStream.bufferedReader().use { it.readText() }
                last = IOException("HTTP ${c.responseCode}")
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("No answer from the market server")
    }

    suspend fun candles(symbol: String, interval: String, limit: Int = 500): List<Candle> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/api/v3/klines?symbol=$symbol&interval=$interval&limit=$limit"))
        val candles = List(arr.length()) { i ->
            val k = arr.getJSONArray(i)
            Candle(k.getLong(0), k.getString(1).toDouble(), k.getString(2).toDouble(), k.getString(3).toDouble(), k.getString(4).toDouble(), k.getString(5).toDouble())
        }
        checkedCandles(candles, interval)
    }

    /** Latest prices for a few coins at once. */
    suspend fun prices(symbols: Collection<String>): Map<String, Double> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyMap()
        val q = java.net.URLEncoder.encode(JSONArray(symbols.toList()).toString(), "UTF-8")
        val arr = JSONArray(get("/api/v3/ticker/price?symbols=$q"))
        val out = HashMap<String, Double>()
        val want = symbols.toSet()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getString("symbol") !in want) continue
            o.getString("price").toDoubleOrNull()?.let { out[o.getString("symbol")] = it }
        }
        out
    }

    /** Up to [total] closed candles, oldest first, fetched page by page backwards from now. */
    suspend fun candlesPaged(symbol: String, interval: String, total: Int, progress: (Int) -> Unit = {}): List<Candle> = withContext(Dispatchers.IO) {
        var out = ArrayList<Candle>()
        var end: Long? = null
        while (out.size < total) {
            val q = "/api/v3/klines?symbol=$symbol&interval=$interval&limit=1000" + (end?.let { "&endTime=$it" } ?: "")
            val arr = JSONArray(get(q))
            if (arr.length() == 0) break
            val page = List(arr.length()) { i ->
                val k = arr.getJSONArray(i)
                Candle(k.getLong(0), k.getString(1).toDouble(), k.getString(2).toDouble(), k.getString(3).toDouble(), k.getString(4).toDouble(), k.getString(5).toDouble())
            }
            out = ArrayList(page + out)
            end = page.first().time - 1
            progress(minOf(out.size, total))
            if (arr.length() < 1000) break
        }
        checkedCandles(out.dropLast(1).takeLast(total), interval)   // the newest candle is still forming
    }

    /** Best bid and ask of every coin: symbol -> (bid, ask). */
    suspend fun bookTickers(): Map<String, Pair<Double, Double>> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/api/v3/ticker/bookTicker"))
        val out = HashMap<String, Pair<Double, Double>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val b = o.optString("bidPrice").toDoubleOrNull(); val a = o.optString("askPrice").toDoubleOrNull()
            if (b != null && a != null && b > 0 && a > 0) out[o.getString("symbol")] = b to a
        }
        out
    }

    /** Candles that opened at or after [start] (up to 1000). */
    suspend fun candlesSince(symbol: String, interval: String, start: Long): List<Candle> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/api/v3/klines?symbol=$symbol&interval=$interval&startTime=$start&limit=1000"))
        val candles = List(arr.length()) { i ->
            val k = arr.getJSONArray(i)
            Candle(k.getLong(0), k.getString(1).toDouble(), k.getString(2).toDouble(), k.getString(3).toDouble(), k.getString(4).toDouble(), k.getString(5).toDouble())
        }
        checkedCandles(candles, interval)
    }

    /** Every USDT spot pair that is trading, biggest volume first. */
    suspend fun coins(): List<Coin> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/api/v3/ticker/24hr"))
        val out = ArrayList<Coin>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val sym = o.getString("symbol")
            if (!sym.endsWith("USDT") || sym.contains("_")) continue
            val base = sym.removeSuffix("USDT")
            if (base.isEmpty() || base.endsWith("UP") || base.endsWith("DOWN") || base.endsWith("BULL") || base.endsWith("BEAR")) continue
            val price = o.optString("lastPrice", "0").toDoubleOrNull() ?: 0.0
            if (price <= 0.0) continue
            out.add(Coin(sym, base, price, o.optString("priceChangePercent", "0").toDoubleOrNull() ?: 0.0, o.optString("quoteVolume", "0").toDoubleOrNull() ?: 0.0))
        }
        out.sortedByDescending { it.quoteVolume }
    }
}

/** Live candle updates over a WebSocket. Reconnects by itself if the connection drops. */
class LiveKline(
    private val symbol: String,
    private val interval: String,
    private val onCandle: (Candle, Boolean) -> Unit,
    private val onStatus: (Boolean) -> Unit,
) {
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    @Volatile private var stopped = false
    @Volatile private var socket: WebSocket? = null
    @Volatile private var hostIndex = 0
    private val wsHosts get() = if (Binance.futures) listOf("wss://fstream.binance.com/ws") else listOf(
        "wss://stream.binance.com:443/ws",
        "wss://data-stream.binance.vision/ws",
        "wss://stream.binance.com:9443/ws",
    )

    fun start() = connect()

    fun stop() {
        stopped = true
        socket?.cancel()
        client.dispatcher.executorService.shutdown()
    }

    private fun retry() {
        onStatus(false)
        if (stopped) return
        hostIndex++
        Thread {
            try { Thread.sleep(1500) } catch (_: InterruptedException) { return@Thread }
            if (!stopped) connect()
        }.start()
    }

    private fun connect() {
        if (stopped) return
        val request = Request.Builder().url("${wsHosts[hostIndex % wsHosts.size]}/${symbol.lowercase()}@kline_$interval").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = onStatus(true)

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val k = JSONObject(text).getJSONObject("k")
                    val candle = Candle(
                        k.getLong("t"), k.getString("o").toDouble(), k.getString("h").toDouble(),
                        k.getString("l").toDouble(), k.getString("c").toDouble(), k.getString("v").toDouble(),
                    )
                    onCandle(candle, k.optBoolean("x", false))
                } catch (_: Exception) {
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = retry()
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = retry()
        })
    }
}
