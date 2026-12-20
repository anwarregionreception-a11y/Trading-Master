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
import com.trademaster.app.data.Binance
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.ChartPattern
import com.trademaster.app.engine.ChartPatterns
import com.trademaster.app.engine.PStatus
import com.trademaster.app.engine.PriceAction
import com.trademaster.app.engine.PriceActionReport

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) Hx.neon.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
}

/** Chart patterns and price-action zones for one coin and one timeframe, from closed candles only. */
@Composable
fun PatternsScreen(vm: MainVM) {
    var symbol by remember { mutableStateOf(vm.bot.symbol) }
    var interval by remember { mutableStateOf("15m") }
    var patterns by remember { mutableStateOf<List<ChartPattern>>(emptyList()) }
    var pa by remember { mutableStateOf<PriceActionReport?>(null) }
    var price by remember { mutableStateOf(Double.NaN) }
    var status by remember { mutableStateOf("Loading...") }
    var reload by remember { mutableStateOf(0) }
    val symbols = if (vm.coins.isEmpty()) listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT") else vm.coins.take(14).map { it.symbol }
    LaunchedEffect(symbol, interval, reload) {
        status = "Loading..."
        try {
            val closed = Binance.candles(symbol, interval, 400).dropLast(1)   // last candle is still forming
            if (closed.size < 120) { status = "Not enough candles."; patterns = emptyList(); pa = null }
            else {
                price = closed.last().close
                patterns = ChartPatterns.detect(closed)
                pa = PriceAction.analyze(closed)
                status = "Based on ${closed.size} closed candles."
            }
        } catch (e: Exception) { status = "Could not load data. Check internet and tap refresh." }
    }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> PATTERNS + PRICE ACTION", "Chart patterns, order blocks, fair value gaps", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    T("COIN", Hx.dim, 10.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (s in symbols) Chip(s.removeSuffix("USDT"), s == symbol) { symbol = s }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("TIMEFRAME", Hx.dim, 10.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in listOf("1m", "3m", "5m", "15m", "1h", "4h")) Chip(i, i == interval) { interval = i }
                        Chip("Refresh", false) { reload++ }
                    }
                    Spacer(Modifier.height(6.dp))
                    T(status + if (!price.isNaN()) "  Last close ${fmtPrice(price)}" else "", Hx.dim, 10.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            T("CHART PATTERNS", Hx.cyan, 12.sp, bold = true)
            Spacer(Modifier.height(6.dp))
            if (patterns.isEmpty()) {
                Panel(Modifier.fillMaxWidth()) { T("No clear pattern right now. That is a normal result.", Hx.dim, 11.sp) }
            }
            for (p in patterns) {
                Panel(Modifier.fillMaxWidth(), border = if (p.status == PStatus.CONFIRMED) (if (p.dir > 0) Hx.neon else Hx.red) else Hx.line) {
                    Column {
                        Row {
                            T(p.name, Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f))
                            val label = if (p.status == PStatus.FORMING) "FORMING" else if (p.dir > 0) "CONFIRMED UP" else "CONFIRMED DOWN"
                            T(label, if (p.status == PStatus.FORMING) Hx.amber else if (p.dir > 0) Hx.neon else Hx.red, 11.sp, bold = true)
                        }
                        if (!p.level.isNaN()) T("Key level ${fmtPrice(p.level)}" + if (!p.target.isNaN()) "   Measured move to ${fmtPrice(p.target)}" else "", Hx.dim, 11.sp)
                        T("Rule: ${p.rule}", Hx.dim, 9.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            T("PRICE ACTION (hypothesis, not validated)", Hx.cyan, 12.sp, bold = true)
            Spacer(Modifier.height(6.dp))
            val r = pa
            if (r != null) {
                Panel(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T("Structure: ${r.structure}", Hx.text, 11.sp, bold = true)
                        T("${r.position} (${"%.0f".format(r.rangePct)}% of the last 100 candles range)", Hx.dim, 11.sp)
                        for (e in r.events) T(e, Hx.dim, 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (r.zones.isNotEmpty()) {
                    Panel(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            T("ZONES", Hx.dim, 10.sp)
                            for (z in r.zones) {
                                Row {
                                    T(z.kind, if (z.bullish) Hx.neon else Hx.red, 11.sp, bold = true, modifier = Modifier.weight(1f))
                                    T("${fmtPrice(z.low)} - ${fmtPrice(z.high)}" + if (z.touched) "  touched" else "", Hx.dim, 11.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                if (r.levels.isNotEmpty()) {
                    Panel(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            T("SUPPORT / RESISTANCE", Hx.dim, 10.sp)
                            for (l in r.levels) T("${if (l.support) "Support" else "Resistance"} ${fmtPrice(l.price)}  (${l.touches} touches)", if (l.support) Hx.neon else Hx.red, 11.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            T(
                "Honest note: these are fixed geometric rules on closed candles. A pattern or zone is a hypothesis, not a promise. " +
                    "Open Backtest Lab to see how often each pattern worked on real history, after costs. Not financial advice.",
                Hx.dim, 9.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
