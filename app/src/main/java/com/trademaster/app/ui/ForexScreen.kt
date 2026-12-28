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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Forex
import com.trademaster.app.engine.TStatus
import com.trademaster.app.engine.Timed
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
private fun Cx(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

private fun px(v: Double) = if (v.isNaN()) "..." else if (v >= 20) String.format(Locale.US, "%.3f", v) else String.format(Locale.US, "%.5f", v)

@Composable
fun ForexScreen(vm: MainVM, dayTrader: Boolean = false) {
    val fx = vm.forex
    var tab by remember { mutableStateOf(if (dayTrader) 1 else 0) }
    var query by remember { mutableStateOf("") }
    var stake by remember { mutableStateOf("10") }
    var expiry by remember { mutableStateOf(5) }
    var groups by remember { mutableStateOf(setOf("Major", "Minor", "Exotic")) }
    var note by remember { mutableStateOf<String?>(null) }
    val now by produceNow()
    LaunchedEffect(Unit) { fx.load(); if (dayTrader) fx.chooseInterval("30m") }
    LaunchedEffect(Unit) { while (true) { delay(15_000); fx.tick(); fx.refreshQuote(); fx.refreshOpenTradePrices() } }
    val acc = fx.account
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar(if (dayTrader) "> DAY TRADER" else "> FOREX", if (dayTrader) "Forex signals · 30M / 1H / 4H · demo and paper only" else "Currency pairs, time-based practice trades", onBack = { vm.back() })
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!dayTrader) Cx("TRADE", tab == 0, Hx.neon, Modifier.weight(1f)) { tab = 0 }
            Cx("SIGNALS", tab == 1, Hx.amber, Modifier.weight(1f)) { tab = 1 }
            Cx("RECORD", tab == 2, Hx.cyan, Modifier.weight(1f)) { tab = 2 }
            if (dayTrader) Cx("MT5 DEMO", tab == 3, Hx.cyan, Modifier.weight(1f)) { tab = 3 }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
            if (tab != 2 && tab != 3) {
                Panel(Modifier.fillMaxWidth()) {
                    Column {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it.uppercase().filter { c -> c.isLetter() }.take(7) }, singleLine = true,
                            textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("search pair (${Forex.pairs.size} pairs), e.g. EUR or JPY", Hx.dim, 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon, focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val list = Forex.pairs.filter { query.isEmpty() || it.code.contains(query) }
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (list.isEmpty()) T("No pair matches.", Hx.dim, 11.sp)
                            for (p in list) Cx(p.label, p.code == fx.pair, Hx.cyan) { fx.choosePair(p.code) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            when (tab) {
                0 -> {
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(Forex.pretty(fx.pair), Hx.text, 16.sp, bold = true, modifier = Modifier.weight(1f))
                                T(px(fx.price), Hx.neon, 18.sp, bold = true)
                            }
                            T("Balance (practice) $" + String.format(Locale.US, "%.2f", acc.balance), Hx.dim, 11.sp)
                            if (fx.dataNote.isNotEmpty()) T(fx.dataNote, Hx.amber, 9.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            T("EXPIRY (like IQ Option digital: 1, 5, 15 minutes)", Hx.dim, 10.sp)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (m in listOf(1, 5, 15)) Cx("$m min", expiry == m, Hx.cyan, Modifier.weight(1f)) { expiry = m }
                            }
                            Spacer(Modifier.height(8.dp))
                            T("PRACTICE STAKE (fake money, $)", Hx.dim, 10.sp)
                            OutlinedTextField(
                                value = stake, onValueChange = { stake = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, singleLine = true,
                                textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            T("PAYOUT % if you win (IQ Option shows its own for each asset)", Hx.dim, 10.sp)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (p in listOf(70, 80, 85, 90)) Cx("$p%", fx.payout == p, Hx.amber, Modifier.weight(1f)) { fx.choosePayout(p) }
                            }
                            T(String.format(Locale.US, "At %d%% payout you must win more than %.1f%% of trades just to break even. Below that you lose money over time.", fx.payout, Timed.breakEvenWinRate(fx.payout)), Hx.amber, 10.sp, modifier = Modifier.padding(top = 4.dp))
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HxButton("UP (CALL)", Hx.neon, modifier = Modifier.weight(1f)) { note = fx.trade(true, stake.toDoubleOrNull() ?: 0.0, expiry) }
                                HxButton("DOWN (PUT)", Hx.red, modifier = Modifier.weight(1f)) { note = fx.trade(false, stake.toDoubleOrNull() ?: 0.0, expiry) }
                            }
                            note?.let { T("! $it", Hx.amber, 11.sp, modifier = Modifier.padding(top = 4.dp)) }
                            T("Practice only. This app never connects to IQ Option and never places real trades.", Hx.dim, 9.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    val open = acc.trades.filter { it.status == TStatus.OPEN }
                    if (open.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        T("OPEN TRADES", Hx.cyan, 12.sp, bold = true)
                        for (t in open) {
                            val left = ((t.expiryTime - now) / 1000).coerceAtLeast(0)
                            val live = fx.tradePrices[t.pair]
                            val pip = if (t.pair.endsWith("JPY")) 0.01 else 0.0001
                            val movePips = live?.let { (it - t.entry) / pip * if (t.up) 1.0 else -1.0 }
                            val state = when { movePips == null -> "LOADING LIVE PRICE"; movePips > 0.05 -> "CURRENTLY IN PROFIT"; movePips < -0.05 -> "CURRENTLY IN LOSS"; else -> "NEAR BREAKEVEN" }
                            val stateColor = when { movePips == null -> Hx.amber; movePips > 0.05 -> Hx.neon; movePips < -0.05 -> Hx.red; else -> Hx.amber }
                            Panel(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    T(Forex.pretty(t.pair), Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f).clickable { vm.openForexChart(t.pair) })
                                    T(if (left > 0) String.format(Locale.US, "%d:%02d left", left / 60, left % 60) else "settling...", Hx.amber, 12.sp)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    T("${if (t.up) "UP / CALL" else "DOWN / PUT"}  ·  ${String.format(Locale.US, "%.2f", t.stake)}", if (t.up) Hx.neon else Hx.red, 10.sp, bold = true, modifier = Modifier.weight(1f))
                                    T(state, stateColor, 10.sp, bold = true)
                                }
                                T("Entry ${px(t.entry)}   Now ${live?.let { px(it) } ?: "updating..."}", Hx.dim, 10.sp)
                                T(if (movePips == null) "Live movement is loading..." else String.format(Locale.US, "Movement: %+.1f pips in your direction", movePips), stateColor, 11.sp, bold = true)
                                T("Payout ${t.payoutPct}% · tap pair name to open its live chart", Hx.dim, 9.sp)
                            }
                        }
                    }
                }
                1 -> {
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            T(if (dayTrader) "SIGNAL TIMEFRAME" else "CANDLE SIZE (also the natural expiry of the signal)", Hx.dim, 10.sp)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (i in (if (dayTrader) listOf("30m", "1h", "4h") else listOf("1m", "5m", "15m"))) Cx(i.uppercase(), fx.interval == i, Hx.cyan, Modifier.weight(1f)) { fx.chooseInterval(i) }
                            }
                            Spacer(Modifier.height(8.dp))
                            T(if (dayTrader) "AUTO SCAN · ${Forex.pairs.size} AVAILABLE PAIRS" else "PAIRS TO SCAN", Hx.dim, 10.sp)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Cx("ALL", groups.containsAll(setOf("Major", "Minor", "Exotic")), Hx.cyan, Modifier.weight(1f)) { groups = setOf("Major", "Minor", "Exotic") }
                                for (g in listOf("Major", "Minor", "Exotic")) Cx(g, g in groups, Hx.amber, Modifier.weight(1f)) { groups = if (g in groups) groups - g else groups + g }
                            }
                            Spacer(Modifier.height(8.dp))
                            T("How many of the voting strategies must agree", Hx.dim, 10.sp)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (m in listOf(60, 70, 80, 90)) Cx("$m%", fx.minAgree == m, Hx.amber, Modifier.weight(1f)) { fx.chooseAgree(m) }
                            }
                            Spacer(Modifier.height(10.dp))
                            HxButton(if (fx.scanning) "ANALYZING ALL PAIRS..." else if (dayTrader) "ANALYZE ALL" else "SCAN NOW", if (fx.scanning) Hx.dim else Hx.neon, enabled = !fx.scanning && groups.isNotEmpty()) { fx.scanNow(groups) }
                            if (fx.scanStatus.isNotEmpty()) T(fx.scanStatus, Hx.amber, 10.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    for ((rank, s) in fx.signals.withIndex()) {
                        Panel(Modifier.fillMaxWidth().padding(bottom = 6.dp), border = if (rank == 0) Hx.amber else if (s.up) Hx.neon else Hx.red) {
                            Column {
                                Row {
                                    T("${if (dayTrader) "#${rank + 1}  " else ""}${Forex.pretty(s.pair)}", Hx.text, 14.sp, bold = true, modifier = Modifier.weight(1f).clickable { vm.openForexChart(s.pair) })
                                    T(if (s.up) "UP (CALL)" else "DOWN (PUT)", if (s.up) Hx.neon else Hx.red, 13.sp, bold = true)
                                }
                                T("${s.consensusPct}% live strategy consensus · ${s.agree}/${s.voters} active voters · ${s.interval.uppercase()}", Hx.cyan, 10.sp, bold = true)
                                T("Entry/SL/TP use current price and 1.5× ATR risk (TP1 2R, TP2 3R).", Hx.dim, 9.sp)
                                T("ENTRY  ${px(s.price)}", Hx.text, 12.sp, bold = true)
                                T("STOP LOSS  ${px(s.stopLoss)}", Hx.red, 11.sp, bold = true)
                                T("TAKE PROFIT 1  ${px(s.takeProfit1)}", Hx.neon, 11.sp, bold = true)
                                T("TAKE PROFIT 2  ${px(s.takeProfit2)}", Hx.neon, 11.sp, bold = true)
                                Row(Modifier.padding(top = 6.dp)) {
                                    HxButton(if (dayTrader) "MT5 DEMO SETUP" else "OPEN PRACTICE TRADE", if (s.up) Hx.neon else Hx.red) {
                                        if (dayTrader) tab = 3 else {
                                            fx.choosePair(s.pair); expiry = s.interval.removeSuffix("m").toIntOrNull() ?: 5
                                            tab = 0
                                        }
                                    }
                                }
                            }
                        }
                    }
                    T("Ranking uses live strategy agreement, number of active voters and signal freshness. The percentage is NOT a verified win-rate or guaranteed accuracy. Historical accuracy needs enough completed paper-trade outcomes. Signals use closed candles; SL/TP are volatility estimates. Yahoo Finance quotes may be delayed and differ from MT5 broker prices.", Hx.dim, 9.sp)
                }
                3 -> {
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            T("MT5 DEMO ACCOUNT", Hx.cyan, 14.sp, bold = true)
                            T("STATUS: NOT CONNECTED", Hx.amber, 12.sp, bold = true)
                            T("1. Install the official MetaTrader 5 app. 2. Tap Manage Accounts / +. 3. Search your broker and choose Demo Account. 4. Register and keep the Login, Server and Investor password.", Hx.text, 11.sp)
                            T("For read-only account sync, Trading Master needs a secure MT5 broker/server bridge. The MT5 Android app does not expose a direct in-app account API for another Android app. This screen does not collect your MT5 password and does not claim a connection.", Hx.dim, 10.sp)
                            T("Never enter or share your MT5 master password here. Investor password is view-only; it cannot place trades.", Hx.amber, 10.sp, bold = true)
                            T("Official MT5 Demo setup guide: metatrader5.com → Android Help → Demo Account Opening.", Hx.cyan, 10.sp)
                        }
                    }
                }
                else -> {
                    val done = acc.trades.filter { it.status != TStatus.OPEN }
                    val wins = done.count { it.status == TStatus.WIN }; val losses = done.count { it.status == TStatus.LOSS }
                    val total = done.sumOf { it.pnl }
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            T("PRACTICE RECORD", Hx.cyan, 12.sp, bold = true)
                            T("Balance $" + String.format(Locale.US, "%.2f", acc.balance) + "   (start 1000)", Hx.text, 13.sp, bold = true)
                            T("${done.size} finished: $wins won, $losses lost, ${done.size - wins - losses} ties", Hx.dim, 11.sp)
                            if (wins + losses > 0) T(String.format(Locale.US, "Win rate %.0f%%   profit/loss %+.2f", wins * 100.0 / (wins + losses), total), if (total >= 0) Hx.neon else Hx.red, 12.sp, bold = true)
                            if (wins + losses in 1..29) T("Under 30 trades: too few to say anything.", Hx.amber, 10.sp)
                            T(String.format(Locale.US, "Break-even win rate at %d%% payout: %.1f%%", fx.payout, Timed.breakEvenWinRate(fx.payout)), Hx.dim, 10.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    for (t in done.take(60)) {
                        Panel(Modifier.fillMaxWidth().padding(bottom = 5.dp)) {
                            Row {
                                T("${Forex.pretty(t.pair)} ${if (t.up) "UP" else "DOWN"} ${t.expiryMin}m", Hx.text, 11.sp, bold = true, modifier = Modifier.weight(1f))
                                T("${t.status.name}  ${String.format(Locale.US, "%+.2f", t.pnl)}", when (t.status) { TStatus.WIN -> Hx.neon; TStatus.LOSS -> Hx.red; else -> Hx.dim }, 11.sp, bold = true)
                            }
                            T("entry ${px(t.entry)}  exit ${px(t.exit ?: Double.NaN)}", Hx.dim, 9.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            T(
                "Honest note: IQ Option time-based trades (binary / digital) pay a fixed profit if you are right and lose the whole stake if you are wrong, so most people lose over time. " +
                    "They are restricted or banned for retail clients in many countries. Prices here come from a free public source, not from IQ Option, so results are only approximate practice. " +
                    "Weekend OTC prices on IQ Option are generated by IQ Option itself and cannot be reproduced. Not financial advice.",
                Hx.dim, 9.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun produceNow(): androidx.compose.runtime.State<Long> {
    val s = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); s.longValue = System.currentTimeMillis() } }
    return remember { object : androidx.compose.runtime.State<Long> { override val value: Long get() = s.longValue } }
}
