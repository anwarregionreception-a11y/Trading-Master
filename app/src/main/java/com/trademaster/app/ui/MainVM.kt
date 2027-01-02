package com.trademaster.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trademaster.app.alerts.AlertBus
import com.trademaster.app.alerts.AlertEvent
import com.trademaster.app.alerts.AlertStore
import com.trademaster.app.alerts.ScanEngine
import com.trademaster.app.alerts.MonitorService
import com.trademaster.app.alerts.Notifier
import com.trademaster.app.alerts.Watch
import com.trademaster.app.data.Admin
import com.trademaster.app.data.Auth
import com.trademaster.app.data.ManagedUser
import com.trademaster.app.data.AuthException
import com.trademaster.app.data.Binance
import com.trademaster.app.data.Coin
import com.trademaster.app.data.FuturesApi
import com.trademaster.app.data.FuturesCandle
import com.trademaster.app.engine.FuturesAnalyzer
import com.trademaster.app.engine.FuturesScanRow
import com.trademaster.app.engine.FuturesState
import com.trademaster.app.engine.SpreadAnalyzer
import com.trademaster.app.engine.SpreadWatch
import com.trademaster.app.data.LiveKline
import com.trademaster.app.data.UserInfo
import com.trademaster.app.engine.Candle
import com.trademaster.app.data.PaperStore
import com.trademaster.app.data.ScanStore
import com.trademaster.app.engine.Bias
import com.trademaster.app.engine.Scan
import com.trademaster.app.engine.ScanSignal
import com.trademaster.app.engine.ScanStatus
import com.trademaster.app.engine.Dir
import com.trademaster.app.engine.Market
import com.trademaster.app.engine.Paper
import com.trademaster.app.engine.PaperAccount
import com.trademaster.app.engine.Analyzer
import com.trademaster.app.engine.TfAnalysis
import com.trademaster.app.engine.Signal
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.Strategy
import com.trademaster.app.engine.StrategyResult
import com.trademaster.app.engine.Summary
import com.trademaster.app.engine.Signals
import com.trademaster.app.engine.Combo
import com.trademaster.app.engine.Rank
import com.trademaster.app.engine.Ranking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Login : Screen
    data object Market : Screen
    data object Admin : Screen
    data object Alerts : Screen
    data object Hub : Screen
    data object Overview : Screen
    data object Analysis : Screen
    data object FuturesIntelligence : Screen
    data object Paper : Screen
    data object DayTrade : Screen
    data object Scanner : Screen
    data object Bot : Screen
    data object Backtest : Screen
    data object Patterns : Screen
    data object Records : Screen
    data object Forex : Screen
    data object Quotex : Screen
    data object Terminal : Screen
    data object StrategyList : Screen
    data class CoinList(val strategyId: Int) : Screen
    data class Chart(val strategyId: Int, val symbol: String) : Screen
}

class ChartState(
    val symbol: String = "",
    val interval: String = "15m",
    val candles: List<Candle> = emptyList(),
    val result: StrategyResult = StrategyResult(emptyList(), emptyList()),
    val summary: Summary? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val live: Boolean = false,
) {
    val lastPrice: Double get() = candles.lastOrNull()?.close ?: Double.NaN
    val lastSignal: Signal? get() = result.signals.lastOrNull()
}

data class FuturesHistoryItem(
    val symbol: String, val side: String, val entry: Double, val stop: Double, val target: Double,
    val candleTime: Long, val createdAt: Long, val status: String = "OPEN",
    val closedAt: Long = 0L, val closePrice: Double = 0.0, val netR: Double? = null,
)

