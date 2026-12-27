package com.trademaster.app.data

import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.CandleValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class QxAsset(val label: String, val yahoo: String, val group: String)

class FxPair(val code: String, val group: String) {
    val label get() = code.substring(0, 3) + "/" + code.substring(3)
    val yahoo get() = "$code=X"
}

/**
 * Currency-pair data. IQ Option has no public data feed and its login must not be used by other apps, so prices come from
 * Yahoo Finance's public chart endpoint. It is unofficial: it can be delayed by a minute or two, can change, and does not
 * match IQ Option's own prices exactly. On weekends the real forex market is closed; IQ Option's weekend "OTC" prices are
 * made by IQ Option itself and cannot be read from anywhere else.
 */
object Forex {
    val pairs: List<FxPair> =
        listOf("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD", "NZDUSD").map { FxPair(it, "Major") } +
            listOf(
                "EURGBP", "EURJPY", "GBPJPY", "EURCHF", "EURAUD", "EURCAD", "EURNZD", "GBPCHF", "GBPAUD", "GBPCAD", "GBPNZD",
                "AUDJPY", "AUDCAD", "AUDCHF", "AUDNZD", "CADJPY", "CADCHF", "CHFJPY", "NZDJPY", "NZDCAD", "NZDCHF",
            ).map { FxPair(it, "Minor") } +
            listOf("USDZAR", "USDTRY", "USDMXN", "USDSGD", "USDHKD", "USDNOK", "USDSEK", "USDPLN", "USDTHB", "USDINR").map { FxPair(it, "Exotic") }

    /** Assets typical of binary-option brokers such as Quotex: forex, crypto, metals and oil. Real-market prices only. */
    val quotexAssets: List<QxAsset> = pairs.filter { it.group != "Exotic" }.map { QxAsset(it.label, it.yahoo, it.group) } +
        listOf("BTC" to "Bitcoin", "ETH" to "Ethereum", "LTC" to "Litecoin", "XRP" to "XRP", "DOGE" to "Dogecoin", "SOL" to "Solana", "BNB" to "BNB", "ADA" to "Cardano")
            .map { QxAsset("${it.first}/USD", "${it.first}-USD", "Crypto") } +
        listOf(QxAsset("Gold", "GC=F", "Commodity"), QxAsset("Silver", "SI=F", "Commodity"), QxAsset("Crude Oil", "CL=F", "Commodity"), QxAsset("Brent Oil", "BZ=F", "Commodity"),
            QxAsset("US 500", "^GSPC", "Index"), QxAsset("US 100", "^NDX", "Index"), QxAsset("US 30", "^DJI", "Index"), QxAsset("Germany 40", "^GDAXI", "Index"))

    /** Key stored in a trade: the 6-letter code for forex pairs, the label for everything else. */
    fun keyFor(a: QxAsset): String = if (a.yahoo.endsWith("=X")) a.label.replace("/", "") else a.label
    fun yahooFor(key: String): String = pairs.firstOrNull { it.code == key }?.yahoo ?: quotexAssets.firstOrNull { it.label == key }?.yahoo ?: key
    fun pretty(key: String): String = pairs.firstOrNull { it.code == key }?.label ?: key

    private val hosts = listOf("https://query1.finance.yahoo.com", "https://query2.finance.yahoo.com")

    private fun get(path: String): String {
        var last: Exception? = null
        for (h in hosts) {
            try {
                val c = URL(h + path).openConnection() as HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 15000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
                if (c.responseCode in 200..299) return c.inputStream.bufferedReader().use { it.readText() }
                last = IOException("HTTP ${c.responseCode}")
            } catch (e: Exception) { last = e }
        }
        throw last ?: IOException("No answer")
    }

    class Series(val candles: List<Candle>, val price: Double, val priceTime: Long = 0L)

    /** Closed candles (the forming one is removed) and the latest quote. [interval] is 1m, 5m, 15m or 1h. */
    suspend fun series(p: FxPair, interval: String): Series = seriesFor(p.yahoo, interval)

    /** Same for any Yahoo symbol (gold, oil, crypto...). */
    suspend fun seriesFor(yahoo: String, interval: String, dropForming: Boolean = true): Series = withContext(Dispatchers.IO) {
        val range = when (interval) { "1m" -> "5d"; "5m" -> "1mo"; "15m" -> "1mo"; else -> "3mo" }
        val root = JSONObject(get("/v8/finance/chart/${java.net.URLEncoder.encode(yahoo, "UTF-8")}?interval=$interval&range=$range"))
        val r = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val ts = r.optJSONArray("timestamp") ?: throw IOException("No data")
        val q = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val o = q.getJSONArray("open"); val h = q.getJSONArray("high"); val l = q.getJSONArray("low"); val c = q.getJSONArray("close")
        val out = ArrayList<Candle>()
        for (i in 0 until ts.length()) {
            if (c.isNull(i)) continue
            val cl = c.getDouble(i)
            out.add(Candle(ts.getLong(i) * 1000L, if (o.isNull(i)) cl else o.getDouble(i), if (h.isNull(i)) cl else h.getDouble(i), if (l.isNull(i)) cl else l.getDouble(i), cl, 0.0))
        }
        val price = r.getJSONObject("meta").optDouble("regularMarketPrice", out.lastOrNull()?.close ?: Double.NaN)
        val closed = (if (dropForming) out.dropLast(1) else out).takeLast(600)
        val validation = CandleValidation.validate(closed, interval)
        if (!validation.valid) throw IOException(validation.errors.joinToString("; "))
        Series(closed, price, r.getJSONObject("meta").optLong("regularMarketTime", 0L) * 1000L)
    }
}
