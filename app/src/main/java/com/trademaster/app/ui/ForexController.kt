package com.trademaster.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Forex
import com.trademaster.app.data.FxPair
import com.trademaster.app.data.TimedStore
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.Consensus
import com.trademaster.app.engine.Side
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.TStatus
import com.trademaster.app.engine.Timed
import com.trademaster.app.engine.TimedAccount
import com.trademaster.app.engine.TimedTrade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class FxSignal(val pair: String, val up: Boolean, val agree: Int, val voters: Int, val price: Double, val interval: String, val found: Long, val stopLoss: Double, val takeProfit1: Double, val takeProfit2: Double) {
    /** Live strategy agreement only; this is not a calibrated win probability. */
    val consensusPct: Int get() = (agree * 100.0 / voters.coerceAtLeast(1)).toInt()
}

/** Forex section: pair data, strategy-consensus signals for UP / DOWN, and practice time-based trades. */
class ForexController(private val ctx: Context, private val scope: CoroutineScope, private val uid: () -> String) {
    var pair by mutableStateOf("EURUSD"); private set
    var interval by mutableStateOf("1m"); private set
    var price by mutableStateOf(Double.NaN); private set
    var tradePrices by mutableStateOf<Map<String, Double>>(emptyMap()); private set
    var dataNote by mutableStateOf(""); private set
    var account by mutableStateOf(TimedAccount()); private set
    var signals by mutableStateOf<List<FxSignal>>(emptyList()); private set
    var scanning by mutableStateOf(false); private set
    var scanStatus by mutableStateOf(""); private set
    var minAgree by mutableIntStateOf(70); private set
    var payout by mutableIntStateOf(85); private set
    private var loaded = false
    private var job: Job? = null

    fun load() {
        if (loaded) return
        loaded = true
        account = TimedStore.load(ctx, uid())
        refreshQuote()
    }

    fun reset() { job?.cancel(); loaded = false; account = TimedAccount(); signals = emptyList(); tradePrices = emptyMap(); scanning = false }

    fun choosePair(p: String) { pair = p; price = Double.NaN; refreshQuote() }
    fun chooseInterval(i: String) { interval = i }
    fun chooseAgree(v: Int) { minAgree = v }
    fun choosePayout(v: Int) { payout = v.coerceIn(50, 95) }

    private fun fx(code: String) = Forex.pairs.first { it.code == code }

    fun refreshQuote() {
        val p = fx(pair)
        scope.launch {
            try {
                val s = Forex.series(p, "1m")
                price = s.price
                val last = s.candles.lastOrNull()
                val age = if (last == null) Long.MAX_VALUE else System.currentTimeMillis() - last.time
                dataNote = if (age > 10 * 60_000L) "Market looks closed. Last candle is ${age / 60_000} minutes old. Weekend OTC prices cannot be read here."
                else "Data from Yahoo Finance. It can be 1 to 2 minutes behind and differs from broker prices."
            } catch (e: CancellationException) { throw e } catch (e: Exception) { dataNote = "Could not load the price. Check internet and try again." }
        }
    }

    /** Refreshes each distinct pair that currently has an open practice trade. */
    fun refreshOpenTradePrices() {
        val pairs = account.trades.filter { it.status == TStatus.OPEN }.map { it.pair }.distinct()
        if (pairs.isEmpty()) return
        scope.launch {
            val latest = coroutineScope {
                pairs.map { code -> async(Dispatchers.IO) {
                    val p = Forex.pairs.firstOrNull { it.code == code } ?: return@async code to null
                    try { code to Forex.series(p, "1m").price } catch (e: CancellationException) { throw e } catch (_: Exception) { code to null }
                } }.awaitAll()
            }
            val fresh = latest.mapNotNull { (code, value) -> value?.takeIf { it.isFinite() }?.let { code to it } }.toMap()
            if (fresh.isNotEmpty()) tradePrices = tradePrices + fresh
        }
    }
    /** Opens a practice trade at the latest price. */
    fun trade(up: Boolean, stake: Double, expiryMin: Int): String? {
        if (price.isNaN()) return "Price is not loaded yet."
        val t = TimedTrade(System.currentTimeMillis(), pair, up, stake, payout, price, System.currentTimeMillis(), expiryMin)
        val a = Timed.open(account, t) ?: return "Stake must be above 0 and not more than your balance."
        account = a; TimedStore.save(ctx, uid(), a)
        return null
    }

