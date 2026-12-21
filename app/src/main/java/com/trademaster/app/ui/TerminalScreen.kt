package com.trademaster.app.ui

import android.content.res.Configuration
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Forex
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.Ind
import com.trademaster.app.engine.Overlay
import com.trademaster.app.engine.Side
import com.trademaster.app.engine.Signal
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.TStatus
import com.trademaster.app.engine.TimedTrade
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val UpC = Color(0xFF22C55E)
private val DownC = Color(0xFFE5483B)

private fun price(v: Double) = if (v.isNaN()) "..." else if (v >= 20) String.format(Locale.US, "%.3f", v) else if (v >= 1) String.format(Locale.US, "%.5f", v) else String.format(Locale.US, "%.6f", v)

@Composable
private fun Ct(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(6.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 11.sp, bold = on) }
}

class ChartLine(val label: String, val values: DoubleArray, val color: Color)

private fun heikin(c: List<Candle>): List<Candle> {
    val out = ArrayList<Candle>()
    for ((i, k) in c.withIndex()) {
        val cl = (k.open + k.high + k.low + k.close) / 4
        val op = if (i == 0) (k.open + k.close) / 2 else (out[i - 1].open + out[i - 1].close) / 2
        out.add(Candle(k.time, op, maxOf(k.high, op, cl), minOf(k.low, op, cl), cl, k.volume))
    }
    return out
}

