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
import com.trademaster.app.engine.Candle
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

@Composable
private fun TerminalChart(candles: List<Candle>, trades: List<TimedTrade>, stepMs: Long, last: Double, now: Long, modifier: Modifier) {
    Canvas(modifier.background(Color(0xFF0B1118))) {
        if (candles.size < 5) return@Canvas
        val w = size.width; val h = size.height
        val dp = density
        val axis = 64 * dp; val top = 6 * dp; val bottom = 6 * dp
        val n = minOf(candles.size, 60)
        val vis = candles.takeLast(n)
        val future = 14
        val slot = (w - axis) / (n + future)
        val t0 = vis.first().time
        var lo = vis.minOf { it.low }; var hi = vis.maxOf { it.high }
        if (!last.isNaN()) { lo = minOf(lo, last); hi = maxOf(hi, last) }
        for (t in trades) { lo = minOf(lo, t.entry); hi = maxOf(hi, t.entry) }
        val pad = (hi - lo).coerceAtLeast(hi * 1e-5) * 0.08
        lo -= pad; hi += pad
        fun y(p: Double) = (top + (h - top - bottom) * (1 - (p - lo) / (hi - lo))).toFloat()
        fun x(t: Long) = (((t - t0).toDouble() / stepMs) * slot + slot / 2).toFloat()
        val txt = Paint().apply { isAntiAlias = true; textSize = 10 * dp; color = android.graphics.Color.argb(200, 170, 180, 190) }
        drawIntoCanvas { cv ->
            for (g in 0..4) {
                val p = lo + (hi - lo) * g / 4
                val yy = y(p)
                drawLine(Color(0x33FFFFFF), Offset(0f, yy), Offset(w - axis, yy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
                cv.nativeCanvas.drawText(price(p), w - axis + 4 * dp, yy + 3 * dp, txt)
            }
        }
        for (c in vis) {
            val cx = x(c.time)
            val up = c.close >= c.open
            val col = if (up) UpC else DownC
            drawLine(col, Offset(cx, y(c.high)), Offset(cx, y(c.low)), 1.5f)
            val yo = y(c.open); val yc = y(c.close)
            val bw = slot * 0.7f
            drawRect(col, Offset(cx - bw / 2, minOf(yo, yc)), Size(bw, maxOf(2f, kotlin.math.abs(yo - yc))))
        }
        // trades: entry line, expiry line and countdown
        drawIntoCanvas { cv ->
            for (t in trades) {
                val col = if (t.up) UpC else DownC
                val ey = y(t.entry)
                val ex = x(t.openTime).coerceIn(0f, w - axis)
                drawLine(col, Offset(ex, ey), Offset(w - axis, ey), 2f)
                drawCircle(col, 5 * dp, Offset(ex, ey))
                val xe = x(t.expiryTime)
                if (xe in 0f..(w - axis)) {
                    drawLine(Color(0xFFE5483B), Offset(xe, top), Offset(xe, h - bottom), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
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
            drawIntoCanvas { cv -> cv.nativeCanvas.drawText(price(last), w - axis + 3 * dp, ly + 4 * dp, Paint().apply { isAntiAlias = true; textSize = 10 * dp; color = android.graphics.Color.WHITE; isFakeBoldText = true }) }
        }
    }
}

@Composable
fun TerminalScreen(vm: MainVM) {
    val fx = vm.forex
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var stake by remember { mutableStateOf("1000") }
    var expiry by remember { mutableIntStateOf(5) }
    var showPairs by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    val nowState = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val now = nowState.longValue
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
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

    @Composable fun chartBlock(m: Modifier) {
        Box(m) {
            TerminalChart(fx.tCandles, open, step, fx.tPrice, now, Modifier.fillMaxSize())
            if (fx.tCandles.isEmpty()) T(fx.tError ?: "Loading chart...", Hx.amber, 12.sp, modifier = Modifier.align(Alignment.Center))
            if (showPairs) {
                Column(Modifier.fillMaxSize().background(Hx.bg.copy(alpha = 0.97f)).padding(8.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.uppercase().filter { c -> c.isLetterOrDigit() || c == ' ' }.take(10) }, singleLine = true,
                        textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("search: EUR, GOLD, BTC...", Hx.dim, 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon, focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        for (a in Forex.quotexAssets.filter { query.isEmpty() || it.label.uppercase().replace("/", "").contains(query.replace("/", "")) }.take(80)) {
                            Row(Modifier.fillMaxWidth().clickable { fx.chooseTAsset(a); showPairs = false; query = "" }.padding(vertical = 9.dp, horizontal = 6.dp)) {
                                T(a.label, Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f))
                                T(a.group.uppercase(), Hx.dim, 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable fun tfRow() {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            for (tf in listOf("1m", "5m", "15m", "1h")) Ct(tf, fx.tTf == tf, Hx.cyan) { fx.chooseTTf(tf) }
            Spacer(Modifier.weight(1f))
            T(if (fx.tUpdated == 0L) "" else "updated ${clock.format(Date(fx.tUpdated))}", Hx.dim, 9.sp)
        }
    }

    @Composable fun header() {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            T("<", Hx.neon, 20.sp, bold = true, modifier = Modifier.clickable { vm.back() }.padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
            Column(Modifier.clickable { showPairs = !showPairs }.border(1.dp, Hx.line, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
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
            T("EXPIRATION  " + clock.format(Date(now + expiry * 60_000L)), Hx.dim, 10.sp, bold = true)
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
                }
            }
            T("Practice only. Closes at the price on this screen when time is up; a tie returns the stake. IQ Option prices, payouts and early sell are its own and can differ. This app never connects to IQ Option.", Hx.dim, 8.sp)
        }
    }

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        if (land) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxSize()) {
                    header(); summary(); chartBlock(Modifier.weight(1f).fillMaxWidth()); tfRow()
                }
                Column(Modifier.width(210.dp).fillMaxSize().verticalScroll(rememberScrollState())) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                header(); summary()
                chartBlock(Modifier.fillMaxWidth().height(320.dp)); tfRow()
                controls()
                T("Tip: rotate the phone sideways for the wide IQ Option style layout.", Hx.dim, 10.sp, modifier = Modifier.padding(8.dp))
            }
        }
    }
}
