package com.trademaster.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Binance
import com.trademaster.app.data.BotOutcome
import com.trademaster.app.data.BotRecord
import com.trademaster.app.data.BotStore
import com.trademaster.app.alerts.AlertEvent
import com.trademaster.app.alerts.Notifier
import com.trademaster.app.engine.Aggregate
import com.trademaster.app.engine.BotInput
import com.trademaster.app.engine.Evidence
import com.trademaster.app.engine.BotSignal
import com.trademaster.app.engine.Brain
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.DataCheck
import com.trademaster.app.engine.Families
import com.trademaster.app.engine.Regime
import com.trademaster.app.engine.RegimeDetector
import com.trademaster.app.engine.TfMath
import com.trademaster.app.engine.Verdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class BotState(val label: String) {
    IDLE("IDLE"), CONNECTING("CONNECTING TO MARKET"), SCANNING_COINS("SCANNING COINS"), READING_CHARTS("READING CHARTS"),
    ANALYZING_CANDLES("ANALYZING CANDLES"), CHECKING_INDICATORS("CHECKING INDICATORS"), STUDYING_STRUCTURE("STUDYING MARKET STRUCTURE"),
    COMPARING_STRATEGIES("COMPARING STRATEGIES"), CHECKING_RISK("CHECKING RISK"), GENERATING_SIGNAL("GENERATING SIGNAL"),
    SIGNAL_READY("SIGNAL READY"), WAITING("WAITING"), ERROR("ERROR / RECONNECTING"),
}

class RankRow(val symbol: String, val verdict: Verdict, val combined: Double, val confidence: String, val note: String)
class LogLine(val ms: Long, val text: String)