@Composable
private fun TerminalChart(
    candles: List<Candle>, trades: List<TimedTrade>, stepMs: Long, last: Double, now: Long, type: Int, ha: Boolean,
    lines: List<ChartLine>, bands: Triple<DoubleArray, DoubleArray, DoubleArray>?, rsi: DoubleArray?, macd: Pair<DoubleArray, DoubleArray>?,
    signals: List<Signal>, modifier: Modifier,
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    Canvas(modifier.background(Color(0xFF0B1118))) {
        if (candles.size < 5) return@Canvas
        val w = size.width; val h = size.height
        val dp = density
        val axis = 64 * dp; val top = 6 * dp; val xLabel = 16 * dp
        val panes = (if (rsi != null) 1 else 0) + (if (macd != null) 1 else 0)
        val paneH = if (panes == 0) 0f else (h * 0.18f)
        val priceBottom = h - xLabel - paneH * panes
        val n = minOf(candles.size, 60)
        val off = candles.size - n
        val vis = (if (ha) heikin(candles) else candles).takeLast(n)
        val future = 14
        val slot = (w - axis) / (n + future)
        val t0 = vis.first().time
        var lo = vis.minOf { it.low }; var hi = vis.maxOf { it.high }
        if (!last.isNaN()) { lo = minOf(lo, last); hi = maxOf(hi, last) }
        for (t in trades) { lo = minOf(lo, t.entry); hi = maxOf(hi, t.entry) }
        bands?.let { (u, _, l) -> for (i in off until candles.size) { if (!u[i].isNaN()) hi = maxOf(hi, u[i]); if (!l[i].isNaN()) lo = minOf(lo, l[i]) } }
        val pad = (hi - lo).coerceAtLeast(hi * 1e-5) * 0.08
        lo -= pad; hi += pad
        fun y(p: Double) = (top + (priceBottom - top) * (1 - (p - lo) / (hi - lo))).toFloat()
        fun x(t: Long) = (((t - t0).toDouble() / stepMs) * slot + slot / 2).toFloat()
        fun xi(i: Int) = ((i - off) * slot + slot / 2)
        val txt = Paint().apply { isAntiAlias = true; textSize = 10 * dp; color = android.graphics.Color.argb(200, 170, 180, 190) }
        drawIntoCanvas { cv ->
            for (g in 0..4) {
                val p = lo + (hi - lo) * g / 4
                val yy = y(p)
                drawLine(Color(0x33FFFFFF), Offset(0f, yy), Offset(w - axis, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
                cv.nativeCanvas.drawText(price(p), w - axis + 4 * dp, yy + 3 * dp, txt)
            }
            // time axis: this is the phone's clock time of each candle
            var i = 0
            while (i < n) {
                val cx = xi(off + i)
                cv.nativeCanvas.drawText(timeFmt.format(Date(vis[i].time)), (cx - 14 * dp).coerceAtLeast(0f), h - 3 * dp, txt)
                i += if (n > 40) 10 else 6
            }
        }
        // Bollinger bands
        bands?.let { (u, m, l) ->
            for ((arr, col) in listOf(u to Color(0x88B388FF), l to Color(0x88B388FF), m to Color(0x55B388FF))) {
                val path = Path(); var started = false
                for (i in off until candles.size) { if (arr[i].isNaN()) continue; val px = xi(i); val py = y(arr[i]); if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py) }
                drawPath(path, col, style = Stroke(1.5f))
            }
        }
        // price series
        when (type) {
            1, 2 -> {
                val path = Path()
                for ((k, c) in vis.withIndex()) { val px = xi(off + k); val py = y(c.close); if (k == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                if (type == 2) {
                    val fill = Path(); fill.addPath(path); fill.lineTo(xi(off + n - 1), priceBottom); fill.lineTo(xi(off), priceBottom); fill.close()
                    drawPath(fill, Color(0x3329B6F6))
                }
                drawPath(path, Color(0xFF29B6F6), style = Stroke(2.5f))
            }
            else -> for ((k, c) in vis.withIndex()) {
                val cx = xi(off + k)
                val up = c.close >= c.open
                val col = if (up) UpC else DownC
                if (type == 3) {
                    drawLine(col, Offset(cx, y(c.high)), Offset(cx, y(c.low)), 2f)
                    drawLine(col, Offset(cx - slot * 0.35f, y(c.open)), Offset(cx, y(c.open)), 2f)
                    drawLine(col, Offset(cx, y(c.close)), Offset(cx + slot * 0.35f, y(c.close)), 2f)
                } else {
                    drawLine(col, Offset(cx, y(c.high)), Offset(cx, y(c.low)), 1.5f)
                    val yo = y(c.open); val yc = y(c.close)
                    val bw = slot * 0.7f
                    drawRect(col, Offset(cx - bw / 2, minOf(yo, yc)), Size(bw, maxOf(2f, kotlin.math.abs(yo - yc))))
                }
            }
        }
        // indicator and strategy lines
        for (ln in lines) {
            val path = Path(); var started = false
            for (i in off until candles.size) { if (i >= ln.values.size || ln.values[i].isNaN()) { started = false; continue }; val px = xi(i); val py = y(ln.values[i]); if (!started) { path.moveTo(px, py); started = true } else path.lineTo(px, py) }
            drawPath(path, ln.color, style = Stroke(2f))
        }
        // strategy arrows (closed candles only)
        for (sg in signals) {
            if (sg.index < off || sg.index >= candles.size) continue
            val cx = xi(sg.index)
            val buy = sg.side == Side.BUY
            val c = candles[sg.index]
            val col = if (buy) UpC else DownC
            val tipY = if (buy) y(c.low) + 6 * dp else y(c.high) - 6 * dp
            val p = Path()
            if (buy) { p.moveTo(cx, tipY); p.lineTo(cx - 6 * dp, tipY + 12 * dp); p.lineTo(cx + 6 * dp, tipY + 12 * dp) }
            else { p.moveTo(cx, tipY); p.lineTo(cx - 6 * dp, tipY - 12 * dp); p.lineTo(cx + 6 * dp, tipY - 12 * dp) }
            p.close(); drawPath(p, col)
        }
        // trades: entry line, last-purchase line (30 s before), expiry line and countdown
        drawIntoCanvas { cv ->
            for (t in trades) {
                val col = if (t.up) UpC else DownC
                val ey = y(t.entry)
                val ex = x(t.openTime).coerceIn(0f, w - axis)
                drawLine(col, Offset(ex, ey), Offset(w - axis, ey), 2f)
                drawCircle(col, 5 * dp, Offset(ex, ey))
                val xe = x(t.expiryTime)
                val xp = x(t.expiryTime - 30_000L)
                if (xp in 0f..(w - axis)) drawLine(Color(0xAAFFFFFF), Offset(xp, top), Offset(xp, priceBottom), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 7f)))
                if (xe in 0f..(w - axis)) {
                    drawLine(Color(0xFFE5483B), Offset(xe, top), Offset(xe, priceBottom), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                    val left = ((t.expiryTime - now) / 1000).coerceAtLeast(0)
                    val tp = Paint().apply { isAntiAlias = true; textSize = 11 * dp; color = android.graphics.Color.WHITE; isFakeBoldText = true }
                    cv.nativeCanvas.drawText(String.format(Locale.US, "%02d:%02d", left / 60, left % 60), (xe - 40 * dp).coerceAtLeast(2 * dp), top + 14 * dp, tp)
                }
            }
        }
        if (!last.isNaN()) {
            val ly = y(last)
            val col = if (vis.last().close >= vis.last().open) UpC else DownC
            drawLine(col, Offset(0f, ly), Offset(w - axis, ly), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawRect(col, Offset(w - axis, ly - 9 * dp), Size(axis, 18 * dp))
            drawIntoCanvas { cv ->
                val wp = Paint().apply { isAntiAlias = true; textSize = 10 * dp; color = android.graphics.Color.WHITE; isFakeBoldText = true }
                cv.nativeCanvas.drawText(price(last), w - axis + 3 * dp, ly + 4 * dp, wp)
                // candle timer: seconds left in the running candle
                val lc = candles.last()
                val left = (lc.time + stepMs - now) / 1000
                if (left in 0..(stepMs / 1000)) {
                    val sec = String.format(Locale.US, "%d:%02d", left / 60, left % 60)
                    cv.nativeCanvas.drawText(sec, w - axis + 3 * dp, ly + 20 * dp, Paint().apply { isAntiAlias = true; textSize = 10 * dp; color = android.graphics.Color.argb(230, 255, 193, 7) })
                }
            }
        }
        // sub-panes
        var paneTop = priceBottom
        fun pane(label: String, draw: (Float, Float) -> Unit) {
            val pb = paneTop + paneH
            drawLine(Color(0x44FFFFFF), Offset(0f, paneTop), Offset(w - axis, paneTop), 1f)
            drawIntoCanvas { cv -> cv.nativeCanvas.drawText(label, 4 * dp, paneTop + 11 * dp, txt) }
            draw(paneTop + 14 * dp, pb - 2 * dp)
            paneTop = pb
        }
        if (rsi != null) pane("RSI 14") { t, b ->
            fun ry(v: Double) = (t + (b - t) * (1 - v / 100.0)).toFloat()
            for (lv in listOf(30.0, 70.0)) drawLine(Color(0x44FFFFFF), Offset(0f, ry(lv)), Offset(w - axis, ry(lv)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            val path = Path(); var st = false
            for (i in off until candles.size) { if (rsi[i].isNaN()) continue; val px = xi(i); val py = ry(rsi[i]); if (!st) { path.moveTo(px, py); st = true } else path.lineTo(px, py) }
            drawPath(path, Color(0xFFFFC107), style = Stroke(2f))
        }
        if (macd != null) pane("MACD 12 26 9") { t, b ->
            val (m, sg) = macd
            var mx = 1e-12
            for (i in off until candles.size) { if (!m[i].isNaN()) mx = maxOf(mx, kotlin.math.abs(m[i])); if (!sg[i].isNaN()) mx = maxOf(mx, kotlin.math.abs(sg[i])) }
            fun my(v: Double) = (t + (b - t) * (0.5 - v / (2 * mx))).toFloat()
            drawLine(Color(0x44FFFFFF), Offset(0f, my(0.0)), Offset(w - axis, my(0.0)), 1f)
            for (i in off until candles.size) { if (m[i].isNaN() || sg[i].isNaN()) continue; val hv = m[i] - sg[i]; drawLine(if (hv >= 0) UpC.copy(alpha = 0.7f) else DownC.copy(alpha = 0.7f), Offset(xi(i), my(0.0)), Offset(xi(i), my(hv)), 3f) }
            for ((arr, col) in listOf(m to Color(0xFF29B6F6), sg to Color(0xFFFFC107))) {
                val path = Path(); var st = false
                for (i in off until candles.size) { if (arr[i].isNaN()) continue; val px = xi(i); val py = my(arr[i]); if (!st) { path.moveTo(px, py); st = true } else path.lineTo(px, py) }
                drawPath(path, col, style = Stroke(1.8f))
            }
        }
    }
}

private val INDS = listOf("EMA 9", "EMA 21", "EMA 50", "SMA 200", "Bollinger 20", "RSI 14", "MACD")

@Composable
fun TerminalScreen(vm: MainVM) {
    val fx = vm.forex
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var stake by remember { mutableStateOf("1000") }
    var expiry by remember { mutableIntStateOf(5) }
    var panel by remember { mutableIntStateOf(0) }   // 0 none, 1 pairs, 2 chart type, 3 indicators, 4 strategies
    var query by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    val nowState = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val now = nowState.longValue
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val dayClock = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }
    LaunchedEffect(Unit) { fx.load() }
    LaunchedEffect(Unit) { while (true) { delay(1000); nowState.longValue = System.currentTimeMillis() } }
    LaunchedEffect(fx.tAsset, fx.tTf) { while (true) { fx.pollTerminal(); delay(4000) } }
    val key = Forex.keyFor(fx.tAsset)
    val open = fx.account.trades.filter { it.status == TStatus.OPEN && it.pair == key }
    val step = when (fx.tTf) { "1m" -> 60_000L; "5m" -> 300_000L; "15m" -> 900_000L; else -> 3_600_000L }
    val stakeV = stake.toDoubleOrNull() ?: 0.0
    val totalInvest = open.sumOf { it.stake }
    val expProfit = open.sumOf { t ->
        val p = fx.tPrice
        if (p.isNaN() || p == t.entry) 0.0 else if ((p > t.entry) == t.up) t.stake * t.payoutPct / 100.0 else -t.stake
    }
    val expiryTime = fx.expiryAt(now, expiry)

    // ---- indicators and strategy, computed from the candles we have ----
    val candles = fx.tCandles
    val lastT = candles.lastOrNull()?.time ?: 0L
    val ind = remember(candles.size, lastT, fx.tPrice, fx.cInd) {
        if (candles.size < 30) null else {
            val c = DoubleArray(candles.size) { candles[it].close }
            val lines = ArrayList<ChartLine>()
            if ("EMA 9" in fx.cInd) lines.add(ChartLine("EMA 9", Ind.ema(c, 9), Color(0xFFFFC107)))
            if ("EMA 21" in fx.cInd) lines.add(ChartLine("EMA 21", Ind.ema(c, 21), Color(0xFF29B6F6)))
            if ("EMA 50" in fx.cInd) lines.add(ChartLine("EMA 50", Ind.ema(c, 50), Color(0xFFFF7043)))
            if ("SMA 200" in fx.cInd) lines.add(ChartLine("SMA 200", Ind.sma(c, 200), Color(0xFFFFFFFF)))
            val bands = if ("Bollinger 20" in fx.cInd) { val m = Ind.sma(c, 20); val sd = Ind.stdev(c, 20); Triple(DoubleArray(c.size) { m[it] + 2 * sd[it] }, m, DoubleArray(c.size) { m[it] - 2 * sd[it] }) } else null
            val rsi = if ("RSI 14" in fx.cInd) Ind.rsi(c, 14) else null
            val macd = if ("MACD" in fx.cInd) { val m = Ind.sub(Ind.ema(c, 12), Ind.ema(c, 26)); m to Ind.ema(m, 9) } else null
            listOf(lines, bands, rsi, macd)
        }
    }
    @Suppress("UNCHECKED_CAST")
    val indLines = (ind?.get(0) as? List<ChartLine>).orEmpty()
    @Suppress("UNCHECKED_CAST")
    val strat = remember(candles.size, lastT, fx.cStrategy) {
        val id = fx.cStrategy
        // the newest candle is still forming, so the strategy only reads closed candles: arrows never repaint
        if (id == null || candles.size < 60) null else try { Strategies.byId(id).run(candles.dropLast(1)) } catch (e: Exception) { null }
    }
    val stratLines = strat?.overlays.orEmpty().map { ChartLine(it.label, it.values, Color((it.color or 0xFF000000L).toInt())) }
    val allLines = indLines + stratLines

    @Composable fun chartBlock(m: Modifier) {
        Box(m) {
            @Suppress("UNCHECKED_CAST")
            TerminalChart(
                candles, open, step, fx.tPrice, now, fx.cType, fx.cHeikin, allLines,
                ind?.get(1) as? Triple<DoubleArray, DoubleArray, DoubleArray>, ind?.get(2) as? DoubleArray, ind?.get(3) as? Pair<DoubleArray, DoubleArray>,
                strat?.signals.orEmpty(), Modifier.fillMaxSize(),
            )
            if (candles.isEmpty()) T(fx.tError ?: "Loading chart...", Hx.amber, 12.sp, modifier = Modifier.align(Alignment.Center))
            if (panel != 0) {
                Column(Modifier.fillMaxSize().background(Hx.bg.copy(alpha = 0.97f)).padding(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T(when (panel) { 1 -> "PAIR"; 2 -> "CHART TYPE"; 3 -> "INDICATORS"; else -> "STRATEGIES" }, Hx.cyan, 12.sp, bold = true, modifier = Modifier.weight(1f))
                        T("CLOSE", Hx.red, 12.sp, bold = true, modifier = Modifier.clickable { panel = 0 }.padding(6.dp))
                    }
                    when (panel) {
                        1, 4 -> {
                            OutlinedTextField(
                                value = query, onValueChange = { query = if (panel == 1) it.uppercase().filter { c -> c.isLetterOrDigit() || c == ' ' }.take(10) else it.take(20) }, singleLine = true,
                                textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T(if (panel == 1) "search: EUR, GOLD, BTC..." else "search strategy", Hx.dim, 11.sp) },
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon, focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                if (panel == 1) {
                                    for (a in Forex.quotexAssets.filter { query.isEmpty() || it.label.uppercase().replace("/", "").contains(query.replace("/", "")) }.take(80)) {
                                        Row(Modifier.fillMaxWidth().clickable { fx.chooseTAsset(a); panel = 0; query = "" }.padding(vertical = 9.dp, horizontal = 6.dp)) {
                                            T(a.label, Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f))
                                            T(a.group.uppercase(), Hx.dim, 10.sp)
                                        }
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth().clickable { fx.cStrategy = null; panel = 0 }.padding(vertical = 9.dp, horizontal = 6.dp)) { T("None (remove strategy)", if (fx.cStrategy == null) Hx.neon else Hx.dim, 13.sp, bold = true) }
                                    for (st in Strategies.all.filter { query.isBlank() || it.name.lowercase().contains(query.trim().lowercase()) }) {
                                        Column(Modifier.fillMaxWidth().clickable { fx.cStrategy = st.id; panel = 0; query = "" }.padding(vertical = 7.dp, horizontal = 6.dp)) {
                                            T("${st.id}. ${st.name}", if (fx.cStrategy == st.id) Hx.neon else Hx.text, 13.sp, bold = true)
                                            T(st.about, Hx.dim, 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                        2 -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(Modifier.height(6.dp))
                            for ((i, nm) in listOf("Candles", "Line", "Area", "Bars (OHLC)").withIndex()) Ct(nm, fx.cType == i, Hx.neon, Modifier.fillMaxWidth()) { fx.cType = i }
                            Ct("Heikin Ashi (smoothed candles): " + if (fx.cHeikin) "ON" else "OFF", fx.cHeikin, Hx.amber, Modifier.fillMaxWidth()) { fx.cHeikin = !fx.cHeikin }
                            T("Heikin Ashi candles are averaged, so they look smoother but their prices are not real prices.", Hx.dim, 10.sp)
                        }
                        else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(Modifier.height(6.dp))
                            for (nm in INDS) Ct(nm + if (nm in fx.cInd) "   ON" else "", nm in fx.cInd, Hx.neon, Modifier.fillMaxWidth()) { fx.toggleInd(nm) }
                            T("Volume indicators are not offered: forex data has no real volume.", Hx.dim, 10.sp)
                        }
                    }
                }
            }
        }
    }

    @Composable fun toolRow() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Ct("CHART", panel == 2, Hx.cyan) { panel = if (panel == 2) 0 else 2 }
            Ct("INDICATORS" + if (fx.cInd.isNotEmpty()) " (${fx.cInd.size})" else "", panel == 3, Hx.cyan) { panel = if (panel == 3) 0 else 3 }
            Ct("STRATEGY" + (fx.cStrategy?.let { " #$it" } ?: ""), panel == 4, Hx.amber) { panel = if (panel == 4) 0 else 4 }
        }
    }

    @Composable fun stratNote() {
        val id = fx.cStrategy ?: return
        val sg = strat?.signals?.lastOrNull()
        val ago = if (sg == null) null else (candles.size - 2) - sg.index
        T(
            "Strategy ${Strategies.byId(id).name}: " + if (sg == null) "no signal in the loaded candles" else "last signal ${sg.side} ${ago} candle(s) ago (closed candles only)",
            if (sg == null) Hx.dim else if (sg.side == Side.BUY) UpC else DownC, 10.sp, modifier = Modifier.padding(horizontal = 8.dp),
        )
    }

    @Composable fun tfRow() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (tf in listOf("1m", "5m", "15m", "1h")) Ct(tf, fx.tTf == tf, Hx.cyan) { fx.chooseTTf(tf) }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                T(dayClock.format(Date(now)), Hx.text, 11.sp, bold = true)
                val behind = if (fx.tPriceTime > 0) (now - fx.tPriceTime) / 1000 else -1
                T(if (behind < 0) "price time unknown" else "price from ${clock.format(Date(fx.tPriceTime))}  (${behind}s behind)", if (behind > 120) Hx.amber else Hx.dim, 9.sp)
            }
        }
    }

    @Composable fun header() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            T("<", Hx.neon, 20.sp, bold = true, modifier = Modifier.clickable { vm.back() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
            Column(Modifier.clickable { panel = if (panel == 1) 0 else 1 }.border(1.dp, Hx.line, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                T(fx.tAsset.label + "  v", Hx.text, 14.sp, bold = true)
                T(fx.tAsset.group.uppercase(), Hx.dim, 9.sp)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                T("$" + String.format(Locale.US, "%,.2f", fx.account.balance), Hx.amber, 15.sp, bold = true)
                T("PRACTICE ACCOUNT", Hx.dim, 9.sp)
            }
        }
    }

    @Composable fun summary() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column { T("TOTAL INVEST.", Hx.dim, 9.sp); T("$" + String.format(Locale.US, "%,.2f", totalInvest), Hx.text, 12.sp, bold = true) }
            Column { T("EXP. PROFIT", Hx.dim, 9.sp); T(String.format(Locale.US, "%+,.2f", expProfit), if (expProfit >= 0) UpC else DownC, 12.sp, bold = true) }
            Column(horizontalAlignment = Alignment.End) { T("PRICE", Hx.dim, 9.sp); T(price(fx.tPrice), Hx.text, 12.sp, bold = true) }
        }
    }

    @Composable fun controls() {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            T("INVEST. $", Hx.dim, 9.sp)
            OutlinedTextField(
                value = stake, onValueChange = { stake = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, singleLine = true,
                textStyle = TextStyle(fontFamily = Mono, fontSize = 15.sp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon),
                modifier = Modifier.fillMaxWidth(),
            )
            T("EXPIRATION  " + clock.format(Date(expiryTime)), Hx.text, 12.sp, bold = true)
            T("Ends on a whole minute. Last purchase line: " + clock.format(Date(expiryTime - 30_000L)) + " (dotted white).", Hx.dim, 9.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (m in listOf(1, 2, 3)) Ct("${m}m", expiry == m, Hx.amber, Modifier.weight(1f)) { expiry = m } }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (m in listOf(5, 10, 15)) Ct("${m}m", expiry == m, Hx.amber, Modifier.weight(1f)) { expiry = m } }
            T("PAYOUT you set (copy it from IQ Option)", Hx.dim, 9.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (p in listOf(70, 80, 85, 91)) Ct("$p%", fx.payout == p, Hx.cyan, Modifier.weight(1f)) { fx.choosePayout(p) } }
            T("PROFIT  " + String.format(Locale.US, "$%,.2f  (%d%%)", stakeV * fx.payout / 100.0, fx.payout), UpC, 13.sp, bold = true)
            Box(Modifier.fillMaxWidth().background(UpC, RoundedCornerShape(8.dp)).clickable { msg = fx.terminalTrade(true, stakeV, expiry) }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                T("BUY  (UP)", Color.White, 16.sp, bold = true)
            }
            Box(Modifier.fillMaxWidth().background(DownC, RoundedCornerShape(8.dp)).clickable { msg = fx.terminalTrade(false, stakeV, expiry) }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                T("SELL  (DOWN)", Color.White, 16.sp, bold = true)
            }
            msg?.let { T("! $it", Hx.amber, 10.sp) }
            for (t in open) {
                val left = ((t.expiryTime - now) / 1000).coerceAtLeast(0)
                val p = fx.tPrice
                val pnl = if (p.isNaN() || p == t.entry) 0.0 else if ((p > t.entry) == t.up) t.stake * t.payoutPct / 100.0 else -t.stake
                Column(Modifier.fillMaxWidth().border(1.dp, if (t.up) UpC else DownC, RoundedCornerShape(6.dp)).padding(6.dp)) {
                    Row { T("${if (t.up) "BUY" else "SELL"} $${t.stake.toLong()}", if (t.up) UpC else DownC, 12.sp, bold = true, modifier = Modifier.weight(1f)); T(String.format(Locale.US, "%d:%02d", left / 60, left % 60), Hx.amber, 12.sp, bold = true) }
                    T("entry ${price(t.entry)}   now " + String.format(Locale.US, "%+.2f", pnl), if (pnl >= 0) UpC else DownC, 10.sp)
                    T("expires ${clock.format(Date(t.expiryTime))}", Hx.dim, 9.sp)
                }
            }
            T("Practice only. A trade closes at the price on this screen when its time is up; a tie returns the stake. IQ Option prices, payouts and early sell are its own and can differ. This app never connects to IQ Option.", Hx.dim, 8.sp)
        }
    }

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        if (land) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxSize()) {
                    header(); summary(); toolRow(); chartBlock(Modifier.weight(1f).fillMaxWidth()); stratNote(); tfRow()
                }
                Column(Modifier.width(210.dp).fillMaxSize().verticalScroll(rememberScrollState())) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                header(); summary(); toolRow()
                chartBlock(Modifier.fillMaxWidth().height(340.dp)); stratNote(); tfRow()
                controls()
                T("Tip: rotate the phone sideways for the wide IQ Option style layout.", Hx.dim, 10.sp, modifier = Modifier.padding(8.dp))
            }
        }
    }
}
