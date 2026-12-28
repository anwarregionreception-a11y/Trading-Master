package com.trademaster.app.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.Outcome
import com.trademaster.app.engine.Side
import com.trademaster.app.engine.Signal
import com.trademaster.app.engine.Signals
import com.trademaster.app.engine.Strategies
import kotlin.math.max
import kotlin.math.min

private val INTERVALS = listOf("1m", "5m", "15m", "1h", "4h", "1d")

@Composable
fun ChartScreen(vm: MainVM, strategyId: Int, symbol: String) {
    val strat = vm.resolve(vm.chartStrategyId)
    val st = vm.chart
    val displayedSignal = if (st.autoMode) st.autoPick?.signal else st.lastSignal
    val displayedSignals = if (st.autoMode) listOfNotNull(st.autoPick?.signal) else st.result.signals
    var sheet by remember { mutableStateOf(false) }
    if (sheet) StrategySheet(vm) { sheet = false }
    Column(Modifier.fillMaxSize().background(Hx.bg).verticalScroll(rememberScrollState())) {
        TopBar(symbol.removeSuffix("USDT") + " / USDT", if (st.autoMode) "AI AUTOPILOT · ${strat.name}" else strat.name, onBack = { vm.back() })
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (iv in INTERVALS) {
                val on = iv == st.interval
                Box(
                    Modifier.weight(1f)
                        .border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(6.dp))
                        .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { vm.setInterval(iv) }.padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) { T(iv, if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .border(1.dp, Hx.cyan, RoundedCornerShape(8.dp))
                .background(Hx.cyan.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                .clickable { sheet = true }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(if (st.autoMode) "AI SELECTED STRATEGY  (tap to switch manually)" else "STRATEGY  (tap to change, rank or mix)", Hx.dim, 10.sp)
                T(strat.name, Hx.cyan, 14.sp, bold = true)
            }
            T("▾", Hx.cyan, 20.sp, bold = true)
        }
        if (st.autoMode) {
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth().padding(horizontal = 12.dp), border = Hx.cyan) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("AI AUTOPILOT ANALYSIS", Hx.cyan, 12.sp, bold = true)
                        Spacer(Modifier.weight(1f))
                        T(st.autoPick?.let { "FIT ${(it.score * 100).toInt()}/100" } ?: "ANALYZING", Hx.amber, 11.sp, bold = true)
                    }
                    T(st.autoPick?.reason ?: "Comparing the existing strategies against this coin's market conditions.", Hx.dim, 11.sp)
                    if (st.autoPick != null && st.autoPick.alternatives.isNotEmpty()) {
                        T("ALTERNATIVES: ${st.autoPick.alternatives.joinToString(" · ")}", Hx.dim, 10.sp)
                    }
                    if (st.autoPick?.signal == null && !st.loading) {
                        T("WAIT · No fresh setup. Entry / TP / SL are not being suggested.", Hx.amber, 11.sp, bold = true)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val watching = vm.isWatching()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .border(1.dp, if (watching) Hx.amber else Hx.line, RoundedCornerShape(8.dp))
                .background(if (watching) Hx.amber.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(8.dp))
                .clickable { vm.toggleWatch() }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(if (watching) "ALERT ON for this coin" else "ALERT: tell me on BUY / SELL", if (watching) Hx.amber else Hx.text, 13.sp, bold = true)
                T("Uses the strategy or MIX above on ${st.interval} candles. Notifies with entry, TP and SL.", Hx.dim, 10.sp)
            }
            T(if (watching) "ON" else "OFF", if (watching) Hx.amber else Hx.dim, 14.sp, bold = true)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .border(1.dp, Hx.neon, RoundedCornerShape(8.dp))
                .clickable {
                    val sg = displayedSignal
                    vm.paperTradeSignal(symbol, sg?.let { if (it.side == com.trademaster.app.engine.Side.BUY) com.trademaster.app.engine.Dir.LONG else com.trademaster.app.engine.Dir.SHORT }, sg?.tp ?: 0.0, sg?.sl ?: 0.0)
                }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T("PAPER TRADE THIS COIN", Hx.neon, 13.sp, bold = true)
                T("Practice with fake money. Fills the latest signal's TP and SL for you.", Hx.dim, 10.sp)
            }
            T(">", Hx.neon, 18.sp, bold = true)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val prev = st.candles.getOrNull(st.candles.size - 2)?.close
            val last = st.lastPrice
            val up = prev == null || last >= prev
            T(fmtPrice(last), if (up) Hx.neon else Hx.red, 22.sp, bold = true)
            Spacer(Modifier.weight(1f))
            T(if (st.live) "● LIVE" else "○ connecting", if (st.live) Hx.neon else Hx.amber, 12.sp, bold = true)
        }
        Spacer(Modifier.height(6.dp))
        when {
            st.loading -> Box(Modifier.fillMaxWidth().height(340.dp), Alignment.Center) { T("loading chart...", Hx.neon) }
            st.error != null -> Column(Modifier.fillMaxWidth().padding(20.dp)) {
                T(st.error, Hx.red, 13.sp)
                Spacer(Modifier.height(10.dp))
                HxButton("RETRY") { vm.setInterval(st.interval) }
            }
            else -> {
                Candles(st.candles, st.result.overlays, displayedSignals, Modifier.fillMaxWidth().height(340.dp))
                if (st.result.overlays.isNotEmpty()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (o in st.result.overlays) T("— ${o.label}", Color(o.color), 11.sp)
                    }
                }
                SignalCards(st.candles, displayedSignal, st.summary?.let { Triple(it.total, it.tp, it.sl) }, st.summary?.winRate ?: 0.0, st.summary?.open ?: 0)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SignalCards(candles: List<Candle>, last: Signal?, counts: Triple<Int, Int, Int>?, winRate: Double, open: Int) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel(Modifier.fillMaxWidth(), border = if (last?.side == Side.SELL) Hx.red else Hx.neon) {
            if (last == null) {
                T("No signal on the loaded candles for this strategy.", Hx.dim, 13.sp)
            } else {
                val outcome = Signals.outcome(candles, last)
                val ageBars = candles.size - 1 - last.index
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(if (last.side == Side.BUY) "LAST SIGNAL: BUY" else "LAST SIGNAL: SELL", if (last.side == Side.BUY) Hx.neon else Hx.red, 17.sp, bold = true)
                        Spacer(Modifier.weight(1f))
                        T(
                            when (outcome) { Outcome.TP -> "TP HIT"; Outcome.SL -> "SL HIT"; Outcome.OPEN -> "ACTIVE" },
                            when (outcome) { Outcome.TP -> Hx.neon; Outcome.SL -> Hx.red; Outcome.OPEN -> Hx.amber },
                            13.sp, bold = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Level("ENTRY", last.entry, Hx.text)
                        Level("TAKE PROFIT", last.tp, Hx.neon)
                        Level("STOP LOSS", last.sl, Hx.red)
                    }
                    Spacer(Modifier.height(8.dp))
                    val now = candles.last().close
                    val dir = if (last.side == Side.BUY) 1.0 else -1.0
                    val pnl = (now - last.entry) / last.entry * 100.0 * dir
                    val toTp = kotlin.math.abs(last.tp - last.entry) / last.entry * 100.0
                    val toSl = kotlin.math.abs(last.sl - last.entry) / last.entry * 100.0
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            T("NOW (price move)", Hx.dim, 10.sp)
                            T(String.format("%+.2f%%", pnl), if (pnl >= 0) Hx.neon else Hx.red, 15.sp, bold = true)
                        }
                        Column {
                            T("TO TP", Hx.dim, 10.sp)
                            T(String.format("+%.2f%%", toTp), Hx.neon, 14.sp, bold = true)
                        }
                        Column {
                            T("TO SL", Hx.dim, 10.sp)
                            T(String.format("-%.2f%%", toSl), Hx.red, 14.sp, bold = true)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    T("$ageBars candles ago · risk:reward 1:${Signals.REWARD_RISK.toInt()} · tap a candle for details", Hx.dim, 11.sp)
                }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Column {
                T("STRATEGY RECORD ON THIS CHART", Hx.cyan, 13.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                if (counts == null || counts.first == 0) T("No signals yet.", Hx.dim, 13.sp)
                else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("SIGNALS", counts.first.toString(), Hx.text)
                        Stat("TP HIT", counts.second.toString(), Hx.neon)
                        Stat("SL HIT", counts.third.toString(), Hx.red)
                        Stat("OPEN", open.toString(), Hx.amber)
                        Stat("HIT RATE", String.format("%.0f%%", winRate), Hx.cyan)
                    }
                }
                Spacer(Modifier.height(8.dp))
                T("Based on the last ${candles.size} candles only. Past results do not promise future results.", Hx.dim, 11.sp)
            }
        }
        T("Not financial advice. Signals are made by indicators and can be wrong. Demo trading comes in the next update.", Hx.dim, 11.sp)
    }
}

