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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Coin
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Bias
import com.trademaster.app.engine.TfAnalysis
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun pct(v: Double) = String.format(Locale.US, "%+.2f%%", v)
private fun chg(v: Double) = if (v >= 0) Hx.neon else Hx.red
private fun money(v: Double) = when {
    v >= 1e9 -> String.format(Locale.US, "$%.2fB", v / 1e9)
    v >= 1e6 -> String.format(Locale.US, "$%.1fM", v / 1e6)
    else -> String.format(Locale.US, "$%.0fK", v / 1e3)
}

@Composable
private fun Tile(code: String, title: String, sub: String, color: Color, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val c = if (enabled) color else Hx.dim
    Column(
        modifier
            .border(1.2.dp, c.copy(alpha = if (enabled) 0.8f else 0.35f), RoundedCornerShape(14.dp))
            .background(c.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(14.dp),
    ) {
        Box(Modifier.size(38.dp).border(1.5.dp, c, CircleShape).background(c.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
            T(code, c, 13.sp, bold = true)
        }
        Spacer(Modifier.height(10.dp))
        T(title, if (enabled) Hx.text else Hx.dim, 14.sp, bold = true)
        Spacer(Modifier.height(3.dp))
        T(sub, Hx.dim, 11.sp)
    }
}

@Composable
fun HubScreen(vm: MainVM) {
    Box(Modifier.fillMaxSize()) {
        MatrixRain(strength = 0.18f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("> CRYPTO DESK", Hx.neon, 22.sp, bold = true)
                    T("${vm.user?.username ?: "?"}${if (vm.user?.owner == true) "  [OWNER]" else ""}  |  Binance spot data", Hx.dim, 11.sp)
                }
                T("MARKETS", Hx.cyan, 12.sp, bold = true, modifier = Modifier.clickable { vm.back() }.padding(8.dp))
            }
            Spacer(Modifier.height(12.dp))
            // live prices strip
            val strip = listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT").mapNotNull { s -> vm.coins.firstOrNull { it.symbol == s } }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (strip.isEmpty()) T(if (vm.coinsError != null) "prices unavailable" else "loading prices...", Hx.dim, 12.sp)
                for (c in strip) Column(
                    Modifier.border(1.dp, Hx.line, RoundedCornerShape(8.dp)).background(Hx.panel.copy(alpha = 0.9f), RoundedCornerShape(8.dp))
                        .clickable { vm.openCoin(c.symbol, Screen.Hub) }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    T(c.base, Hx.dim, 11.sp, bold = true)
                    T(fmtPrice(c.price), Hx.text, 13.sp, bold = true)
                    T(pct(c.changePct), chg(c.changePct), 11.sp, bold = true)
                }
            }
            Spacer(Modifier.height(12.dp))
            T("DATA SOURCE", Hx.dim, 10.sp)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, f) in listOf("SPOT" to false, "FUTURES" to true)) {
                    val on = vm.futuresData == f
                    Box(
                        Modifier.weight(1f).border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(8.dp))
                            .background(if (on) Hx.neon.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { vm.chooseDataSource(f) }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { T(label, if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
                }
            }
            T("Charts, scanner, bot, backtests and paper prices follow this switch. Binance USDT perpetual futures data = real futures prices and coins.", Hx.dim, 9.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(16.dp))
            T("TOOLS", Hx.cyan, 12.sp, bold = true)
            Spacer(Modifier.height(8.dp))
            Tile("AI", "TRADING MASTER AI BOT", "Your AI market analyst: picks coins, reads charts, answers BUY / SELL / WAIT with reasons", Hx.neon, Modifier.fillMaxWidth()) { vm.open(Screen.Bot) }
            Spacer(Modifier.height(10.dp))
            Tile("MAI", "Modern AI Signal", "Adaptive family-weighted signals for Crypto + Forex. Explains market regime, confluence and risk. Paper mode only.", Hx.cyan, Modifier.fillMaxWidth()) { vm.open(Screen.ModernAiSignal) }
            Spacer(Modifier.height(10.dp))
            Tile("SN", "SNIPER TRADING", "Strict 5/5 Forex signals • Near Miss is NO TRADE • background scan settings", Hx.amber, Modifier.fillMaxWidth()) { vm.open(Screen.SniperSettings) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("CH", "Charts & Signals", "70 strategies, live chart, TP/SL record", Hx.neon, Modifier.weight(1f)) { vm.open(Screen.StrategyList) }
                Tile("MA", "Market Analysis", "Trend, candles, RSI, MACD on 1m / 5m / 15m + 1h", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.Analysis) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("MK", "Market Overview", "Top gainers, losers and volume", Hx.amber, Modifier.weight(1f)) { vm.open(Screen.Overview) }
                Tile("AL", "Alerts", "Unusual volume + ${vm.watches.size} coin alert(s)", Hx.red, Modifier.weight(1f)) { vm.open(Screen.Alerts) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("SC", "Signal Scanner", "Radar finds signals with TP/SL. Follow and track results", Hx.amber, Modifier.weight(1f)) { vm.open(Screen.Scanner) }
                Tile("PT", "Paper Trading", "Practice Spot + Futures with fake money", Hx.neon, Modifier.weight(1f)) { vm.open(Screen.Paper) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("BT", "Backtest Lab", "Test all 70 strategies on real past data, after costs", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.Backtest) }
                Tile("PA", "Patterns + Price Action", "Head and Shoulders, triangles, Order Block, Fair Value Gap", Hx.amber, Modifier.weight(1f)) { vm.open(Screen.Patterns) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("RC", "Strategy Records", "Leaderboard: which strategy hit the most TP", Hx.neon, Modifier.weight(1f)) { vm.open(Screen.Records) }
                Spacer(Modifier.weight(1f))
            }
            if (vm.user?.owner == true) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("AD", "Admin Panel", "Make IDs, set time limits, switch off", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.Admin) }
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(16.dp))
            T("Signals and analysis are educational. Nothing here is advice and nothing is guaranteed. Short-term moves are unpredictable.", Hx.dim, 10.sp)
        }
    }
}