/** The AI bot's brain on the phone. Every state shown on screen is set by a real step of the work. */
class BotController(
    private val ctx: Context, private val scope: CoroutineScope, private val uid: () -> String,
    /** Top strategies of the Strategy Records leaderboard (id, name), and a call that builds the leaderboard if it does not exist. */
    private val top: () -> List<Pair<Int, String>> = { emptyList() },
    private val leaderboardReady: () -> Boolean = { true },
    private val buildLeaderboard: () -> Unit = {},
) {
    var evidence by mutableStateOf<Map<String, List<String>>>(emptyMap()); private set
    /** How many liquid coins the auto scan reads quickly before it fully analyses the best 4. */
    var scanCoins by mutableIntStateOf(12); private set
    fun chooseScanCoins(n: Int) { scanCoins = n; BotStore.saveInt(ctx, "scan_coins", n) }

    var state by mutableStateOf(BotState.IDLE); private set
    var detail by mutableStateOf("Ready. Choose a coin or start the scan."); private set
    var log by mutableStateOf<List<LogLine>>(emptyList()); private set
    var signal by mutableStateOf<BotSignal?>(null); private set
    var ranking by mutableStateOf<List<RankRow>>(emptyList()); private set
    var history by mutableStateOf<List<BotRecord>>(emptyList()); private set
    var scanning by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set

    // settings (saved)
    var auto by mutableStateOf(false); private set
    var symbol by mutableStateOf("BTCUSDT"); private set
    var horizon by mutableIntStateOf(5); private set
    var tfAuto by mutableStateOf(true); private set
    var manualTfs by mutableStateOf(listOf("1m", "5m", "15m")); private set
    var derivatives by mutableStateOf(false); private set
    var disabled by mutableStateOf(setOf<String>()); private set
    var favorites by mutableStateOf(listOf<String>()); private set
    var recents by mutableStateOf(listOf<String>()); private set
    var voice by mutableStateOf(true); private set

    private var job: Job? = null
    private var t0 = 0L
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        history = BotStore.history(ctx, uid())
        symbol = BotStore.list(ctx, "symbol").firstOrNull() ?: "BTCUSDT"
        horizon = BotStore.int(ctx, "horizon", 5)
        scanCoins = BotStore.int(ctx, "scan_coins", 12)
        tfAuto = BotStore.bool(ctx, "tf_auto", true)
        manualTfs = BotStore.list(ctx, "tfs").ifEmpty { listOf("1m", "5m", "15m") }
        derivatives = BotStore.bool(ctx, "deriv", false)
        disabled = BotStore.list(ctx, "disabled").toSet()
        favorites = BotStore.list(ctx, "fav")
        recents = BotStore.list(ctx, "recent")
        voice = BotStore.bool(ctx, "voice", true)
        scope.launch { evaluateLoop() }
    }

    fun reset() { job?.cancel(); scanning = false; busy = false; signal = null; ranking = emptyList(); history = emptyList(); loaded = false; state = BotState.IDLE }

    // ---- settings ----
    fun chooseAuto(v: Boolean) { auto = v; if (!v) stopScan() }
    fun chooseSymbol(s: String) { symbol = s; BotStore.saveList(ctx, "symbol", listOf(s)) }
    fun chooseHorizon(h: Int) { horizon = h; BotStore.saveInt(ctx, "horizon", h) }
    fun chooseTfAuto(v: Boolean) { tfAuto = v; BotStore.saveBool(ctx, "tf_auto", v) }
    fun toggleTf(tf: String) {
        val n = if (tf in manualTfs) manualTfs - tf else (manualTfs + tf)
        if (n.size in 1..3) { manualTfs = n.sortedBy { TfMath.stepMs[it] }; BotStore.saveList(ctx, "tfs", manualTfs) }
    }
    fun chooseDerivatives(v: Boolean) { derivatives = v; BotStore.saveBool(ctx, "deriv", v) }
    fun toggleFamily(name: String) { disabled = if (name in disabled) disabled - name else disabled + name; BotStore.saveList(ctx, "disabled", disabled.toList()) }
    fun toggleFavorite(s: String) { favorites = if (s in favorites) favorites - s else favorites + s; BotStore.saveList(ctx, "fav", favorites) }
    fun chooseVoice(v: Boolean) { voice = v; BotStore.saveBool(ctx, "voice", v) }

    private fun activeTfs(): List<String> = if (tfAuto || manualTfs.size < 2) TfMath.defaultTfs(horizon) else manualTfs

    private fun step(s: BotState, text: String) {
        state = s; detail = text
        log = (log + LogLine(System.currentTimeMillis() - t0, "${s.label}: $text")).takeLast(40)
    }

    // ---- data ----
    private suspend fun closedCandles(sym: String, tf: String): List<Candle> {
        val raw = if (tf == "10m") Aggregate.merge(Binance.candles(sym, "5m", 700).dropLast(1), 300_000L, 600_000L)
        else Binance.candles(sym, tf, 300).dropLast(1)   // the last candle is still forming
        return raw
    }

    /** Full analysis of one coin. */
    private suspend fun analyzeCoin(sym: String): BotSignal {
        val tfs = activeTfs()
        step(BotState.READING_CHARTS, "Loading ${sym.removeSuffix("USDT")} candles for ${tfs.joinToString()}")
        val candles = HashMap<String, List<Candle>>()
        for (tf in tfs) candles[tf] = closedCandles(sym, tf)
        val price = Binance.prices(setOf(sym))[sym] ?: throw IllegalStateException("No live price")
        val book = try { Binance.bookTickers()[sym] } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        val spread = book?.let { (it.second - it.first) / ((it.first + it.second) / 2) }
        val input = BotInput(sym, derivatives, horizon, tfs, candles, price, spread, System.currentTimeMillis(), disabled)
        if (!leaderboardReady()) buildLeaderboard()
        val tops = top()
        val ready = leaderboardReady()
        val mainTf = tfs[tfs.size / 2]
        val ev = withContext(Dispatchers.Default) { Evidence.lines(mainTf, candles[mainTf].orEmpty(), tops, !ready, System.currentTimeMillis()) }
        evidence = evidence + (sym to ev)
        return withContext(Dispatchers.Default) {
            Brain.decide(input) { st -> val b = BotState.valueOf(st); state = b; detail = b.label.lowercase().replaceFirstChar { it.uppercase() }; log = (log + LogLine(System.currentTimeMillis() - t0, b.label)).takeLast(40) }
        }
    }

    /** Sends only strict High-quality setups. The label is a confluence grade, never a claimed win percentage. */
    private fun notifyHighSignal(sg: BotSignal) {
        if (sg.verdict == Verdict.WAIT || sg.confidence != "High") return
        val now = System.currentTimeMillis()
        val key = "${sg.symbol}|${sg.verdict}|${sg.horizonMin}"
        val prefs = ctx.getSharedPreferences("tm_pro_signal_alerts", Context.MODE_PRIVATE)
        val cooldownMs = maxOf(5 * 60_000L, sg.horizonMin * 60_000L)
        val last = prefs.getLong(key, 0L)
        if (now - last < cooldownMs) return
        val side = if (sg.verdict == Verdict.BUY) "BUY" else "SELL"
        val regime = sg.regime?.regime?.label ?: "Unknown"
        val body = "${sg.symbol} · $side\nEntry: ${com.trademaster.app.data.fmtPrice(sg.entry)}\n" +
            "Stop loss: ${com.trademaster.app.data.fmtPrice(sg.sl)}\n" +
            "TP1: ${com.trademaster.app.data.fmtPrice(sg.tp1)} · TP2: ${com.trademaster.app.data.fmtPrice(sg.tp2)}\n" +
            "Quality: High · ${sg.tfs.joinToString("/")} · $regime\n" +
            "Strict confluence grade, not a 90% win-probability claim. Paper trading only."
        Notifier.signal(ctx, AlertEvent(sg.symbol, "TRADING MASTER · $side SIGNAL", body, side, now))
        prefs.edit().putLong(key, now).apply()
    }

    private fun finish(sg: BotSignal) {
        signal = sg
        notifyHighSignal(sg)
        if (sg.verdict == Verdict.WAIT) step(BotState.WAITING, sg.reasons.firstOrNull() ?: "NO TRADE")
        else {
            step(BotState.SIGNAL_READY, "${if (sg.verdict == Verdict.BUY) "BUY" else "SELL"} ${sg.symbol.removeSuffix("USDT")}")
            record(sg)
        }
        recents = (listOf(sg.symbol) + recents.filter { it != sg.symbol }).take(10)
        BotStore.saveList(ctx, "recent", recents)
    }

    private fun record(sg: BotSignal) {
        val buy = sg.verdict == Verdict.BUY
        val dup = history.any { it.symbol == sg.symbol && it.buy == buy && it.horizonMin == sg.horizonMin && sg.generatedAt - it.generatedAt < sg.horizonMin * 60_000L }
        if (dup) return
        val r = BotRecord("${sg.symbol}|${sg.generatedAt}", sg.symbol, buy, sg.derivatives, sg.horizonMin, sg.entry, sg.sl, sg.tp1, sg.costPct, sg.generatedAt, sg.expiresAt,
            sg.regime?.regime?.label ?: "-", sg.confidence, sg.tfs.joinToString("/"))
        history = (listOf(r) + history).take(500)
        BotStore.saveHistory(ctx, uid(), history)
    }

    fun analyzeNow() {
        if (busy) return
        job?.cancel()
        job = scope.launch {
            busy = true; t0 = System.currentTimeMillis(); log = emptyList(); signal = null
            try {
                step(BotState.CONNECTING, "Checking the market connection")
                Binance.prices(setOf(symbol))
                finish(analyzeCoin(symbol))
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                step(BotState.ERROR, "Could not get market data. Check your internet.")
            }
            busy = false
        }
    }

    fun startScan() {
        if (scanning) return
        scanning = true
        job?.cancel()
        job = scope.launch {
            while (scanning) {
                busy = true
                try { scanOnce() } catch (e: CancellationException) { throw e } catch (e: Exception) { step(BotState.ERROR, "Connection problem. Trying again...") }
                busy = false
                delay(30_000)
            }
        }
    }

    fun stopScan() {
        scanning = false
        job?.cancel()
        busy = false
        if (state != BotState.SIGNAL_READY && state != BotState.WAITING) { state = BotState.IDLE; detail = "Scan stopped." }
    }

    private val stable = setOf("USDC", "FDUSD", "TUSD", "USDP", "DAI", "EUR", "AEUR", "BUSD", "USDE", "XUSD", "PAXG")

    private suspend fun scanOnce() {
        t0 = System.currentTimeMillis(); log = emptyList()
        step(BotState.CONNECTING, "Checking the market connection")
        Binance.prices(setOf("BTCUSDT"))
        step(BotState.SCANNING_COINS, "Reading volume and spread of every USDT coin")
        val books = Binance.bookTickers()
        val coins = Binance.coins().filter { it.quoteVolume >= 10_000_000 && it.base !in stable }
        val liquid = coins.filter { c -> books[c.symbol]?.let { (it.second - it.first) / it.first <= 0.001 } == true }.take(scanCoins)
        // quick look at the 5m chart of each: data must be clean and the regime must be readable. Price speed is NOT used to pick coins.
        val scored = ArrayList<Pair<String, Double>>()
        for ((i, c) in liquid.withIndex()) {
            if (!scanning) return
            step(BotState.SCANNING_COINS, "Quick check ${c.base} (${i + 1}/${liquid.size})")
            try {
                val k = closedCandles(c.symbol, "5m")
                if (!DataCheck.check(k, 300_000L, System.currentTimeMillis()).ok) continue
                val r = RegimeDetector.detect(k)
                if (r.regime == Regime.UNCERTAIN) continue
                val w = when (r.regime) { Regime.STRONG_UP, Regime.STRONG_DOWN, Regime.BREAKOUT -> 1.0; Regime.WEAK_UP, Regime.WEAK_DOWN -> 0.8; Regime.HIGH_VOL -> 0.3; else -> 0.5 }
                scored.add(c.symbol to r.confidence * w)
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        val top = scored.sortedByDescending { it.second }.take(4).map { it.first }
        if (top.isEmpty()) { step(BotState.WAITING, "No coin has clean data and a readable market right now."); signal = null; ranking = emptyList(); return }
        val rows = ArrayList<RankRow>()
        var best: BotSignal? = null
        for (s in top) {
            if (!scanning) return
            val sg = try { analyzeCoin(s) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
            rows.add(RankRow(s, sg.verdict, sg.combined, sg.confidence, sg.reasons.firstOrNull() ?: ""))
            if (sg.verdict != Verdict.WAIT && (
                    best == null ||
                    (sg.confidence == "High" && best.confidence != "High") ||
                    (sg.confidence == best.confidence && abs(sg.combined) > abs(best.combined))
                )) best = sg
            if (best == null && rows.size == 1) signal = sg
        }
        ranking = rows.sortedByDescending { abs(it.combined) }
        if (best != null) { finish(best) } else { signal?.let { finish(it) } ?: step(BotState.WAITING, "NO TRADE: current conditions do not give enough evidence.") }
    }

    // ---- results ----
    private suspend fun evaluateLoop() {
        while (loaded) {
            val now = System.currentTimeMillis()
            val due = history.filter { it.outcome == BotOutcome.OPEN && now > it.expiresAt + 60_000L }
            for (r in due) {
                try {
                    val candles = Binance.candlesSince(r.symbol, "1m", (r.generatedAt / 60_000L + 1) * 60_000L)
                    var out: BotOutcome? = null
                    var last = r.entry
                    for (k in candles) {
                        if (k.time >= r.expiresAt) break
                        last = k.close
                        val slHit = if (r.buy) k.low <= r.sl else k.high >= r.sl
                        val tpHit = if (r.buy) k.high >= r.tp1 else k.low <= r.tp1
                        if (slHit) { out = BotOutcome.SL; break }
                        if (tpHit) { out = BotOutcome.TP; break }
                    }
                    if (candles.isEmpty()) continue
                    if (out == null) {
                        val move = (if (r.buy) last - r.entry else r.entry - last) / r.entry
                        out = if (move > r.costPct) BotOutcome.WIN_AT_EXPIRY else BotOutcome.LOSS_AT_EXPIRY
                    }
                    history = history.map { if (it.id == r.id) it.copy(outcome = out, closePrice = last) else it }
                    BotStore.saveHistory(ctx, uid(), history)
                } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
            delay(20_000)
        }
    }

    val familyNames get() = Families.all.map { it.name }
}