class MainVM(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf<Screen>(Screen.Login)
        private set
    var user by mutableStateOf<UserInfo?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var restoring by mutableStateOf(true)
        private set

    var coins by mutableStateOf<List<Coin>>(emptyList())
        private set
    var coinsLoading by mutableStateOf(false)
        private set
    var coinsError by mutableStateOf<String?>(null)
        private set

    var chart by mutableStateOf(ChartState())
        private set

    /** The strategy shown on the open chart (can be changed inside the chart). */
    var chartStrategyId by mutableIntStateOf(1)
        private set
    var combos by mutableStateOf<List<Combo>>(emptyList())
        private set
    /** null while the ranking is being calculated. */
    var ranking by mutableStateOf<List<Rank>?>(null)
        private set

    private val prefs = app.getSharedPreferences("tm", 0)

    // owner admin panel
    var adminUsers by mutableStateOf<List<ManagedUser>>(emptyList())
        private set
    var adminBusy by mutableStateOf(false)
        private set
    var adminMessage by mutableStateOf<String?>(null)
        private set
    /** The ID and password just made, shown once so the owner can share them. */
    var created by mutableStateOf<Pair<String, String>?>(null)
        private set

    private var live: LiveKline? = null
    private var chartJob: Job? = null
    private var buffer = ArrayList<Candle>()
    private var lastCompute = 0L

    // alerts
    var popup by mutableStateOf<AlertEvent?>(null)
        private set
    var recentAlerts by mutableStateOf<List<AlertEvent>>(emptyList())
        private set
    var watches by mutableStateOf<List<Watch>>(emptyList())
        private set
    var unusualOn by mutableStateOf(true)
        private set
    private var returnTo: Screen? = null

    /** Set by the activity: asks Android for screen-capture permission and starts the screen reader. */
    var onScreenRead: (() -> Unit)? = null

    /** Which Binance market feeds every screen: spot or USDT perpetual futures. */
    var futuresData by mutableStateOf(false)
        private set

    var futuresRows by mutableStateOf<List<FuturesScanRow>>(emptyList())
        private set
    var spreadWatches by mutableStateOf<List<SpreadWatch>>(emptyList())
        private set
    var futuresHistory by mutableStateOf<List<FuturesHistoryItem>>(emptyList())
        private set
    var futuresBusy by mutableStateOf(false)
        private set
    var futuresProgress by mutableIntStateOf(0)
        private set
    var futuresTotal by mutableIntStateOf(0)
        private set
    var futuresErrors by mutableIntStateOf(0)
        private set
    var futuresError by mutableStateOf<String?>(null)
        private set
    var futuresLastScan by mutableStateOf(0L)
        private set
    private var futuresJob: Job? = null

    fun chooseDataSource(futures: Boolean) {
        if (futures == futuresData) return
        Binance.chooseSource(getApplication(), futures)
        futuresData = futures
        coins = emptyList()
        paperPrices = emptyMap()
        loadCoins()
    }

    init {
        futuresHistory = loadFuturesHistory()
        Binance.loadSource(getApplication())
        futuresData = Binance.futures
        combos = loadCombos()
        watches = AlertStore.watches(app)
        unusualOn = AlertStore.unusualOn(app)
        recentAlerts = AlertBus.recent.toList()
        viewModelScope.launch {
            AlertBus.events.collect { e ->
                if (user == null) return@collect
                recentAlerts = AlertBus.recent.toList()
                if (AlertBus.foreground) {
                    popup = e
                    Notifier.beep(getApplication())
                }
            }
        }
        viewModelScope.launch {
            val u = Auth.restore()
            if (u != null) {
                user = u; screen = Screen.Market; MonitorService.sync(app); loadPaper(); loadScan()
                pendingSymbol?.let { pendingSymbol = null; openCoin(it) }
            }
            restoring = false
        }
        // While the app runs, check now and then that the ID is still on and not expired.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(10 * 60 * 1000L)
                val u = user ?: continue
                if (u.uid == "preview") continue
                val problem = Auth.recheck()
                if (problem != null) { logout(); message = problem }
            }
        }
    }

    fun login(username: String, password: String) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                user = Auth.login(username, password)
                screen = Screen.Market
                MonitorService.sync(getApplication())
                loadPaper()
                loadScan()
            } catch (e: AuthException) {
                message = e.message
            } catch (e: Exception) {
                message = "Login failed"
            }
            busy = false
        }
    }

    /** Debug builds only: look at the screens before the server is set up. Public market data only. */
    fun previewLogin() {
        user = UserInfo("preview", "preview", false, null)
        screen = Screen.Market
    }

    fun logout() {
        stopChart()
        ScanEngine.unbind()
        bot.reset()
        forex.reset()
        backtest.reset()
        MonitorService.stop(getApplication())
        popup = null
        Auth.logout()
        user = null
        screen = Screen.Login
    }

    fun clearMessage() { message = null }
    fun say(text: String) { message = text }

    fun open(s: Screen) {
        if (s !is Screen.Chart) { stopChart(); returnTo = null }
        if (s != Screen.FuturesIntelligence) futuresJob?.cancel()
        if (s !is Screen.Paper) paperJob?.cancel()
        screen = s
        if (s is Screen.CoinList && coins.isEmpty() && !coinsLoading) loadCoins()
        if (s is Screen.Admin) loadAdmin()
        if (s is Screen.Alerts) recentAlerts = AlertBus.recent.toList()
        if ((s is Screen.Overview || s is Screen.Hub) && coins.isEmpty() && !coinsLoading) loadCoins()
        if (s is Screen.Paper) startPaper()
        if (s is Screen.DayTrade) { if (coins.isEmpty() && !coinsLoading) loadCoins(); catchUpPaper() }
        if (s is Screen.Bot) bot.load()
        if (s is Screen.Analysis) { if (coins.isEmpty() && !coinsLoading) loadCoins(); loadAnalysis() }
        if (s is Screen.FuturesIntelligence) scanFutures()
        if (s is Screen.Chart) startChart(s.strategyId, s.symbol, chart.interval.takeIf { chart.symbol == s.symbol } ?: "15m")
    }

    fun back() {
        when (val s = screen) {
            Screen.Admin, Screen.Alerts, Screen.Overview, Screen.Analysis, Screen.FuturesIntelligence, Screen.Paper, Screen.Scanner, Screen.Bot, Screen.Backtest, Screen.Patterns, Screen.Records, Screen.DayTrade -> open(Screen.Hub)
            Screen.Forex, Screen.Quotex, Screen.Terminal -> open(Screen.Market)
            Screen.Hub -> open(Screen.Market)
            is Screen.Chart -> returnTo?.let { r -> open(r) } ?: open(Screen.CoinList(s.strategyId))
            is Screen.CoinList -> open(Screen.StrategyList)
            Screen.StrategyList -> open(Screen.Hub)
            else -> {}
        }
    }

    // AI analysis (rule-based reading of real candles)
    var analysisSymbol by mutableStateOf("BTCUSDT")
        private set
    var analysisInterval by mutableStateOf("5m")
        private set
    var analysis by mutableStateOf<Map<String, TfAnalysis>>(emptyMap())
        private set
    var analysisBusy by mutableStateOf(false)
        private set
    var analysisError by mutableStateOf<String?>(null)
        private set
    var analysisFetchedAt by mutableStateOf(0L)
        private set
    private var analysisJob: Job? = null

    fun pickAnalysisCoin(sym: String) { analysisSymbol = sym; loadAnalysis() }
    fun pickAnalysisTime(iv: String) { analysisInterval = iv }

    fun loadAnalysis() {
        analysisJob?.cancel()
        analysisBusy = true
        analysisError = null
        val sym = analysisSymbol
        analysisJob = viewModelScope.launch {
            try {
                val out = LinkedHashMap<String, TfAnalysis>()
                for (iv in listOf("1m", "5m", "15m", "1h")) {
                    val raw = Binance.candles(sym, iv, 300)
                    out[iv] = kotlinx.coroutines.withContext(Dispatchers.Default) { Analyzer.analyze(iv, raw) }
                }
                if (sym == analysisSymbol) { analysis = out; analysisFetchedAt = System.currentTimeMillis() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                analysisError = "Could not get market data. Check your internet and try again."
            }
            analysisBusy = false
        }
    }

    private fun loadFuturesHistory(): List<FuturesHistoryItem> = try {
        val arr = JSONArray(prefs.getString("futures_history", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            FuturesHistoryItem(
                o.getString("symbol"), o.getString("side"), o.getDouble("entry"), o.getDouble("stop"),
                o.getDouble("target"), o.getLong("candleTime"), o.getLong("createdAt"),
                o.optString("status", "OPEN"), o.optLong("closedAt"), o.optDouble("closePrice"),
                if (o.isNull("netR")) null else o.optDouble("netR"),
            )
        }
    } catch (_: Exception) { emptyList() }

    private fun saveFuturesHistory(items: List<FuturesHistoryItem>) {
        val arr = JSONArray()
        for (r in items) {
            val o = JSONObject()
            o.put("symbol", r.symbol); o.put("side", r.side); o.put("entry", r.entry)
            o.put("stop", r.stop); o.put("target", r.target); o.put("candleTime", r.candleTime)
            o.put("createdAt", r.createdAt); o.put("status", r.status); o.put("closedAt", r.closedAt)
            o.put("closePrice", r.closePrice); o.put("netR", r.netR ?: JSONObject.NULL)
            arr.put(o)
        }
        prefs.edit().putString("futures_history", arr.toString()).apply()
    }

    /** Local paper signal journal. A candle touching both stop and target is conservatively recorded as SL. */
    private fun updateFuturesHistory(rows: List<FuturesScanRow>, latest: Map<String, FuturesCandle>) {
        val now = System.currentTimeMillis()
        val updated = futuresHistory.map { record ->
            if (record.status != "OPEN") return@map record
            val candle = latest[record.symbol]
            val risk = kotlin.math.abs(record.entry - record.stop)
            if (risk <= 0.0) return@map record
            val ageExpired = now - record.createdAt >= 24 * 60 * 60 * 1000L
            if (candle == null) {
                if (ageExpired) record.copy(status = "EXPIRED", closedAt = now) else record
            } else if (candle.openTime <= record.candleTime) {
                if (ageExpired) record.copy(status = "EXPIRED", closedAt = now) else record
            } else {
                val isLong = record.side == "LONG"
                val stopHit = if (isLong) candle.low <= record.stop else candle.high >= record.stop
                val targetHit = if (isLong) candle.high >= record.target else candle.low <= record.target
                val candleExpired = candle.openTime - record.candleTime >= 24 * 60 * 60 * 1000L
                when {
                    stopHit -> record.copy(status = "SL", closedAt = candle.openTime, closePrice = record.stop, netR = -1.0)
                    targetHit -> {
                        val reward = kotlin.math.abs(record.target - record.entry)
                        val cost = record.entry * 0.0016
                        record.copy(status = "TP", closedAt = candle.openTime, closePrice = record.target,
                            netR = (reward - cost) / (risk + cost))
                    }
                    ageExpired || candleExpired -> record.copy(status = "EXPIRED", closedAt = now)
                    else -> record
                }
            }
        }.toMutableList()
        val keys = updated.map { Triple(it.symbol, it.side, it.candleTime) }.toMutableSet()
        for (row in rows) {
            val signal = row.signal ?: continue
            val key = Triple(signal.symbol, signal.side.name, signal.candleTime)
            if (key in keys) continue
            updated.add(FuturesHistoryItem(signal.symbol, signal.side.name, signal.entry, signal.stop,
                signal.target, signal.candleTime, now))
            keys.add(key)
        }
        futuresHistory = updated.sortedByDescending { it.createdAt }.take(200)
        saveFuturesHistory(futuresHistory)
    }

    fun scanFutures() {
        if (futuresBusy) return
        futuresJob?.cancel()
        futuresBusy = true; futuresError = null; futuresProgress = 0; futuresTotal = 0; futuresErrors = 0
        val collected = java.util.Collections.synchronizedList(ArrayList<FuturesScanRow>())
        futuresJob = viewModelScope.launch {
            try {
                val universe = FuturesApi.contracts()
                futuresTotal = universe.size
                val spreadSymbols = universe.take(12).map { it.symbol }.toSet()
                val spreadCandles = java.util.Collections.synchronizedMap(HashMap<String, List<FuturesCandle>>())
                val latest15m = java.util.Collections.synchronizedMap(HashMap<String, FuturesCandle>())
                FuturesApi.scanUniverse(universe, { done, total -> futuresProgress = done; futuresTotal = total }) { contract ->
                    try {
                        coroutineScope {
                            val h4 = async { FuturesApi.candles(contract.symbol, "4h", 220) }
                            val h1 = async { FuturesApi.candles(contract.symbol, "1h", 140) }
                            val m15 = async { FuturesApi.candles(contract.symbol, "15m", 120) }
                            val four = h4.await(); val hour = h1.await(); val fifteen = m15.await()
                            if (contract.symbol in spreadSymbols) spreadCandles[contract.symbol] = four
                            latest15m[contract.symbol] = fifteen.last()
                            var row = FuturesAnalyzer.analyze(contract, four, hour, fifteen)
                            if (row.state == FuturesState.SIGNAL) {
                                val facts = try { FuturesApi.facts(contract.symbol) } catch (_: Exception) { null }
                                row = FuturesAnalyzer.analyze(contract, four, hour, fifteen, facts)
                            }
                            collected.add(row)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { futuresErrors += 1; collected.add(FuturesScanRow(contract, FuturesState.ERROR, note = "Market data request failed")) }
                    futuresRows = synchronized(collected) { collected.toList() }
                }
                futuresLastScan = System.currentTimeMillis()
                futuresRows = synchronized(collected) { collected.toList() }
                updateFuturesHistory(futuresRows, synchronized(latest15m) { latest15m.toMap() })
                val pairRows = ArrayList<SpreadWatch>()
                val snapshots = synchronized(spreadCandles) { spreadCandles.toMap() }
                val candidates = snapshots.entries.toList()
                for (i in candidates.indices) for (j in i + 1 until candidates.size) {
                    val a = candidates[i]; val b = candidates[j]
                    try {
                        SpreadAnalyzer.analyze(a.key, a.value, b.key, b.value)?.let { pairRows.add(it) }
                    } catch (_: Exception) {}
                }
                spreadWatches = pairRows.sortedByDescending { kotlin.math.abs(it.zScore) }.take(10)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { futuresError = e.message ?: "Could not scan Binance Futures market data" }
            finally { futuresBusy = false }
        }
    }
    // ---- paper (practice) trading ----
    var paper by mutableStateOf(PaperAccount())
        private set
    var paperPrices by mutableStateOf<Map<String, Double>>(emptyMap())
        private set
    var paperMessage by mutableStateOf<String?>(null)
        private set
    var paperSymbol by mutableStateOf("BTCUSDT")
    /** Filled by the chart's "paper trade this signal" button. */
    var paperPrefill by mutableStateOf<Triple<Dir, Double, Double>?>(null)
    private var paperJob: Job? = null

    private fun paperKey() = user?.uid ?: "none"
    private fun savePaper(a: PaperAccount) { paper = a; PaperStore.save(getApplication(), paperKey(), a) }

    private fun loadPaper() {
        paper = PaperStore.load(getApplication(), paperKey())
        viewModelScope.launch { catchUp() }
    }

    /** Checks the time the app was closed using real candles, so a stop, target or liquidation is not missed. */
    private suspend fun catchUp() {
        for (sym in paper.positions.map { it.symbol }.distinct()) {
            try {
                val from = paper.positions.filter { it.symbol == sym }.minOf { it.checkedUntil }
                val age = System.currentTimeMillis() - from
                val iv = when { age < 16 * 3_600_000L -> "1m"; age < 80 * 3_600_000L -> "5m"; else -> "1h" }
                val bars = Binance.candlesSince(sym, iv, from)
                var a = paper   // read after the download, so a trade made meanwhile is kept
                for (k in bars) {
                    if (k.time < from) continue
                    a = Paper.tick(a, sym, k.high, k.low, k.time)
                }
                savePaper(Paper.stamp(a, sym, System.currentTimeMillis()))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    private fun catchUpPaper() { viewModelScope.launch { catchUp() } }

    private fun startPaper() {
        paperJob?.cancel()
        paperJob = viewModelScope.launch {
            catchUp()
            while (true) {
                val syms = (paper.positions.map { it.symbol } + paperSymbol).toSet()
                try {
                    val pr = Binance.prices(syms)
                    paperPrices = paperPrices + pr
                    if (paper.positions.isNotEmpty()) {
                        var a = paper
                        val now = System.currentTimeMillis()
                        for ((sym, price) in pr) a = Paper.stamp(Paper.tick(a, sym, price, price, now), sym, now)
                        savePaper(a)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {}
                kotlinx.coroutines.delay(3000)
            }
        }
    }

    fun paperOpen(market: Market, dir: Dir, lev: Int, margin: Double, tp: Double?, sl: Double?) {
        val price = paperPrices[paperSymbol] ?: Double.NaN
        val r = Paper.open(paper, paperSymbol, market, dir, lev, margin, price, tp, sl, System.currentTimeMillis(), System.nanoTime())
        if (r.account != null) {
            savePaper(r.account)
            paperMessage = "Opened ${if (dir == Dir.LONG) "LONG" else "SHORT"} ${paperSymbol.removeSuffix("USDT")}"
            paperPrefill = null
        } else paperMessage = r.error
    }

    /** Spot paper buy for the Day Trader screen. [cost] is the money spent before the fee. */
    fun dayBuy(symbol: String, price: Double, cost: Double, tp: Double, sl: Double): String {
        val r = Paper.open(paper, symbol, Market.SPOT, Dir.LONG, 1, cost, price, tp, sl, System.currentTimeMillis(), System.nanoTime())
        val a = r.account ?: return r.error ?: "Could not open"
        savePaper(a)
        return "Paper bought ${symbol.removeSuffix("USDT")} at $price. See Paper Trading."
    }

    fun paperClose(id: Long) {
        val p = paper.positions.firstOrNull { it.id == id } ?: return
        val price = paperPrices[p.symbol] ?: return
        savePaper(Paper.close(paper, p, price, "CLOSED BY YOU", System.currentTimeMillis()))
        paperMessage = "Position closed"
    }

    fun paperReset() { savePaper(PaperAccount()); paperMessage = "Practice account reset to $10,000" }
    fun clearPaperMessage() { paperMessage = null }

    /** From a chart: open the practice screen with this coin and the latest signal's direction, TP and SL. */
    fun paperTradeSignal(symbol: String, dir: Dir?, tp: Double, sl: Double) {
        paperSymbol = symbol
        paperPrefill = dir?.let { Triple(it, tp, sl) }
        open(Screen.Paper)
    }

    // ---- AI bot ----
    val bot = BotController(
        app, viewModelScope, { user?.uid ?: "none" },
        top = {
            records.rows.filter { it.finished >= com.trademaster.app.engine.Records.MIN_FINISHED && (it.avgR ?: -1.0) > 0.0 }
                .sortedByDescending { it.tpRate ?: 0.0 }.take(5).map { it.id to it.name }
        },
        leaderboardReady = { records.rows.isNotEmpty() },
        buildLeaderboard = {
            if (!records.running) records.run(coins.filter { it.quoteVolume >= 5_000_000 }.map { it.symbol }.ifEmpty { listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT") }, if (Binance.futures) "Futures" else "Spot")
        },
    )
    val backtest = BacktestController(viewModelScope)
    val records = RecordsController(viewModelScope)
    val quotex = QuotexController(viewModelScope)
    val forex = ForexController(app, viewModelScope) { user?.uid ?: "none" }

    // ---- signal scanner (the work happens in ScanEngine, which the foreground service keeps alive) ----
    val scanOn get() = ScanEngine.on
    val scanInterval get() = ScanEngine.interval
    val scanMin get() = ScanEngine.minAgree
    val scanPanel get() = ScanEngine.panelSize
    val scanCoins get() = ScanEngine.coinCount
    fun chooseScanCoins(v: Int) = ScanEngine.chooseCoinCount(v)
    val scanStatusText get() = ScanEngine.status
    val scanSymbols get() = ScanEngine.symbols
    val scanCursor get() = ScanEngine.cursor
    val scanSignals get() = ScanEngine.signals
    val scanQueue get() = ScanEngine.queue
    val scanPopup: ScanSignal? get() = ScanEngine.queue.firstOrNull()

    private fun loadScan() { ScanEngine.bind(getApplication(), user?.uid ?: "none") }
    fun catchUpScan() = ScanEngine.catchUp()
    fun chooseScanInterval(iv: String) = ScanEngine.chooseInterval(iv)
    fun chooseScanMin(v: Int) = ScanEngine.chooseAgree(v)
    fun chooseScanPanel(v: Int) = ScanEngine.setPanel(v)
    fun toggleScan() = ScanEngine.toggle()
    fun scanFollow(id: String) = ScanEngine.follow(id)
    fun scanSkip() = ScanEngine.skip()
    fun scanOpenChart() {
        val sg = ScanEngine.takeFirst() ?: return
        openCoin(sg.symbol, Screen.Scanner)
    }

    fun dismissPopup() { popup = null }

    /** Opens the live chart of a coin from a popup, a notification or the alerts list. */
    fun openCoin(symbol: String, back: Screen = Screen.Alerts) {
        if (user == null) return
        popup = null
        open(Screen.Chart(chartStrategyId, symbol))
        returnTo = back
    }

    private var pendingSymbol: String? = null

    /** A notification was tapped. If login is still being restored, open the coin as soon as it is done. */
    fun openFromNotification(symbol: String) {
        if (user != null) openCoin(symbol) else pendingSymbol = symbol
    }

    fun isWatching(): Boolean {
        val c = chart
        return watches.any { it.symbol == c.symbol && it.interval == c.interval && it.strategyId == chartStrategyId }
    }

    /** Turns the alert for the open chart (coin + candle size + strategy or MIX) on or off. */
    fun toggleWatch() {
        val c = chart
        if (c.symbol.isEmpty()) return
        val w = Watch(c.symbol, c.interval, chartStrategyId)
        saveWatches(if (isWatching()) watches.filter { it != w } else watches + w)
    }

    fun removeWatch(w: Watch) = saveWatches(watches.filter { it != w })

    private fun saveWatches(list: List<Watch>) {
        watches = list
        AlertStore.setWatches(getApplication(), list)
        MonitorService.sync(getApplication())
    }

    fun setUnusual(on: Boolean) {
        unusualOn = on
        AlertStore.setUnusualOn(getApplication(), on)
        MonitorService.sync(getApplication())
    }

    fun loadAdmin() {
        if (user?.owner != true) return
        adminBusy = true
        viewModelScope.launch {
            try { adminUsers = Admin.list() } catch (e: Exception) { adminMessage = "Could not load the list. Check the rules and internet." }
            adminBusy = false
        }
    }

    fun adminCreate(username: String, password: String, days: Int?) {
        if (user?.owner != true || adminBusy) return
        adminBusy = true
        adminMessage = null
        viewModelScope.launch {
            try {
                Admin.create(getApplication(), username, password, days)
                created = username.trim() to password
                adminUsers = Admin.list()
            } catch (e: AuthException) {
                adminMessage = e.message
            } catch (e: Exception) {
                adminMessage = "Could not save. Check the Firestore rules and internet."
            }
            adminBusy = false
        }
    }

    fun adminAction(block: suspend () -> Unit) {
        if (user?.owner != true || adminBusy) return
        adminBusy = true
        adminMessage = null
        viewModelScope.launch {
            try { block(); adminUsers = Admin.list() } catch (e: Exception) { adminMessage = "That did not work. Try again." }
            adminBusy = false
        }
    }

    fun dismissCreated() { created = null }

    fun loadCoins() {
        coinsLoading = true
        coinsError = null
        viewModelScope.launch {
            try {
                coins = Binance.coins()
            } catch (e: Exception) {
                coinsError = "Could not load the coin list. Check the internet and try again."
            }
            coinsLoading = false
        }
    }

    fun setInterval(interval: String) {
        val s = screen as? Screen.Chart ?: return
        startChart(s.strategyId, s.symbol, interval)
    }

    fun resolve(id: Int): Strategy =
        if (id >= 1000) combos.firstOrNull { it.id == id } ?: Strategies.byId(1) else Strategies.byId(id)

    fun selectStrategy(id: Int) {
        val s = screen as? Screen.Chart ?: return
        chartStrategyId = id
        screen = s.copy(strategyId = id)
        recompute(force = true)
    }

    fun loadRanking() {
        ranking = null
        val snapshot = synchronized(this) { ArrayList(buffer) }
        val strategies = Strategies.all + combos
        viewModelScope.launch(Dispatchers.Default) { ranking = Ranking.rank(snapshot, strategies) }
    }

    fun saveCombo(ids: List<Int>, need: Int): Int {
        val id = (combos.maxOfOrNull { it.id } ?: 1000) + 1
        val combo = Combo(id, "MIX ${combos.size + 1}", ids, need)
        combos = combos + combo
        storeCombos()
        return id
    }

    fun deleteCombo(id: Int) {
        combos = combos.filter { it.id != id }
        storeCombos()
        if (chartStrategyId == id) selectStrategy(1)
    }

    private fun storeCombos() {
        val arr = JSONArray()
        for (c in combos) arr.put(JSONObject().put("id", c.id).put("name", c.name).put("need", c.need).put("ids", JSONArray(c.ids)))
        prefs.edit().putString("combos", arr.toString()).apply()
    }

    private fun loadCombos(): List<Combo> = try {
        val arr = JSONArray(prefs.getString("combos", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val ids = o.getJSONArray("ids")
            Combo(o.getInt("id"), o.getString("name"), List(ids.length()) { ids.getInt(it) }, o.getInt("need"))
        }
    } catch (e: Exception) { emptyList() }

    private fun startChart(strategyId: Int, symbol: String, interval: String) {
        stopChart()
        chartStrategyId = strategyId
        chart = ChartState(symbol = symbol, interval = interval, loading = true)
        chartJob = viewModelScope.launch {
            try {
                val data = Binance.candles(symbol, interval, 500)
                buffer = ArrayList(data)
                recompute(force = true)
                live = LiveKline(symbol, interval, { candle, closed ->
                    synchronized(this@MainVM) {
                        val last = buffer.lastOrNull()
                        if (last != null && last.time == candle.time) buffer[buffer.size - 1] = candle
                        else if (last == null || candle.time > last.time) { buffer.add(candle); if (buffer.size > 1000) buffer.removeAt(0) }
                    }
                    recompute(force = closed)
                }, { ok -> chart = ChartState(chart.symbol, chart.interval, chart.candles, chart.result, chart.summary, chart.loading, chart.error, ok) }).also { it.start() }
            } catch (e: Exception) {
                chart = ChartState(symbol = symbol, interval = interval, loading = false, error = "Could not load the chart. Check the internet.")
            }
        }
    }

    private fun recompute(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCompute < 700) return
        lastCompute = now
        val snapshot = synchronized(this) { ArrayList(buffer) }
        val result = resolve(chartStrategyId).run(snapshot)
        val summary = Signals.summarize(snapshot, result.signals)
        val old = chart
        chart = ChartState(old.symbol, old.interval, snapshot, result, summary, false, null, old.live)
    }

    private fun stopChart() {
        chartJob?.cancel()
        live?.stop()
        live = null
    }

    override fun onCleared() {
        stopChart()
    }
}