    // ---- practice terminal (IQ Option style screen) ----
    var tAsset by mutableStateOf(Forex.quotexAssets.first()); private set
    var tTf by mutableStateOf("1m"); private set
    var tCandles by mutableStateOf<List<Candle>>(emptyList()); private set
    var tPrice by mutableStateOf(Double.NaN); private set
    var tUpdated by mutableStateOf(0L); private set
    var tError by mutableStateOf<String?>(null); private set
    var tPriceTime by mutableStateOf(0L); private set
    /** Chart look and tools, kept here so they survive turning the phone. */
    var cType by mutableIntStateOf(0)
    var cHeikin by mutableStateOf(false)
    var cInd by mutableStateOf(setOf<String>())
    var cStrategy by mutableStateOf<Int?>(null)
    fun toggleInd(n: String) { cInd = if (n in cInd) cInd - n else cInd + n }
    private var tBusy = false

    fun chooseTAsset(a: com.trademaster.app.data.QxAsset) { tAsset = a; tCandles = emptyList(); tPrice = Double.NaN; pollTerminal() }
    fun chooseTTf(tf: String) { tTf = tf; tCandles = emptyList(); pollTerminal() }
    fun openTerminalAsset(a: com.trademaster.app.data.QxAsset, tf: String) { tAsset = a; tTf = tf; tCandles = emptyList(); tPrice = Double.NaN; pollTerminal() }

