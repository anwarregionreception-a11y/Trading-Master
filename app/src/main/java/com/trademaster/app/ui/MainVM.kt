package com.trademaster.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trademaster.app.data.Auth
import com.trademaster.app.data.AuthException
import com.trademaster.app.data.Binance
import com.trademaster.app.data.Coin
import com.trademaster.app.data.LiveKline
import com.trademaster.app.data.UserInfo
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.Signal
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.Strategy
import com.trademaster.app.engine.StrategyResult
import com.trademaster.app.engine.Summary
import com.trademaster.app.engine.Signals
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Login : Screen
    data object Market : Screen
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

    private var live: LiveKline? = null
    private var chartJob: Job? = null
    private var buffer = ArrayList<Candle>()
    private var lastCompute = 0L

    init {
        viewModelScope.launch {
            val u = Auth.restore()
            if (u != null) { user = u; screen = Screen.Market }
            restoring = false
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
        Auth.logout()
        user = null
        screen = Screen.Login
    }

    fun clearMessage() { message = null }
    fun say(text: String) { message = text }

    fun open(s: Screen) {
        if (s !is Screen.Chart) stopChart()
        screen = s
        if (s is Screen.CoinList && coins.isEmpty() && !coinsLoading) loadCoins()
        if (s is Screen.Chart) startChart(s.strategyId, s.symbol, chart.interval.takeIf { chart.symbol == s.symbol } ?: "15m")
    }

    fun back() {
        when (val s = screen) {
            is Screen.Chart -> open(Screen.CoinList(s.strategyId))
            is Screen.CoinList -> open(Screen.StrategyList)
            Screen.StrategyList -> open(Screen.Market)
            else -> {}
        }
    }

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

    private fun strategy(id: Int): Strategy = Strategies.byId(id)

    private fun startChart(strategyId: Int, symbol: String, interval: String) {
        stopChart()
        chart = ChartState(symbol = symbol, interval = interval, loading = true)
        chartJob = viewModelScope.launch {
            try {
                val data = Binance.candles(symbol, interval, 500)
                buffer = ArrayList(data)
                recompute(strategyId, force = true)
                live = LiveKline(symbol, interval, { candle, closed ->
                    synchronized(this@MainVM) {
                        val last = buffer.lastOrNull()
                        if (last != null && last.time == candle.time) buffer[buffer.size - 1] = candle
                        else if (last == null || candle.time > last.time) { buffer.add(candle); if (buffer.size > 1000) buffer.removeAt(0) }
                    }
                    recompute(strategyId, force = closed)
                }, { ok -> chart = ChartState(chart.symbol, chart.interval, chart.candles, chart.result, chart.summary, chart.loading, chart.error, ok) }).also { it.start() }
            } catch (e: Exception) {
                chart = ChartState(symbol = symbol, interval = interval, loading = false, error = "Could not load the chart. Check the internet.")
            }
        }
    }

    private fun recompute(strategyId: Int, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCompute < 700) return
        lastCompute = now
        val snapshot = synchronized(this) { ArrayList(buffer) }
        val result = strategy(strategyId).run(snapshot)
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
