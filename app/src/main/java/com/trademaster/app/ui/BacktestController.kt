package com.trademaster.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Binance
import com.trademaster.app.engine.Backtest
import com.trademaster.app.engine.BtResult
import com.trademaster.app.engine.Brain
import com.trademaster.app.engine.WalkForward
import com.trademaster.app.engine.WalkForwardReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs the backtest on real history. It never uses simulated prices. */
class BacktestController(private val scope: CoroutineScope) {
    var running by mutableStateOf(false); private set
    var progress by mutableStateOf(""); private set
    var result by mutableStateOf<BtResult?>(null); private set
    var walkForward by mutableStateOf<WalkForwardReport?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var interval by mutableStateOf("5m"); private set
    var count by mutableIntStateOf(3000); private set
    private var job: Job? = null

    fun chooseInterval(v: String) { interval = v }
    fun chooseCount(v: Int) { count = v }

    fun run(symbol: String, derivatives: Boolean) {
        if (running) return
        running = true; error = null; result = null; walkForward = null
        job = scope.launch {
            try {
                progress = "Downloading real ${interval} candles for ${symbol.removeSuffix("USDT")}..."
                val candles = Binance.candlesPaged(symbol, interval, count) { progress = "Downloaded $it of $count candles..." }
                if (candles.size < 800) { error = "Only ${candles.size} candles are available. At least 800 are needed."; running = false; return@launch }
                val spread = try {
                    Binance.bookTickers()[symbol]?.let { (it.second - it.first) / ((it.first + it.second) / 2) }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { null } ?: 0.0005
                val fee = if (derivatives) Brain.FEE_FUT else Brain.FEE_SPOT
                result = withContext(Dispatchers.Default) {
                    Backtest.run(symbol, interval, candles, fee, spread, Brain.SLIPPAGE) { done, total -> progress = "Testing strategy $done of $total on past data..." }
                }
                val base = result!!
                val pat = withContext(Dispatchers.Default) {
                    Backtest.runPatterns(candles, fee, spread, Brain.SLIPPAGE) { done, total -> progress = "Testing chart patterns ($done of $total steps)..." }
                }
                result = BtResult(base.symbol, base.interval, base.candles, base.fromTime, base.toTime, base.splitTime, base.costPct, base.strategies, base.byRegime, base.byFamily, base.topPicksOos, base.allOos, base.totalTrades, pat)
                walkForward = withContext(Dispatchers.Default) {
                    progress = "Running rolling walk-forward validation..."
                    WalkForward.run(candles) 
                }
                progress = "Done."
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                error = "Could not finish. Check your internet and try again."
            }
            running = false
        }
    }

    fun reset() { job?.cancel(); running = false; result = null; walkForward = null; error = null; progress = "" }
}
