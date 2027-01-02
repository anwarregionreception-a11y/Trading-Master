package com.trademaster.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.engine.FuturesSide
import com.trademaster.app.engine.FuturesRisk
import com.trademaster.app.engine.FuturesState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun fiPrice(v: Double): String = if (v >= 1000) String.format(Locale.US, "%.2f", v) else String.format(Locale.US, "%.6f", v)
private fun fiVolume(v: Double): String = when {
    v >= 1e9 -> String.format(Locale.US, "$%.2fB", v / 1e9)
    v >= 1e6 -> String.format(Locale.US, "$%.1fM", v / 1e6)
    else -> String.format(Locale.US, "$%.0fK", v / 1e3)
}

@Composable
fun FuturesIntelligenceScreen(vm: MainVM) {
    LaunchedEffect(Unit) {
        while (true) {
            delay(5 * 60 * 1000L)
            vm.scanFutures()
        }
    }
    val rows = vm.futuresRows
    // Reset the combined list to its top when fresh signals arrive. Old scroll
    // offsets can otherwise leave newly inserted signal cards above the viewport.
    val signalListState = rememberLazyListState()
    // Render every row carrying a signal payload, even if its status flag is inconsistent.
    val signalRows = rows.filter { it.signal != null }
    val signals = signalRows.mapNotNull { it.signal }
        .distinctBy { Triple(it.symbol, it.side, it.candleTime) }
        .sortedByDescending { it.quoteVolume }
    val flaggedWithoutPayload = rows.count { it.state == FuturesState.SIGNAL && it.signal == null }
    val payloadWithoutSignalState = rows.count { it.signal != null && it.state != FuturesState.SIGNAL }
    val errors = rows.count { it.state == FuturesState.ERROR }
    val longs = signals.count { it.side == FuturesSide.LONG }
    val shorts = signals.size - longs
    val waiting = rows.count { it.state == FuturesState.WAIT }
    LaunchedEffect(signals.map { Triple(it.symbol, it.side, it.candleTime) }) {
        if (signals.isNotEmpty()) signalListState.scrollToItem(0)
    }
    val stamp = if (vm.futuresLastScan > 0) SimpleDateFormat("dd MMM, HH:mm:ss", Locale.US).format(Date(vm.futuresLastScan)) else "Not scanned yet"

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> FUTURES INTELLIGENCE", "Binance USDⓈ-M perpetuals · Demo analysis · Signals only", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                InfoBox("SCANNED", vm.futuresProgress.toString() + "/" + vm.futuresTotal, Modifier.weight(1f))
                InfoBox("LONG", longs.toString(), Modifier.weight(1f), Hx.neon)
                InfoBox("SHORT", shorts.toString(), Modifier.weight(1f), Hx.red)
                InfoBox("WAIT", waiting.toString(), Modifier.weight(1f), Hx.amber)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(if (vm.futuresBusy) "Scanning complete USDT perpetual universe..." else "Last scan: " + stamp, Hx.dim, 10.sp)
                    if (vm.futuresErrors > 0) T("Data errors: " + vm.futuresErrors, Hx.amber, 10.sp)
                }
                HxButton(if (vm.futuresBusy) "SCANNING" else "SCAN NOW", Hx.cyan, enabled = !vm.futuresBusy) { vm.scanFutures() }
            }
            vm.futuresError?.let {
                Spacer(Modifier.height(6.dp))
                T("Binance data error: " + it, Hx.red, 11.sp)
            }
            Spacer(Modifier.height(7.dp))
            T("Signals require 4H trend + 1H structure + closed 15m trigger + volume. No match = NO TRADE.", Hx.dim, 10.sp)
            if (vm.futuresLastScan > 0 || rows.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                T("SCAN CHECK · ${rows.size} rows | ${signals.size} signal payloads | $waiting WAIT | $errors ERROR", Hx.cyan, 10.sp, bold = true)
                if (flaggedWithoutPayload > 0 || payloadWithoutSignalState > 0) {
                    T("Data mismatch: $flaggedWithoutPayload SIGNAL row(s) missing details · $payloadWithoutSignalState signal payload(s) had a non-SIGNAL status. Payloads are still displayed below.", Hx.red, 10.sp)
                }
            }
        }
        if (signals.isEmpty() && !vm.futuresBusy && rows.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                T("No scan results yet", Hx.text, 17.sp, bold = true)
                T("Tap SCAN NOW to analyze every eligible USDT perpetual contract.", Hx.dim, 12.sp)
            }
        } else if (signals.isEmpty() && !vm.futuresBusy) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                T("No matching trade-ready setups.", Hx.amber, 14.sp, bold = true)
                T("This is intentional: the scanner will not force a signal when conditions are incomplete.", Hx.dim, 11.sp)
            }
        }
        LazyColumn(
            state = signalListState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                T("TRADE SIGNALS · ${signals.size}", Hx.cyan, 13.sp, bold = true)
                if (flaggedWithoutPayload > 0 || payloadWithoutSignalState > 0) {
                    T("Diagnostics: $flaggedWithoutPayload SIGNAL row(s) without payload · $payloadWithoutSignalState payload(s) with mismatched status.", Hx.amber, 10.sp)
                }
                if (signals.isNotEmpty()) T("LONG ${longs}  ·  SHORT ${shorts}  |  Entry, Stop Loss and Take Profit are shown below.", Hx.dim, 10.sp)
            }
            // Use a guaranteed-unique key: a symbol-only key can crash the entire LazyColumn
            // if duplicate contract rows are ever returned by the exchange/API.
            items(signals) { s ->
                val sideColor = if (s.side == FuturesSide.LONG) Hx.neon else Hx.red
                val riskExample = FuturesRisk.calculate(1000.0, s.entry, s.stop)
                Panel(Modifier.fillMaxWidth(), border = sideColor.copy(alpha = 0.75f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T(s.symbol, Hx.text, 16.sp, bold = true)
                                T(s.side.toString() + " · " + fiVolume(s.quoteVolume) + " 24h volume", sideColor, 10.sp, bold = true)
                            }
                            T("TRADE-READY", sideColor, 10.sp, bold = true)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PriceCell("ENTRY", fiPrice(s.entry), Modifier.weight(1f))
                            PriceCell("STOP LOSS", fiPrice(s.stop), Modifier.weight(1f), Hx.red)
                            PriceCell("TAKE PROFIT", fiPrice(s.target), Modifier.weight(1f), Hx.neon)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            T("R:R 1:" + String.format(Locale.US, "%.1f", s.rr), Hx.text, 11.sp, bold = true)
                            T("Leverage guide: " + s.leverage + "x (conservative)", Hx.amber, 11.sp)
                        }
                        riskExample?.let { p ->
                            T("RISK EXAMPLE ONLY (1,000 USDT equity · 0.5% risk)", Hx.cyan, 9.sp, bold = true)
                            T("Risk budget " + String.format(Locale.US, "%.2f", p.riskBudget) +
                                " USDT · Size " + String.format(Locale.US, "%.6f", p.quantity) +
                                " " + s.symbol.removeSuffix("USDT") +
                                " · Notional " + String.format(Locale.US, "%.2f", p.notional) + " USDT", Hx.text, 10.sp)
                            T("Estimated cost " + String.format(Locale.US, "%.3f", p.estimatedRoundTripCost) +
                                " USDT · 3x margin illustration " + String.format(Locale.US, "%.2f", p.marginAtThreeX) +
                                " USDT. Actual fees, margin tiers and liquidation price are not checked.", Hx.dim, 9.sp)
                        }
                        T("CONFIRMED: " + s.confirmations.joinToString(" · "), Hx.neon, 10.sp)
                        for (reason in s.reasons) T("• " + reason, Hx.dim, 10.sp)
                        T("Strategy evidence", Hx.cyan, 11.sp, bold = true)
                        for ((name, state) in s.strategyStates) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                T(name, Hx.text, 10.sp)
                                T(state, if (state == "CONFIRMED") Hx.neon else Hx.dim, 10.sp, bold = true)
                            }
                        }
                        val extras = buildList {
                            s.fundingRate?.let { add("Funding " + String.format(Locale.US, "%.4f", it * 100) + "%") }
                            s.openInterest?.let { add("OI " + fiPrice(it)) }
                            s.spreadPct?.let { add("Bid/ask spread " + String.format(Locale.US, "%.3f", it) + "%") }
                        }
                        if (extras.isNotEmpty()) T(extras.joinToString(" · "), Hx.dim, 9.sp)
                        T("Closed candle: " + SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(s.candleTime)) + ". Leverage is not a safety guarantee.", Hx.dim, 9.sp)
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                T("SCAN DIAGNOSTICS · TOP WAIT / ERROR REASONS", Hx.cyan, 12.sp, bold = true)
                val reasonGroups = rows.filter { it.state != FuturesState.SIGNAL }
                    .groupingBy { if (it.note.isBlank()) it.state.name else it.note }
                    .eachCount().entries.sortedByDescending { it.value }.take(8)
                if (reasonGroups.isEmpty()) {
                    T("No WAIT or ERROR rows in this scan.", Hx.dim, 10.sp)
                } else {
                    for ((reason, count) in reasonGroups) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            T(reason, Hx.dim, 9.sp, modifier = Modifier.weight(1f))
                            T(count.toString(), Hx.text, 9.sp, bold = true)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                T("RELATIVE-VALUE SPREAD WATCHLIST", Hx.cyan, 12.sp, bold = true)
                T("Top 12 liquid contracts · 4H log-price spread · correlation ≥ 0.65 · |z-score| ≥ 2.0", Hx.dim, 9.sp)
            }
            if (vm.spreadWatches.isEmpty()) {
                item { T("No statistically stretched correlated pair found in this scan. This is not a trade signal.", Hx.dim, 10.sp) }
            }
            items(vm.spreadWatches, key = { it.symbolA + "-" + it.symbolB }) { pair ->
                Panel(Modifier.fillMaxWidth(), border = Hx.amber.copy(alpha = 0.55f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(pair.symbolA + " / " + pair.symbolB, Hx.text, 12.sp, bold = true)
                        T(pair.direction, Hx.amber, 11.sp, bold = true)
                        T("Correlation " + String.format(Locale.US, "%.2f", pair.correlation) +
                            " · Hedge ratio " + String.format(Locale.US, "%.3f", pair.hedgeRatio) +
                            " · Z-score " + String.format(Locale.US, "%.2f", pair.zScore), Hx.dim, 10.sp)
                        T("WATCH ONLY — both legs, funding, fees, liquidity and hedge execution are not simulated.", Hx.dim, 9.sp)
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                T("SIGNAL HISTORY · LOCAL PAPER JOURNAL", Hx.cyan, 12.sp, bold = true)
                T("TP / SL / 24-hour expiry outcomes from later closed 15m candles. A candle touching both is counted as SL.", Hx.dim, 9.sp)
            }
            if (vm.futuresHistory.isEmpty()) {
                item { T("No recorded futures signals yet.", Hx.dim, 10.sp) }
            }
            items(vm.futuresHistory.take(20), key = { it.symbol + "-" + it.side + "-" + it.candleTime }) { record ->
                val statusColor = when (record.status) {
                    "TP" -> Hx.neon
                    "SL" -> Hx.red
                    "EXPIRED" -> Hx.amber
                    else -> Hx.cyan
                }
                Panel(Modifier.fillMaxWidth(), border = statusColor.copy(alpha = 0.45f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            T(record.symbol + " · " + record.side, Hx.text, 11.sp, bold = true)
                            T(record.status, statusColor, 10.sp, bold = true)
                        }
                        T("Entry " + fiPrice(record.entry) + " · SL " + fiPrice(record.stop) + " · TP " + fiPrice(record.target), Hx.dim, 9.sp)
                        record.netR?.let { T("Net result estimate " + String.format(Locale.US, "%.2fR", it), statusColor, 10.sp) }
                        T("Detected " + SimpleDateFormat("dd MMM HH:mm", Locale.US).format(Date(record.createdAt)), Hx.dim, 9.sp)
                    }
                }
            }
        }
        T("Signals only. The app does not place orders. Suggested 1x leverage is informational; validate position size, fees, slippage and liquidation distance independently.", Hx.dim, 9.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun InfoBox(label: String, value: String, modifier: Modifier, color: Color = Hx.text) {
    Column(modifier.border(1.dp, Hx.line, RoundedCornerShape(9.dp)).background(Hx.panel, RoundedCornerShape(9.dp)).padding(8.dp)) {
        T(label, Hx.dim, 8.sp, bold = true)
        T(value, color, 15.sp, bold = true)
    }
}

@Composable
private fun PriceCell(label: String, value: String, modifier: Modifier, color: Color = Hx.text) {
    Column(modifier.background(Hx.panel, RoundedCornerShape(7.dp)).padding(7.dp)) {
        T(label, Hx.dim, 8.sp, bold = true)
        T(value, color, 11.sp, bold = true)
    }
}
