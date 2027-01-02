package com.trademaster.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class FuturesContract(val symbol: String, val base: String, val quoteVolume: Double, val lastPrice: Double)
data class FuturesCandle(val openTime: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)
data class FuturesMarketFacts(val markPrice: Double, val fundingRate: Double, val openInterest: Double, val bid: Double, val ask: Double)

object FuturesApi {
    private const val HOST = "https://fapi.binance.com"
    @Volatile private var exchangeCache: Pair<Long, List<FuturesContract>>? = null

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        var last: Exception? = null
        repeat(3) { attempt ->
            var c: HttpURLConnection? = null
            try {
                c = (URL(HOST + path).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 15000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "TradingMaster-Android")
                }
                val code = c.responseCode
                if (code in 200..299) return@withContext c.inputStream.bufferedReader().use { it.readText() }
                if (code == 429 || code == 418) throw IOException("Binance rate limit (HTTP $code). Wait before scanning again.")
                throw IOException("Binance returned HTTP $code")
            } catch (e: Exception) {
                last = e
                if (attempt < 2) kotlinx.coroutines.delay((attempt + 1) * 1200L)
            } finally { c?.disconnect() }
        }
        throw last ?: IOException("Binance market data unavailable")
    }

    suspend fun contracts(force: Boolean = false): List<FuturesContract> {
        val cached = exchangeCache
        if (!force && cached != null && System.currentTimeMillis() - cached.first < TimeUnit.HOURS.toMillis(6)) return cached.second
        val info = JSONObject(get("/fapi/v1/exchangeInfo"))
        val eligible = HashSet<String>()
        val symbols = info.getJSONArray("symbols")
        for (i in 0 until symbols.length()) {
            val s = symbols.getJSONObject(i)
            if (s.optString("status") == "TRADING" &&
                s.optString("contractType") == "PERPETUAL" &&
                s.optString("quoteAsset") == "USDT") eligible.add(s.optString("symbol"))
        }
        val tickers = JSONArray(get("/fapi/v1/ticker/24hr"))
        val out = ArrayList<FuturesContract>()
        for (i in 0 until tickers.length()) {
            val t = tickers.getJSONObject(i)
            val symbol = t.optString("symbol")
            if (symbol !in eligible) continue
            val price = t.optString("lastPrice").toDoubleOrNull() ?: 0.0
            val volume = t.optString("quoteVolume").toDoubleOrNull() ?: 0.0
            if (price > 0.0) out.add(FuturesContract(symbol, symbol.removeSuffix("USDT"), volume, price))
        }
        val result = out.sortedByDescending { it.quoteVolume }
        exchangeCache = System.currentTimeMillis() to result
        return result
    }

    suspend fun candles(symbol: String, interval: String, limit: Int = 240): List<FuturesCandle> {
        val arr = JSONArray(get("/fapi/v1/klines?symbol=$symbol&interval=$interval&limit=$limit"))
        val all = List(arr.length()) { i ->
            val k = arr.getJSONArray(i)
            FuturesCandle(k.getLong(0), k.getString(1).toDouble(), k.getString(2).toDouble(),
                k.getString(3).toDouble(), k.getString(4).toDouble(), k.getString(5).toDouble())
        }
        // Binance includes the currently-forming last candle. It must never trigger a signal.
        return all.dropLast(1)
    }

    suspend fun facts(symbol: String): FuturesMarketFacts {
        val premium = JSONObject(get("/fapi/v1/premiumIndex?symbol=$symbol"))
        val oi = JSONObject(get("/fapi/v1/openInterest?symbol=$symbol"))
        val book = JSONObject(get("/fapi/v1/ticker/bookTicker?symbol=$symbol"))
        return FuturesMarketFacts(
            premium.optString("markPrice").toDoubleOrNull() ?: 0.0,
            premium.optString("lastFundingRate").toDoubleOrNull() ?: 0.0,
            oi.optString("openInterest").toDoubleOrNull() ?: 0.0,
            book.optString("bidPrice").toDoubleOrNull() ?: 0.0,
            book.optString("askPrice").toDoubleOrNull() ?: 0.0,
        )
    }

    suspend fun scanUniverse(
        contracts: List<FuturesContract>,
        onProgress: (Int, Int) -> Unit,
        analyze: suspend (FuturesContract) -> Unit,
    ) = coroutineScope {
        val semaphore = Semaphore(4)
        var completed = 0
        contracts.map { contract ->
            async {
                semaphore.withPermit {
                    try { analyze(contract) } finally {
                        synchronized(this@FuturesApi) { completed += 1; onProgress(completed, contracts.size) }
                    }
                }
            }
        }.awaitAll()
    }
}