@Composable
fun OverviewScreen(vm: MainVM) {
    var tab by remember { mutableStateOf(0) }
    val all = vm.coins.filter { it.quoteVolume >= 1_000_000 }
    val list: List<Coin> = when (tab) {
        0 -> all.sortedByDescending { it.changePct }
        1 -> all.sortedBy { it.changePct }
        else -> vm.coins.sortedByDescending { it.quoteVolume }
    }.take(50)
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> MARKET OVERVIEW", "24h change, coins with at least $1M volume", onBack = { vm.back() })
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((i, name) in listOf("GAINERS", "LOSERS", "VOLUME").withIndex()) {
                val on = tab == i
                Box(
                    Modifier.weight(1f).border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(8.dp))
                        .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(8.dp))
                        .clickable { tab = i }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { T(name, if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (vm.coins.isEmpty()) T(vm.coinsError ?: "loading...", Hx.dim, 13.sp, modifier = Modifier.padding(16.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(list, key = { _, c -> c.symbol }) { i, c ->
                Row(
                    Modifier.fillMaxWidth().border(1.dp, Hx.line, RoundedCornerShape(8.dp)).background(Hx.panel.copy(alpha = 0.9f), RoundedCornerShape(8.dp))
                        .clickable { vm.openCoin(c.symbol, Screen.Overview) }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("${i + 1}", Hx.dim, 12.sp, modifier = Modifier.width(30.dp))
                    Column(Modifier.weight(1f)) {
                        T(c.base, Hx.text, 15.sp, bold = true)
                        T("vol ${money(c.quoteVolume)}", Hx.dim, 10.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        T(fmtPrice(c.price), Hx.text, 13.sp)
                        T(pct(c.changePct), chg(c.changePct), 13.sp, bold = true)
                    }
                }
            }
        }
    }
}

private val ANALYSIS_TF = listOf("1m" to "1 MINUTE", "5m" to "5 MINUTES", "15m" to "15 MINUTES")

private fun biasColor(b: Bias) = when (b) { Bias.BULLISH -> Hx.neon; Bias.BEARISH -> Hx.red; Bias.NEUTRAL -> Hx.amber; Bias.INSUFFICIENT -> Hx.dim }

@Composable
fun AnalysisScreen(vm: MainVM) {
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    val tfmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    // refresh every 30 s while this screen is open
    LaunchedEffect(Unit) { while (true) { delay(30_000); vm.loadAnalysis() } }
    val sel = vm.analysis[vm.analysisInterval]
    val hour = vm.analysis["1h"]
    val symbols = (if (vm.coins.isEmpty()) listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT", "DOGEUSDT") else vm.coins.take(24).map { it.symbol })
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> MARKET ANALYSIS", "Real Binance candles. Educational reading, not advice.", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            CoinPicker(vm, vm.analysisSymbol, Hx.cyan) { vm.pickAnalysisCoin(it) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((iv, label) in ANALYSIS_TF) {
                    val on = iv == vm.analysisInterval
                    Box(
                        Modifier.weight(1f).border(1.5.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(8.dp))
                            .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { vm.pickAnalysisTime(iv) }.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { T(label, if (on) Hx.neon else Hx.dim, 11.sp, bold = true) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(
                    when {
                        vm.analysisBusy -> "loading real candles..."
                        vm.analysisFetchedAt > 0 -> "Data: Binance, closed candles only. Updated ${tfmt.format(Date(vm.analysisFetchedAt))}"
                        else -> ""
                    },
                    Hx.dim, 10.sp, modifier = Modifier.weight(1f),
                )
                T("REFRESH", Hx.cyan, 12.sp, bold = true, modifier = Modifier.clickable { vm.loadAnalysis() }.padding(8.dp))
            }
            vm.analysisError?.let { T("! $it", Hx.red, 12.sp, modifier = Modifier.padding(vertical = 6.dp)) }

            if (sel == null) {
                if (!vm.analysisBusy) T("No data yet.", Hx.dim, 12.sp)
            } else {
                val c = biasColor(sel.bias)
                Panel(Modifier.fillMaxWidth(), border = c) {
                    Column {
                        T("${vm.analysisSymbol.removeSuffix("USDT")} / USDT  |  ${ANALYSIS_TF.first { it.first == sel.interval }.second}", Hx.dim, 11.sp)
                        Spacer(Modifier.height(4.dp))
                        T(sel.bias.label, c, 26.sp, bold = true)
                        if (sel.dataOk) {
                            T("Evidence: ${sel.evidence}   Score ${sel.score} / ${sel.maxScore}", Hx.text, 12.sp, bold = true)
                            T("Evidence shows how many signs agree. It is not a probability of winning.", Hx.dim, 10.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        T("Price ${fmtPrice(sel.price)}", Hx.text, 16.sp, bold = true)
                        T("Last closed candle ${fmt.format(Date(sel.candleTime))}", Hx.dim, 10.sp)
                        T("Data quality: ${sel.quality}", if (sel.dataOk) Hx.dim else Hx.amber, 10.sp)
                    }
                }
                if (sel.highVolatility) {
                    Spacer(Modifier.height(8.dp))
                    T("! WARNING: volatility is unusually high right now.", Hx.amber, 12.sp, bold = true)
                }
                // multi timeframe
                Spacer(Modifier.height(12.dp))
                T("ALL TIMEFRAMES", Hx.cyan, 12.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (iv in listOf("1m", "5m", "15m", "1h")) {
                            val a = vm.analysis[iv] ?: continue
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(iv, Hx.dim, 12.sp, bold = true, modifier = Modifier.width(40.dp))
                                T(a.bias.label, biasColor(a.bias), 12.sp, bold = true, modifier = Modifier.weight(1f))
                                if (a.dataOk) T("${a.score}/${a.maxScore}", Hx.dim, 11.sp)
                            }
                        }
                    }
                }
                if (hour != null && hour.dataOk && sel.dataOk && sel.interval != "1h") {
                    val ht = hour.trend
                    val dir = if (sel.bias == Bias.BULLISH) 1 else if (sel.bias == Bias.BEARISH) -1 else 0
                    Spacer(Modifier.height(6.dp))
                    when {
                        dir != 0 && ht != 0 && dir != ht -> T("! Conflict: the ${sel.interval} chart leans ${if (dir == 1) "bullish" else "bearish"} but the 1h trend is ${if (ht == 1) "up" else "down"}. Treat with extra caution.", Hx.amber, 12.sp, bold = true)
                        dir != 0 && dir == ht -> T("The 1h trend agrees with the ${sel.interval} chart.", Hx.neon, 12.sp)
                        else -> T("1h trend: ${when (ht) { 1 -> "up"; -1 -> "down"; else -> "mixed" }}.", Hx.dim, 12.sp)
                    }
                }
                if (sel.dataOk) {
                    Spacer(Modifier.height(12.dp))
                    T("INDICATOR PANEL", Hx.cyan, 12.sp, bold = true)
                    Spacer(Modifier.height(6.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (r in sel.readings) {
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(Modifier.padding(top = 4.dp, end = 8.dp).size(9.dp).background(when (r.state) { 1 -> Hx.neon; -1 -> Hx.red; else -> Hx.dim }, CircleShape))
                                    Column(Modifier.weight(1f)) {
                                        Row {
                                            T(r.name, Hx.text, 12.sp, bold = true, modifier = Modifier.weight(1f))
                                            T(r.value, when (r.state) { 1 -> Hx.neon; -1 -> Hx.red; else -> Hx.text }, 12.sp, bold = true)
                                        }
                                        T(r.note, Hx.dim, 10.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (sel.patterns.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        T("CANDLE PATTERNS (last 4 candles)", Hx.cyan, 12.sp, bold = true)
                        Spacer(Modifier.height(6.dp))
                        Panel(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (p in sel.patterns) T(
                                    "${p.name}  -  ${if (p.barsAgo == 0) "latest candle" else "${p.barsAgo} candle(s) ago"}  -  " +
                                        (if (p.dir == 0) "neutral" else if (p.confirmed) "confirmed" else "NOT confirmed yet"),
                                    when { p.dir == 0 -> Hx.dim; !p.confirmed -> Hx.amber; p.dir == 1 -> Hx.neon; else -> Hx.red }, 11.sp,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    T("WHY", Hx.cyan, 12.sp, bold = true)
                    Spacer(Modifier.height(6.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (sel.reasons.isEmpty()) T("No clear reasons for either side.", Hx.dim, 11.sp)
                            for (r in sel.reasons) T("+ $r", Hx.text, 11.sp)
                        }
                    }
                    if (sel.conflicts.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        T("CONFLICTS AND WARNINGS", Hx.amber, 12.sp, bold = true)
                        Spacer(Modifier.height(6.dp))
                        Panel(Modifier.fillMaxWidth(), border = Hx.amber.copy(alpha = 0.6f)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (r in sel.conflicts) T("! $r", Hx.amber, 11.sp) }
                        }
                    }
                } else {
                    Spacer(Modifier.height(8.dp))
                    for (r in sel.reasons) T(r, Hx.amber, 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                HxButton("OPEN LIVE CHART + STRATEGIES", Hx.cyan) { vm.openCoin(vm.analysisSymbol, Screen.Analysis) }
            }
            Spacer(Modifier.height(12.dp))
            T(
                "How to read this: a rule-based reading of closed candles. Backtested accuracy is not measured yet, so no win percentage is shown. " +
                    "Very short moves (1 to 15 minutes) are unpredictable and can reverse at once. This is not financial advice. Practice only; the app places no real orders.",
                Hx.dim, 10.sp,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
