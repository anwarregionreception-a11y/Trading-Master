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
                        val v = withContext(Dispatchers.Default) { Consensus.vote(s.candles, panel) } ?: continue
                        val side = Consensus.decide(v, minAgree, Consensus.minVoters(panel.size)) ?: continue
                        val agree = if (side == Side.BUY) v.buy else v.sell
                        val atr = v.atr.takeIf { it.isFinite() && it > 0.0 } ?: (v.price * 0.001); val risk = (atr * 1.5).coerceAtLeast(v.price * 0.0005); val reward1 = risk * 2.0; val reward2 = risk * 3.0; val buy = side == Side.BUY; out.add(FxSignal(p.code, buy, agree, v.voters, v.price, interval, System.currentTimeMillis(), if (buy) v.price - risk else v.price + risk, if (buy) v.price + reward1 else v.price - reward1, if (buy) v.price + reward2 else v.price - reward2)); found++
                    }
                }
                signals = out.sortedWith(
                    compareByDescending<FxSignal> { it.consensusPct }
                        .thenByDescending { it.voters }
                        .thenByDescending { it.agree }
                        .thenByDescending { it.found }
                )
                scanStatus = when {
                    found > 0 -> "Scanned $checked/${list.size} pairs. Ranked $found fresh signal(s) by strategy consensus and voter coverage."
                    closedMarkets == list.size -> "Scanned $checked/${list.size} pairs. No fresh data: the forex market looks closed (weekend)."
                    else -> "Scanned $checked/${list.size} pairs. No pair has enough strategies in agreement right now. WAIT is safer than forcing a signal."
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { scanStatus = "Something went wrong. Try again." }
            scanning = false
        }
    }
}