    /** Reloads the chart including the forming candle, then settles trades of this asset whose time is up at the latest price. */
    fun pollTerminal() {
        if (tBusy) return
        tBusy = true
        val a = tAsset; val tf = tTf
        scope.launch {
            try {
                val s = Forex.seriesFor(a.yahoo, tf, dropForming = false)
                if (a == tAsset && tf == tTf) {
                    tCandles = s.candles.takeLast(420); tPrice = s.price; tPriceTime = s.priceTime; tUpdated = System.currentTimeMillis(); tError = null
                    val key = Forex.keyFor(a)
                    for (t in account.trades.filter { it.status == TStatus.OPEN && it.pair == key && System.currentTimeMillis() >= it.expiryTime }) {
                        account = Timed.settle(account, t.id, s.price)
                        TimedStore.save(ctx, uid(), account)
                    }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { tError = "Could not load the chart. Check internet." }
            tBusy = false
        }
    }

    /** Opens a practice trade on the terminal asset at the latest price. */
    fun terminalTrade(up: Boolean, stake: Double, expiryMin: Int): String? {
        if (tPrice.isNaN()) return "Price is not loaded yet."
        if (System.currentTimeMillis() - tUpdated > 30_000L) return "The price is older than 30 seconds. Wait for the next update."
        val now = System.currentTimeMillis()
        val t = TimedTrade(now, Forex.keyFor(tAsset), up, stake, payout, tPrice, now, expiryMin, expiryAt = expiryAt(now, expiryMin))
        val a = Timed.open(account, t) ?: return "Stake must be above 0 and not more than your balance."
        account = a; TimedStore.save(ctx, uid(), a)
        return null
    }

    /** Like IQ Option: the trade ends on a whole clock minute, at least [m] minutes from now. */
    fun expiryAt(now: Long, m: Int): Long = ((now + m * 60_000L + 59_999L) / 60_000L) * 60_000L

    /** Settles trades whose expiry has passed, using the closing price of the 1m candle that ends at expiry. */
    fun tick() {
        val now = System.currentTimeMillis()
        val due = account.trades.filter { it.status == TStatus.OPEN && now > it.expiryTime + 75_000L }
        if (due.isEmpty()) return
        scope.launch {
            for (t in due) {
                try {
                    val s = Forex.seriesFor(Forex.yahooFor(t.pair), "1m")
                    val want = t.expiryTime - 60_000L
                    val c = s.candles.firstOrNull { it.time == want } ?: s.candles.filter { it.time <= want }.lastOrNull()
                    if (c == null) continue
                    // a trade that is too old for the data window is closed at the nearest candle we have
                    account = Timed.settle(account, t.id, c.close)
                    TimedStore.save(ctx, uid(), account)
                } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
        }
    }


    /**
     * Trend-Momentum-Pullback (TMP) score for Day Trader.
     * Uses closed-candle EMA structure, RSI, MACD histogram, recent range and candle body.
     * Score is a technical setup-strength score, never a probability of profit.
     */
    private fun tmpSetup(candles: List<Candle>): Pair<Boolean, Int>? {
        if (candles.size < 120) return null
        val closes = candles.map { it.close }
        fun ema(values: List<Double>, period: Int): List<Double> {
            val alpha = 2.0 / (period + 1.0)
            val out = ArrayList<Double>(values.size)
            var e = values.first()
            for (v in values) { e += alpha * (v - e); out.add(e) }
            return out
        }
        val e20 = ema(closes, 20)
        val e50 = ema(closes, 50)
        val e100 = ema(closes, 100)
        val fast = ema(closes, 12)
        val slow = ema(closes, 26)
        val macdLine = closes.indices.map { fast[it] - slow[it] }
        val macdSignal = ema(macdLine, 9)
        val n = candles.lastIndex
        var gains = 0.0; var losses = 0.0
        for (i in (n - 13)..n) {
            val change = closes[i] - closes[i - 1]
            if (change > 0) gains += change else losses -= change
        }
        val avgGain = gains / 14.0
        val avgLoss = losses / 14.0
        val rsi = if (avgLoss <= 1e-12) 100.0 else 100.0 - (100.0 / (1.0 + avgGain / avgLoss))
        var bull = 0.0
        var bear = 0.0
        val close = closes[n]
        if (close > e20[n] && e20[n] > e50[n]) bull += 20.0
        if (close < e20[n] && e20[n] < e50[n]) bear += 20.0
        if (e50[n] > e100[n] && e50[n] > e50[n - 5]) bull += 15.0
        if (e50[n] < e100[n] && e50[n] < e50[n - 5]) bear += 15.0
        if (rsi in 52.0..68.0) bull += 15.0
        if (rsi in 32.0..48.0) bear += 15.0
        if (macdLine[n] > macdSignal[n] && macdLine[n] > macdLine[n - 1]) bull += 15.0
        if (macdLine[n] < macdSignal[n] && macdLine[n] < macdLine[n - 1]) bear += 15.0
        val prior = candles.subList(n - 20, n)
        val priorHigh = prior.maxOf { it.high }
        val priorLow = prior.minOf { it.low }
        if (close > priorHigh) bull += 20.0
        else if (close < priorLow) bear += 20.0
        else {
            val mid = (priorHigh + priorLow) / 2.0
            if (close > mid) bull += 8.0 else if (close < mid) bear += 8.0
        }
        val last = candles[n]
        val range = (last.high - last.low).coerceAtLeast(1e-12)
        val bodyRatio = kotlin.math.abs(last.close - last.open) / range
        if (last.close > last.open && bodyRatio >= 0.45) bull += 10.0
        if (last.close < last.open && bodyRatio >= 0.45) bear += 10.0
        // Always rank a valid, fresh pair, including weak/neutral setups.
        // Direction in a tie follows the short-term price slope; score 1 means very weak.
        val buy = when {
            bull > bear -> true
            bear > bull -> false
            closes[n] >= closes[n - 5] -> true
            else -> false
        }
        val score = kotlin.math.abs(bull - bear).toInt().coerceIn(1, 100)
        return buy to score
    }

    private fun atrFor(candles: List<Candle>): Double {
        val start = (candles.size - 14).coerceAtLeast(1)
        val ranges = (start until candles.size).map { i ->
            val c = candles[i]; val prev = candles[i - 1].close
            maxOf(c.high - c.low, kotlin.math.abs(c.high - prev), kotlin.math.abs(c.low - prev))
        }
        return ranges.average().takeIf { it.isFinite() && it > 0.0 } ?: candles.last().close * 0.001
    }

    fun scanNow(group: Set<String>) {
        if (scanning) return
        scanning = true; scanStatus = "Reading pairs..."
        job = scope.launch {
            try {
                val list = Forex.pairs.filter { it.group in group }
                val gate = Semaphore(4)
                val panel = Strategies.all
                val step = when (interval) { "1m" -> 60_000L; "5m" -> 300_000L; "15m" -> 900_000L; "30m" -> 1_800_000L; "1h" -> 3_600_000L; else -> 14_400_000L }
                var found = 0; var closedMarkets = 0; var checked = 0
                val out = ArrayList<FxSignal>()
                coroutineScope {
                    val jobs = list.map { p -> async(Dispatchers.IO) { p to gate.withPermit { try { if (interval == "4h") { val h = Forex.series(p, "1h"); val bars = h.candles.groupBy { it.time / 14_400_000L }.values.mapNotNull { g -> val xs = g.sortedBy { it.time }; if (xs.size < 4) null else Candle(xs.first().time, xs.first().open, xs.maxOf { it.high }, xs.minOf { it.low }, xs.last().close, xs.sumOf { it.volume }) }.sortedBy { it.time }; Forex.Series(bars.takeLast(600), h.price, h.priceTime) } else Forex.series(p, interval) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } } }
                    for ((i, j) in jobs.withIndex()) {
                        val (p, s) = j.await()
                        checked++
                        scanStatus = "Analyzing ${panel.size} strategies for ${p.label} (${checked}/${list.size})"
                        if (s == null || s.candles.size < 130) continue
                        if (System.currentTimeMillis() - s.candles.last().time > 3 * step + 600_000L) { closedMarkets++; continue }
                        val buyAndScore = (if (interval in setOf("30m", "1h", "4h")) {
                            withContext(Dispatchers.Default) { tmpSetup(s.candles) }
                        } else {
                            val v = withContext(Dispatchers.Default) { Consensus.vote(s.candles, panel) } ?: continue
                            val side = Consensus.decide(v, minAgree, Consensus.minVoters(panel.size)) ?: continue
                            (side == Side.BUY) to ((if (side == Side.BUY) v.buy else v.sell) * 100 / v.voters.coerceAtLeast(1))
                        }) ?: continue
                        val buy = buyAndScore.first
                        val score = buyAndScore.second.coerceIn(1, 100)
                        val entry = s.price.takeIf { it.isFinite() && it > 0.0 } ?: s.candles.last().close
                        val atr = withContext(Dispatchers.Default) { atrFor(s.candles) }
                        val risk = (atr * 1.5).coerceAtLeast(entry * 0.0005)
                        val reward1 = risk * 2.0; val reward2 = risk * 3.0
                        out.add(FxSignal(p.code, buy, score, 100, entry, interval, System.currentTimeMillis(),
                            if (buy) entry - risk else entry + risk,
                            if (buy) entry + reward1 else entry - reward1,
                            if (buy) entry + reward2 else entry - reward2))
                        found++
                    }
                }
                signals = out.sortedWith(
                    compareByDescending<FxSignal> { it.consensusPct }
                        .thenByDescending { it.found }
                ).take(5)
                scanStatus = when {
                    found > 0 -> "Scanned $checked/${list.size} pairs. Showing the top ${minOf(5, found)} setups, ranked by technical score."
                    closedMarkets == list.size -> "Scanned $checked/${list.size} pairs. No fresh data: the forex market looks closed (weekend)."
                    else -> "Scanned $checked/${list.size} pairs. No valid fresh setups: not enough candles or market data."
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { scanStatus = "Something went wrong. Try again." }
            scanning = false
        }
    }
}