@Composable
private fun Level(label: String, value: Double, color: Color) {
    Column {
        T(label, Hx.dim, 10.sp)
        T(fmtPrice(value), color, 14.sp, bold = true)
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        T(value, color, 17.sp, bold = true)
        T(label, Hx.dim, 9.sp)
    }
}

@Composable
private fun Candles(
    candles: List<Candle>,
    overlays: List<com.trademaster.app.engine.Overlay>,
    signals: List<Signal>,
    modifier: Modifier,
) {
    var visible by remember { mutableFloatStateOf(70f) }
    var offset by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableIntStateOf(-1) }
    val paint = remember { Paint().apply { typeface = Typeface.MONOSPACE; isAntiAlias = true } }
    val timeFmt = remember { java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.US) }
    val n = candles.size
    Canvas(
        modifier
            .background(Color(0xFF040B08))
            .pointerInput(n) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val rightMargin = 70.dp.toPx()
                    val cw = (size.width - rightMargin) / visible
                    visible = (visible / zoom).coerceIn(20f, 250f)
                    offset = (offset + pan.x / cw).coerceIn(0f, max(0f, n - visible))
                }
            }
            .pointerInput(n) {
                detectTapGestures { pos ->
                    val rightMargin = 70.dp.toPx()
                    val count = min(visible.toInt(), n)
                    if (count < 1) return@detectTapGestures
                    val off = offset.toInt().coerceIn(0, max(0, n - count))
                    val end = n - 1 - off
                    val start = max(0, end - count + 1)
                    val cw = (size.width - rightMargin) / count
                    val idx = (start + (pos.x / cw).toInt()).coerceIn(start, end)
                    selected = if (pos.x > size.width - rightMargin || selected == idx) -1 else idx
                }
            },
    ) {
        if (n < 2) return@Canvas
        val rightMargin = 70.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val chartW = size.width - rightMargin
        val totalH = size.height - topPad - bottomPad
        val priceH = totalH * 0.82f
        val volTop = topPad + priceH + totalH * 0.03f
        val volH = totalH * 0.15f
        val count = min(visible.toInt(), n)
        val off = offset.toInt().coerceIn(0, max(0, n - count))
        val end = n - 1 - off
        val start = max(0, end - count + 1)
        val cw = chartW / count

        var hi = Double.NEGATIVE_INFINITY
        var lo = Double.POSITIVE_INFINITY
        var maxVol = 0.0
        for (i in start..end) { hi = max(hi, candles[i].high); lo = min(lo, candles[i].low); maxVol = max(maxVol, candles[i].volume) }
        val lastSig = signals.lastOrNull()
        val sigOpen = lastSig != null && Signals.outcome(candles, lastSig) == Outcome.OPEN
        if (lastSig != null && sigOpen) {
            hi = max(hi, max(lastSig.tp, lastSig.sl)); lo = min(lo, min(lastSig.tp, lastSig.sl))
        }
        val pad = (hi - lo) * 0.06
        hi += pad; lo -= pad
        if (hi <= lo) { hi = lo + 1.0 }
        fun x(i: Int) = (i - start + 0.5f) * cw
        fun y(p: Double) = topPad + ((hi - p) / (hi - lo)).toFloat() * priceH

        paint.textSize = 10.sp.toPx()
        val lastPrice = candles[n - 1].close
        val priceY = if (end == n - 1) y(lastPrice) else -1000f

        // grid and price labels (a label is skipped when it would sit under the price tag)
        for (g in 0..4) {
            val p = lo + (hi - lo) * g / 4.0
            val yy = y(p)
            drawLine(Color(0xFF0E2A1F), Offset(0f, yy), Offset(chartW, yy), 1f)
            if (kotlin.math.abs(yy - priceY) > 16.dp.toPx()) label(paint, fmtPrice(p), chartW + 4.dp.toPx(), yy + 3.dp.toPx(), 0xFF6E9C88.toInt())
        }
        // volume bars
        val bodyW = max(1.5f, cw * 0.68f)
        if (maxVol > 0) for (i in start..end) {
            val k = candles[i]
            val col = (if (k.close >= k.open) Hx.neon else Hx.red).copy(alpha = 0.35f)
            val hgt = (k.volume / maxVol).toFloat() * volH
            drawRect(col, Offset(x(i) - bodyW / 2, volTop + volH - hgt), androidx.compose.ui.geometry.Size(bodyW, max(1f, hgt)))
        }
        // zones of the open signal
        if (lastSig != null && sigOpen) {
            val from = max(0f, x(max(lastSig.index, start)))
            val tpTop = min(y(lastSig.entry), y(lastSig.tp)); val tpBot = max(y(lastSig.entry), y(lastSig.tp))
            val slTop = min(y(lastSig.entry), y(lastSig.sl)); val slBot = max(y(lastSig.entry), y(lastSig.sl))
            drawRect(Hx.neon.copy(alpha = 0.07f), Offset(from, tpTop), androidx.compose.ui.geometry.Size(chartW - from, tpBot - tpTop))
            drawRect(Hx.red.copy(alpha = 0.07f), Offset(from, slTop), androidx.compose.ui.geometry.Size(chartW - from, slBot - slTop))
        }
        // candles
        for (i in start..end) {
            val k = candles[i]
            val up = k.close >= k.open
            val col = if (up) Hx.neon else Hx.red
            val cx = x(i)
            drawLine(col, Offset(cx, y(k.high)), Offset(cx, y(k.low)), 1.2f)
            val top = y(max(k.open, k.close))
            val bot = y(min(k.open, k.close))
            drawRect(col, Offset(cx - bodyW / 2, top), androidx.compose.ui.geometry.Size(bodyW, max(1.5f, bot - top)))
        }
        // strategy lines
        for (o in overlays) {
            val path = Path()
            var pen = false
            for (i in start..end) {
                val v = o.values[i]
                if (v.isNaN() || v < lo || v > hi) { pen = false; continue }
                if (!pen) { path.moveTo(x(i), y(v)); pen = true } else path.lineTo(x(i), y(v))
            }
            drawPath(path, Color(o.color), style = Stroke(width = 2f))
        }
        // signal markers with BUY / SELL text
        val tri = min(14.dp.toPx(), max(6.dp.toPx(), cw * 0.9f))
        val showText = cw > 7.dp.toPx()
        for (s in signals) {
            if (s.index < start || s.index > end) continue
            val k = candles[s.index]
            val cx = x(s.index)
            val p = Path()
            if (s.side == Side.BUY) {
                val base = y(k.low) + 4.dp.toPx()
                p.moveTo(cx, base); p.lineTo(cx - tri / 2, base + tri); p.lineTo(cx + tri / 2, base + tri); p.close()
                drawPath(p, Hx.neon)
                if (showText) label(paint, "BUY", cx - 9.dp.toPx(), base + tri + 11.dp.toPx(), Hx.neon.toArgb())
            } else {
                val base = y(k.high) - 4.dp.toPx()
                p.moveTo(cx, base); p.lineTo(cx - tri / 2, base - tri); p.lineTo(cx + tri / 2, base - tri); p.close()
                drawPath(p, Hx.red)
                if (showText) label(paint, "SELL", cx - 11.dp.toPx(), base - tri - 4.dp.toPx(), Hx.red.toArgb())
            }
        }
        // open signal levels
        if (lastSig != null && sigOpen) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            val from = max(0f, x(max(lastSig.index, start)))
            fun level(p: Double, c: Color, text: String) {
                val yy = y(p)
                drawLine(c, Offset(from, yy), Offset(chartW, yy), 1.5f, pathEffect = dash)
                label(paint, text, chartW + 4.dp.toPx(), yy + 3.dp.toPx(), c.toArgb())
            }
            level(lastSig.entry, Hx.text, "ENTRY")
            level(lastSig.tp, Hx.neon, "TP")
            level(lastSig.sl, Hx.red, "SL")
        }
        // current price tag
        if (end == n - 1) {
            val yy = priceY
            drawLine(Hx.cyan, Offset(0f, yy), Offset(chartW, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawRect(Hx.cyan, Offset(chartW, yy - 8.dp.toPx()), androidx.compose.ui.geometry.Size(rightMargin, 16.dp.toPx()))
            label(paint, fmtPrice(lastPrice), chartW + 3.dp.toPx(), yy + 4.dp.toPx(), android.graphics.Color.BLACK)
        }
        // tapped candle: crosshair and details
        val sel = selected
        if (sel in start..end) {
            val k = candles[sel]
            val cx = x(sel)
            drawLine(Color(0x88FFFFFF), Offset(cx, topPad), Offset(cx, volTop + volH), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val l1 = timeFmt.format(java.util.Date(k.time))
            val l2 = "O ${fmtPrice(k.open)}  H ${fmtPrice(k.high)}"
            val l3 = "L ${fmtPrice(k.low)}  C ${fmtPrice(k.close)}"
            val boxW = paint.measureText(l2) + 16.dp.toPx()
            val boxX = if (cx > chartW / 2) 6.dp.toPx() else chartW - boxW - 6.dp.toPx()
            drawRect(Color(0xE6071410), Offset(boxX, topPad), androidx.compose.ui.geometry.Size(boxW, 52.dp.toPx()))
            drawRect(Hx.line, Offset(boxX, topPad), androidx.compose.ui.geometry.Size(boxW, 52.dp.toPx()), style = Stroke(1f))
            label(paint, l1, boxX + 8.dp.toPx(), topPad + 14.dp.toPx(), Hx.cyan.toArgb())
            label(paint, l2, boxX + 8.dp.toPx(), topPad + 28.dp.toPx(), Hx.text.toArgb())
            label(paint, l3, boxX + 8.dp.toPx(), topPad + 42.dp.toPx(), Hx.text.toArgb())
        }
    }
}

private fun Color.toArgb(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private fun DrawScope.label(paint: Paint, text: String, x: Float, y: Float, color: Int) {
    paint.color = color
    drawIntoCanvas { it.nativeCanvas.drawText(text, x, y, paint) }
}
