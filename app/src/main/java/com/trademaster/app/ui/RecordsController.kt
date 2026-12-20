package com.trademaster.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Binance
import com.trademaster.app.engine.Records
import com.trademaster.app.engine.StrategyRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Strategy leaderboard: how many TP and SL every strategy hit on real past candles of many coins. */
class RecordsController(private val scope: CoroutineScope) {
    var interval by mutableStateOf("15m")
        private set
    var coinCount by mutableIntStateOf(20)
        private set
    var running by mutableStateOf(false)
        private set
    var progress by mutableStateOf("")
        private set
    var rows by mutableStateOf<List<StrategyRecord>>(emptyList())
        private set
    var info by mutableStateOf("")
        private set
    /** 0 = most TP hits, 1 = best TP rate (only rows with enough finished trades). */
    var sortMode by mutableIntStateOf(0)
    private var job: Job? = null

    fun chooseInterval(v: String) { interval = v }
    fun chooseCount(v: Int) { coinCount = v }

    fun run(coins: List<String>, sourceLabel: String) {
        if (running) return
        running = true; rows = emptyList(); progress = "Downloading candles..."
        job = scope.launch {
            try {
                val list = coins.take(coinCount)
                val gate = Semaphore(6)
                val data = coroutineScope {
                    list.map { s -> async(Dispatchers.IO) { s to gate.withPermit { try { Binance.candles(s, interval, 1000).dropLast(1) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } } } }
                        .mapNotNull { val (s, c) = it.await(); if (c == null) null else s to c }.toMap()
                }
                if (data.isEmpty()) { progress = "Could not download data. Check internet."; running = false; return@launch }
                val res = withContext(Dispatchers.Default) { Records.build(data) { d, t -> progress = "Running 70 strategies... coin $d of $t" } }
                rows = res
                val bars = data.values.map { it.size }.average().toInt()
                info = "$sourceLabel data, ${data.size} coins, about $bars closed $interval candles each (past data, not live). Same rule for all: stop 1.5 x ATR, target 2x the stop."
                progress = ""
            } catch (e: CancellationException) { throw e } catch (e: Exception) { progress = "Something went wrong. Try again." }
            running = false
        }
    }
}
