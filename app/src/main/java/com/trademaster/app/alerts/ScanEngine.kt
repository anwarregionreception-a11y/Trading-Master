package com.trademaster.app.alerts

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Binance
import com.trademaster.app.data.ScanStore
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Consensus
import com.trademaster.app.engine.Scan
import com.trademaster.app.engine.ScanSignal
import com.trademaster.app.engine.ScanStatus
import com.trademaster.app.engine.Side
import com.trademaster.app.engine.Strategies
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The signal scanner. It lives outside the screens, and the foreground service keeps the process alive, so it keeps
 * working with the app closed or the phone locked. Every cycle it asks all chosen strategies about each of the biggest
 * coins and gives a signal when enough of the strategies that have an opinion agree.
 */
object ScanEngine {
    var on by mutableStateOf(false)
        private set
    var interval by mutableStateOf("5m")
        private set
    /** Percent of the voting strategies that must agree. */
    var minAgree by mutableIntStateOf(70)
        private set
    /** 70 = all strategies, 20 = the 20 popular ones. */
    var panelSize by mutableIntStateOf(70)
        private set
    /** How many of the most liquid coins each cycle covers: 30, 60 or 100. */
    var coinCount by mutableIntStateOf(30)
        private set
    var status by mutableStateOf("Scanner is off")
        private set
    var symbols by mutableStateOf<List<String>>(emptyList())
        private set
    var cursor by mutableIntStateOf(0)
        private set
    var signals by mutableStateOf<List<ScanSignal>>(emptyList())
        private set
    var queue by mutableStateOf<List<ScanSignal>>(emptyList())
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var evalJob: Job? = null
    private var app: Context? = null
    private var uid: String? = null

    private fun prefs() = app!!.getSharedPreferences("tm", 0)

