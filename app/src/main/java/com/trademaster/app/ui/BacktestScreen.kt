package com.trademaster.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.engine.BtResult
import com.trademaster.app.engine.BtStats
import com.trademaster.app.engine.StratResult
import com.trademaster.app.engine.WalkForwardReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun r2(v: Double) = String.format(Locale.US, "%+.2fR", v)
private fun col(v: Double) = if (v > 0.02) Hx.neon else if (v < -0.02) Hx.red else Hx.dim

@Composable
private fun C4(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

@Composable
fun BacktestScreen(vm: MainVM) {
    val bt = vm.backtest
    val fmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.US) }
    var symbol by remember { mutableStateOf(vm.bot.symbol) }
    val symbols = if (vm.coins.isEmpty()) listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT") else vm.coins.take(14).map { it.symbol }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> BACKTEST LAB", "Real past data. Fees and slippage included.", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    T("COIN", Hx.dim, 10.sp)
                    CoinPicker(vm, symbol, Hx.cyan) { symbol = it }
                    Spacer(Modifier.height(8.dp))
                    T("CANDLE SIZE", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (iv in listOf("1m", "5m", "15m", "1h")) C4(iv, bt.interval == iv, Hx.neon, Modifier.weight(1f)) { bt.chooseInterval(iv) }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("HOW MUCH HISTORY (candles)", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in listOf(2000, 3000, 5000)) C4("$n", bt.count == n, Hx.neon, Modifier.weight(1f)) { bt.chooseCount(n) }
                    }
                    Spacer(Modifier.height(10.dp))
                    HxButton(if (bt.running) "RUNNING..." else "RUN BACKTEST", Hx.neon, enabled = !bt.running) { bt.run(symbol, vm.bot.derivatives) }
                    if (bt.progress.isNotEmpty()) T(bt.progress, Hx.cyan, 11.sp, modifier = Modifier.padding(top = 6.dp))
                    bt.error?.let { T("! $it", Hx.red, 11.sp, modifier = Modifier.padding(top = 4.dp)) }
                    T("Uses ${if (vm.bot.derivatives) "futures" else "spot"} fees from the AI Bot setting. Same rule for every strategy: stop 1.5 x ATR, target 2 x the stop.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            bt.result?.let { Results(it, fmt, bt.walkForward) }
            Spacer(Modifier.height(14.dp))
            T(
                "How to read this: R means the distance to the stop. +2R is a win, -1R a loss, after costs. Expectancy is the average R per trade. " +
                    "Past results do not promise future results. With 70 strategies tested, some will look good by luck. That is why only the out-of-sample part counts.",
                Hx.dim, 10.sp,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun Results(r: BtResult, fmt: SimpleDateFormat, walkForward: WalkForwardReport?) {
    Spacer(Modifier.height(12.dp))
    Panel(Modifier.fillMaxWidth(), border = Hx.cyan.copy(alpha = 0.6f)) {
        Column {
            T("${r.symbol.removeSuffix("USDT")} / USDT  ${r.interval}   ${r.candles} candles   ${r.totalTrades} trades in total", Hx.text, 12.sp, bold = true)
            T("${fmt.format(Date(r.fromTime))}  to  ${fmt.format(Date(r.toTime))}", Hx.dim, 10.sp)
            T("IN-SAMPLE (to choose): before ${fmt.format(Date(r.splitTime))}", Hx.dim, 10.sp)
            T("OUT-OF-SAMPLE (to judge): after that. Never used for choosing.", Hx.dim, 10.sp)
            T("Round-trip cost used: ${String.format(Locale.US, "%.3f", r.costPct)}% (fees + spread + slippage)", Hx.dim, 10.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    Panel(Modifier.fillMaxWidth(), border = Hx.amber.copy(alpha = 0.6f)) {
        Column {
            T("SELECTION TEST", Hx.amber, 12.sp, bold = true)
            if (r.topPicksOos != null && r.allOos != null) {
                T("The 10 strategies that looked best in-sample scored ${r2(r.topPicksOos)} per trade out-of-sample.", Hx.text, 11.sp)
                T("The average of all strategies out-of-sample: ${r2(r.allOos)} per trade.", Hx.text, 11.sp)
                T(
                    if (r.topPicksOos > r.allOos + 0.05) "Picking by past results helped a little on this data."
                    else "Picking by past results did NOT help on this data. Good past results are often luck.",
                    if (r.topPicksOos > r.allOos + 0.05) Hx.neon else Hx.amber, 11.sp, bold = true,
                )
            } else T("Not enough trades to run the test. Use more history.", Hx.dim, 11.sp)
        }
    }
    val judged = r.strategies.filter { it.outOfSample.n >= 10 }
    walkForward?.let { wf ->
        Spacer(Modifier.height(10.dp))
        Panel(Modifier.fillMaxWidth(), border = if (wf.hasEnoughEvidence) Hx.neon.copy(alpha = 0.6f) else Hx.amber.copy(alpha = 0.6f)) {
            Column {
                T("ROLLING WALK-FORWARD VALIDATION", Hx.cyan, 12.sp, bold = true)
                T("${wf.folds.size} chronological test windows; each window selected strategies using earlier candles only.", Hx.dim, 10.sp)
                T("Selected strategies: ${if (wf.selectedStrategyIds.isEmpty()) "none met the minimum training sample" else wf.selectedStrategyIds.joinToString()}", Hx.text, 10.sp)
                T("Selected set OOS: ${wf.aggregateOutOfSample.n} trades, ${r2(wf.aggregateOutOfSample.avgR)} average R, win ${wf.aggregateOutOfSample.winRate?.let { String.format(Locale.US, "%.1f%%", it) } ?: "-"}, PF ${wf.aggregateOutOfSample.profitFactor?.let { String.format(Locale.US, "%.2f", it) } ?: "-"}", Hx.text, 10.sp)
                T("All-strategy baseline OOS: ${wf.baselineOutOfSample.n} trades, ${r2(wf.baselineOutOfSample.avgR)} average R", Hx.dim, 10.sp)
                T(if (wf.hasEnoughEvidence) "Evidence threshold reached; still historical paper research, not a guarantee." else "INSUFFICIENT SAMPLE: need at least 3 folds and 30 selected-set OOS trades before treating this as meaningful evidence.", Hx.amber, 10.sp, bold = true)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    T("BEST OUT-OF-SAMPLE (at least 10 trades)", Hx.cyan, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (s in judged.sortedByDescending { it.outOfSample.avgR }.take(10)) Row(s) }
    if (judged.isEmpty()) T("No strategy has 10 out-of-sample trades yet. Use more history or a smaller candle size.", Hx.dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    T("WORST OUT-OF-SAMPLE", Hx.red, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { for (s in judged.sortedBy { it.outOfSample.avgR }.take(5)) Row(s) }
    Spacer(Modifier.height(10.dp))
    T("BY STRATEGY FAMILY (out-of-sample)", Hx.cyan, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((k, v) in r.byFamily.entries.sortedByDescending { it.value.avgR }) StatLine(k, v)
        }
    }
    Spacer(Modifier.height(10.dp))
    T("CHART PATTERNS (same history, confirmed breakouts only)", Hx.cyan, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.patterns.isEmpty()) T("No confirmed pattern appeared in this history.", Hx.dim, 11.sp)
            for ((k, v) in r.patterns.entries.sortedByDescending { it.value.second.n }) {
                val o = v.second
                Column {
                    Row {
                        T(k, Hx.text, 11.sp, bold = true, modifier = Modifier.weight(1f))
                        T(if (o.n == 0) "no out-of-sample trades" else "${o.n} trades  ${r2(o.avgR)}", if (o.n == 0) Hx.dim else col(o.avgR), 11.sp, bold = true)
                    }
                    T("in-sample ${v.first.n} trades ${r2(v.first.avgR)}${if (o.n in 1..29) "   (under 30 out-of-sample trades: weak evidence)" else ""}", Hx.dim, 9.sp)
                }
            }
            T("A pattern is traded at the candle where it is found, using only candles up to that point.", Hx.dim, 9.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    T("BY MARKET REGIME (all trades)", Hx.cyan, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Panel(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((k, v) in r.byRegime.entries.sortedByDescending { it.value.n }) StatLine(k, v)
        }
    }
}

@Composable
private fun StatLine(name: String, st: BtStats) {
    Row {
        T(name, Hx.text, 11.sp, modifier = Modifier.weight(1f))
        T("${st.n} trades  ${r2(st.avgR)}", col(st.avgR), 11.sp, bold = true)
    }
}

@Composable
private fun Row(s: StratResult) {
    val o = s.outOfSample
    Panel(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("${s.id}. ${s.name}", Hx.text, 12.sp, bold = true, modifier = Modifier.weight(1f))
                T(r2(o.avgR), col(o.avgR), 13.sp, bold = true)
            }
            T(s.family, Hx.dim, 9.sp)
            T(
                "OUT: ${o.n} trades, win ${o.winRate?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-"}, profit factor ${o.profitFactor?.let { String.format(Locale.US, "%.2f", it) } ?: "-"}, max drawdown ${String.format(Locale.US, "%.1fR", o.maxDrawdownR)}",
                Hx.dim, 10.sp,
            )
            T("IN:  ${s.inSample.n} trades, ${r2(s.inSample.avgR)} per trade${if (o.n < 30) "   (under 30 out-of-sample trades: weak evidence)" else ""}", Hx.dim, 10.sp)
        }
    }
}
