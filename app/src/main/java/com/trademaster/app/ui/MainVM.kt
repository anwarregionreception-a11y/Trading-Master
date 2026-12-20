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
import com.trademaster.app.alerts.MonitorService
import com.trademaster.app.alerts.Notifier
import com.trademaster.app.alerts.Watch
import com.trademaster.app.data.Admin
import com.trademaster.app.data.Auth
import com.trademaster.app.data.ManagedUser
import com.trademaster.app.data.AuthException
import com.trademaster.app.data.Binance
import com.trademaster.app.data.Coin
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
    data object Paper : Screen
    data object Scanner : Screen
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

    init {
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
        scanJob?.cancel(); evalJob?.cancel(); scanOn = false; scanQueue = emptyList(); scanSignals = emptyList()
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
        if (s !is Screen.Paper) paperJob?.cancel()
        screen = s
        if (s is Screen.CoinList && coins.isEmpty() && !coinsLoading) loadCoins()
        if (s is Screen.Admin) loadAdmin()
        if (s is Screen.Alerts) recentAlerts = AlertBus.recent.toList()
        if ((s is Screen.Overview || s is Screen.Hub) && coins.isEmpty() && !coinsLoading) loadCoins()
        if (s is Screen.Paper) startPaper()
        if (s is Screen.Analysis) { if (coins.isEmpty() && !coinsLoading) loadCoins(); loadAnalysis() }
        if (s is Screen.Chart) startChart(s.strategyId, s.symbol, chart.interval.takeIf { chart.symbol == s.symbol } ?: "15m")
    }

    fun back() {
        when (val s = screen) {
            Screen.Admin, Screen.Alerts, Screen.Overview, Screen.Analysis, Screen.Paper, Screen.Scanner -> open(Screen.Hub)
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
                var a = paper
                for (k in Binance.candlesSince(sym, iv, from)) {
                    if (k.time < from) continue
                    a = Paper.tick(a, sym, k.high, k.low, k.time)
                }
                savePaper(Paper.stamp(a, sym, System.currentTimeMillis()))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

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

    // ---- signal scanner ----
    var scanOn by mutableStateOf(false)
        private set
    var scanInterval by mutableStateOf("5m")
        private set
    var scanMin by mutableIntStateOf(60)
        private set
    var scanStatusText by mutableStateOf("Scanner is off")
        private set
    var scanSymbols by mutableStateOf<List<String>>(emptyList())
        private set
    var scanCursor by mutableIntStateOf(0)
        private set
    var scanSignals by mutableStateOf<List<ScanSignal>>(emptyList())
        private set
    var scanQueue by mutableStateOf<List<ScanSignal>>(emptyList())
        private set
    val scanPopup: ScanSignal? get() = scanQueue.firstOrNull()
    private var scanJob: Job? = null
    private var evalJob: Job? = null

    private fun saveScan() = ScanStore.save(getApplication(), user?.uid ?: "none", scanSignals)

    private fun loadScan() {
        scanSignals = ScanStore.load(getApplication(), user?.uid ?: "none")
        scanInterval = prefs.getString("scan_iv", "5m") ?: "5m"
        scanMin = prefs.getInt("scan_min", 60)
        evalJob?.cancel()
        evalJob = viewModelScope.launch {
            catchUpScan()
            while (true) {
                kotlinx.coroutines.delay(5000)
                val open = scanSignals.filter { it.status == ScanStatus.OPEN }
                if (open.isEmpty()) continue
                try {
                    val pr = Binance.prices(open.map { it.symbol }.toSet())
                    val now = System.currentTimeMillis()
                    applyScan { sg -> val px = pr[sg.symbol]; if (px != null) Scan.apply(sg, px, px, now) else sg }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {}
            }
        }
        if (prefs.getBoolean("scan_on", false)) startScan()
    }

    private fun applyScan(f: (ScanSignal) -> ScanSignal) {
        val next = scanSignals.map { if (it.status == ScanStatus.OPEN) f(it) else it }
        if (next != scanSignals) { scanSignals = next; saveScan() }
    }

    /** Looks at the real candles since each open signal was found, so a hit while the app was closed is not missed. */
    fun catchUpScan() {
        viewModelScope.launch { catchUpScanNow() }
    }

    private suspend fun catchUpScanNow() {
        val open = scanSignals.filter { it.status == ScanStatus.OPEN }
        for (g in open.groupBy { it.symbol to it.interval }) {
            val (sym, iv) = g.key
            val step = Scan.intervalMs[iv] ?: continue
            try {
                val from = g.value.minOf { it.time } + step
                val candles = Binance.candlesSince(sym, iv, from)
                val ids = g.value.map { it.id }.toSet()
                val now = System.currentTimeMillis()
                var list = scanSignals
                for (k in candles) {
                    if (k.time < from) continue
                    list = list.map { if (it.id in ids && it.status == ScanStatus.OPEN && k.time >= it.time + step) Scan.apply(it, k.high, k.low, k.time + step) else it }
                }
                list = list.map { if (it.id in ids) Scan.apply(it, Double.NaN, Double.NaN, now) else it }
                if (list != scanSignals) { scanSignals = list; saveScan() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    fun chooseScanInterval(iv: String) {
        scanInterval = iv; prefs.edit().putString("scan_iv", iv).apply()
    }

    fun chooseScanMin(v: Int) {
        scanMin = v; prefs.edit().putInt("scan_min", v).apply()
    }

    fun toggleScan() { if (scanOn) stopScan() else startScan() }

    private fun startScan() {
        scanOn = true
        prefs.edit().putBoolean("scan_on", true).apply()
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            while (true) {
                try { scanCycle() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { scanStatusText = "Could not reach the market. Trying again..." }
                kotlinx.coroutines.delay(20_000)
            }
        }
    }

    private fun stopScan() {
        scanOn = false
        prefs.edit().putBoolean("scan_on", false).apply()
        scanJob?.cancel()
        scanStatusText = "Scanner is off"
    }

    private suspend fun scanCycle() {
        if (coins.isEmpty()) coins = Binance.coins()
        val targets = coins.filter { it.quoteVolume >= 5_000_000 }.take(30).map { it.symbol }
        scanSymbols = targets
        val iv = scanInterval
        val step = Scan.intervalMs[iv] ?: return
        for ((i, sym) in targets.withIndex()) {
            if (!scanOn || iv != scanInterval) return
            scanCursor = i
            scanStatusText = "Scanning ${sym.removeSuffix("USDT")} on $iv  (${i + 1}/${targets.size})"
            try {
                val raw = Binance.candles(sym, iv, 300)
                val a = kotlinx.coroutines.withContext(Dispatchers.Default) { Analyzer.analyze(iv, raw) }
                if (a.dataOk && (a.bias == Bias.BULLISH || a.bias == Bias.BEARISH)) {
                    val now = System.currentTimeMillis()
                    val sg = Scan.make(a, sym, now)
                    val recent = scanSignals.any { it.symbol == sym && it.interval == iv && (it.id == sg?.id || now - it.found < 10 * step) }
                    if (sg != null && sg.confirm >= scanMin && !recent) addScan(sg)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {}
            kotlinx.coroutines.delay(150)
        }
        scanStatusText = "Scan finished. Next scan in a few seconds."
    }

    private fun addScan(sg: ScanSignal) {
        scanSignals = (listOf(sg) + scanSignals).take(500)
        saveScan()
        if (AlertBus.foreground) {
            scanQueue = scanQueue + sg
            if (scanQueue.size == 1) Notifier.warning(getApplication())
        } else {
            AlertBus.emit(AlertEvent(sg.symbol, "${if (sg.side == com.trademaster.app.engine.Side.BUY) "BUY" else "SELL"} SIGNAL: ${sg.symbol.removeSuffix("USDT")}",
                "${sg.interval}: entry ${com.trademaster.app.data.fmtPrice(sg.entry)}, TP ${com.trademaster.app.data.fmtPrice(sg.tp)}, SL ${com.trademaster.app.data.fmtPrice(sg.sl)}. Confirmation ${sg.confirm}%.",
                if (sg.side == com.trademaster.app.engine.Side.BUY) "BUY" else "SELL"))
            Notifier.alert(getApplication(), AlertEvent(sg.symbol, "${if (sg.side == com.trademaster.app.engine.Side.BUY) "BUY" else "SELL"} SIGNAL: ${sg.symbol.removeSuffix("USDT")}",
                "${sg.interval}: entry ${com.trademaster.app.data.fmtPrice(sg.entry)}, TP ${com.trademaster.app.data.fmtPrice(sg.tp)}, SL ${com.trademaster.app.data.fmtPrice(sg.sl)}. Confirmation ${sg.confirm}%.",
                if (sg.side == com.trademaster.app.engine.Side.BUY) "BUY" else "SELL"))
        }
    }

    private fun nextPopup() {
        scanQueue = scanQueue.drop(1)
        if (scanQueue.isNotEmpty()) Notifier.warning(getApplication())
    }

    fun scanFollow(id: String) {
        scanSignals = scanSignals.map { if (it.id == id) it.copy(followed = true) else it }
        saveScan()
        if (scanQueue.firstOrNull()?.id == id) nextPopup()
    }

    fun scanSkip() { if (scanQueue.isNotEmpty()) nextPopup() }

    fun scanOpenChart() {
        val sg = scanQueue.firstOrNull() ?: return
        nextPopup()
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