    /** Called at login, and again by the service when Android restarts it after killing the app. */
    fun bind(context: Context, userId: String) {
        Binance.loadSource(context)
        if (uid == userId && app != null) return
        unbind(keepSetting = true)
        app = context.applicationContext
        uid = userId
        prefs().edit().putString("scan_uid", userId).apply()
        signals = ScanStore.load(app!!, userId)
        interval = prefs().getString("scan_iv", "5m") ?: "5m"
        minAgree = prefs().getInt("scan_agree", 70)
        panelSize = prefs().getInt("scan_panel", 70)
        coinCount = prefs().getInt("scan_coins", 30)
        evalJob = scope.launch {
            catchUpNow()
            while (true) {
                delay(5000)
                val open = signals.filter { it.status == ScanStatus.OPEN }
                if (open.isEmpty()) continue
                try {
                    val pr = Binance.prices(open.map { it.symbol }.toSet())
                    val now = System.currentTimeMillis()
                    applyAll { sg -> pr[sg.symbol]?.let { Scan.apply(sg, it, it, now) } ?: sg }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
        }
        if (prefs().getBoolean("scan_on", false)) start()
    }

    /** The service was restarted with no screen: pick up the saved ID. */
    fun resume(context: Context) {
        if (uid != null) return
        val saved = context.applicationContext.getSharedPreferences("tm", 0).getString("scan_uid", null) ?: return
        bind(context, saved)
    }

    /** At logout. */
    fun unbind(keepSetting: Boolean = false) {
        scanJob?.cancel(); evalJob?.cancel()
        scanJob = null; evalJob = null
        on = false; queue = emptyList(); signals = emptyList(); symbols = emptyList()
        status = "Scanner is off"
        if (!keepSetting) {
            app?.getSharedPreferences("tm", 0)?.edit()?.putBoolean("scan_on", false)?.remove("scan_uid")?.apply()
            app?.let { MonitorService.sync(it) }
            uid = null; app = null
        } else { uid = null }
    }

    fun chooseInterval(iv: String) { interval = iv; prefs().edit().putString("scan_iv", iv).apply() }
    fun chooseAgree(v: Int) { minAgree = v; prefs().edit().putInt("scan_agree", v).apply() }
    fun chooseCoinCount(v: Int) { coinCount = v; prefs().edit().putInt("scan_coins", v).apply() }
    fun setPanel(v: Int) { panelSize = v; prefs().edit().putInt("scan_panel", v).apply() }

    fun toggle() { if (on) stop() else start() }

    fun start() {
        val a = app ?: return
        on = true
        prefs().edit().putBoolean("scan_on", true).apply()
        MonitorService.sync(a)
        scanJob?.cancel()
        scanJob = scope.launch {
            while (true) {
                try { cycle() } catch (e: CancellationException) { throw e } catch (_: Exception) { status = "Could not reach the market. Trying again..." }
                delay(15_000)
            }
        }
    }

    fun stop() {
        on = false
        app?.let { prefs().edit().putBoolean("scan_on", false).apply(); MonitorService.sync(it) }
        scanJob?.cancel()
        status = "Scanner is off"
    }

    private suspend fun cycle() {
        val iv = interval
        val step = Scan.intervalMs[iv] ?: return
        val panel = if (panelSize >= 50) Strategies.all else Strategies.base
        val minVoters = Consensus.minVoters(panel.size)
        // liquid coins only: 24h volume at least 5M USDT, spread at most 0.15%, no stablecoin pairs
        val stable = setOf("USDC", "FDUSD", "TUSD", "USDP", "DAI", "EUR", "AEUR", "BUSD", "USDE", "XUSD", "PAXG")
        val books = try { Binance.bookTickers() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyMap() }
        val coins = Binance.coins().filter { c ->
            c.quoteVolume >= 5_000_000 && c.base !in stable &&
                (books[c.symbol]?.let { (it.second - it.first) / it.first <= 0.0015 } ?: true)
        }.take(coinCount).map { it.symbol }
        symbols = coins
        val gate = Semaphore(8)
        coroutineScope {
            val jobs = coins.map { sym ->
                async(Dispatchers.IO) { sym to gate.withPermit { try { Binance.candles(sym, iv, 300) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } }
            }
            for ((i, j) in jobs.withIndex()) {
                val (sym, raw) = j.await()
                if (!on || iv != interval) { jobs.forEach { it.cancel() }; return@coroutineScope }
                cursor = i
                status = "Asking ${panel.size} strategies about ${sym.removeSuffix("USDT")} on $iv  (${i + 1}/${coins.size})"
                if (raw == null || raw.size < 130) continue
                val now = System.currentTimeMillis()
                val closed = raw.dropLast(1)
                var gaps = 0
                for (x in maxOf(1, closed.size - 60) until closed.size) if (closed[x].time - closed[x - 1].time != step) gaps++
                if (gaps > 2 || now - closed.last().time > 3 * step) continue
                val v = withContext(Dispatchers.Default) { Consensus.vote(closed, panel) } ?: continue
                val side = Consensus.decide(v, minAgree, minVoters) ?: continue
                val sg = Scan.fromVote(sym, iv, side, v, now) ?: continue
                val recent = signals.any { it.symbol == sym && it.interval == iv && (it.id == sg.id || now - it.found < 10 * step) }
                if (!recent) add(sg)
            }
        }
        if (on) status = "Scan finished. Next scan in a few seconds."
    }

    private fun side(s: ScanSignal) = if (s.side == Side.BUY) "BUY" else "SELL"

    private fun add(sg: ScanSignal) {
        val a = app ?: return
        signals = (listOf(sg) + signals).take(500)
        ScanStore.save(a, uid ?: return, signals)
        if (AlertBus.foreground) {
            queue = queue + sg
            if (queue.size == 1) Notifier.warning(a)
        } else {
            val e = AlertEvent(
                sg.symbol, "${side(sg)} SIGNAL: ${sg.symbol.removeSuffix("USDT")} (${sg.interval})",
                "${sg.agree} of ${sg.voters} strategies say ${side(sg)}. Entry ${fmtPrice(sg.entry)}, TP ${fmtPrice(sg.tp)}, SL ${fmtPrice(sg.sl)}.",
                side(sg),
            )
            AlertBus.emit(e)
            Notifier.alert(a, e)
        }
    }

    private fun nextPopup() {
        queue = queue.drop(1)
        if (queue.isNotEmpty()) app?.let { Notifier.warning(it) }
    }

    fun follow(id: String) {
        signals = signals.map { if (it.id == id) it.copy(followed = true) else it }
        persist()
        if (queue.firstOrNull()?.id == id) nextPopup()
    }

    fun skip() { if (queue.isNotEmpty()) nextPopup() }

    /** Takes the popup away and returns it, so the caller can open its chart. */
    fun takeFirst(): ScanSignal? {
        val sg = queue.firstOrNull() ?: return null
        nextPopup()
        return sg
    }

    private fun persist() { val a = app ?: return; ScanStore.save(a, uid ?: return, signals) }

    private fun applyAll(f: (ScanSignal) -> ScanSignal) {
        val next = signals.map { if (it.status == ScanStatus.OPEN) f(it) else it }
        if (next != signals) { signals = next; persist() }
    }

    /** Looks at real candles since each open signal was found, so a hit while the phone was off is not missed. */
    fun catchUp() { scope.launch { catchUpNow() } }

    private suspend fun catchUpNow() {
        val open = signals.filter { it.status == ScanStatus.OPEN }
        for (g in open.groupBy { it.symbol to it.interval }) {
            val (sym, iv) = g.key
            val step = Scan.intervalMs[iv] ?: continue
            try {
                val from = g.value.minOf { it.time } + step
                val candles = Binance.candlesSince(sym, iv, from)
                val ids = g.value.map { it.id }.toSet()
                val now = System.currentTimeMillis()
                var list = signals
                for (k in candles) {
                    if (k.time < from) continue
                    list = list.map { if (it.id in ids && it.status == ScanStatus.OPEN && k.time >= it.time + step) Scan.apply(it, k.high, k.low, k.time + step) else it }
                }
                list = list.map { if (it.id in ids) Scan.apply(it, Double.NaN, Double.NaN, now) else it }
                if (list != signals) { signals = list; persist() }
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }
}
