package com.trademaster.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.ScanSignal
import com.trademaster.app.engine.ScanStats
import com.trademaster.app.engine.ScanStatus
import com.trademaster.app.engine.Side
import com.trademaster.app.engine.Scan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun sideColor(s: Side) = if (s == Side.BUY) Hx.neon else Hx.red
private fun sideName(s: Side) = if (s == Side.BUY) "BUY" else "SELL"

/** Same blip position for the same coin every time. */
private fun blip(symbol: String): Pair<Float, Float> {
    val h = symbol.hashCode()
    val angle = ((h and 0xFFFF) / 65535f) * 360f
    val radius = 0.25f + (((h ushr 16) and 0xFFFF) / 65535f) * 0.7f
    return angle to radius
}

@Composable
private fun Radar(vm: MainVM, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "radar")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    val pulse by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    val now = System.currentTimeMillis()
    val hot = vm.scanSignals.filter { now - it.found < 15 * 60_000 }
    val scanning = vm.scanOn
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 - 4f
        drawCircle(Hx.neon.copy(alpha = 0.05f), r, c)
        for (k in 1..4) drawCircle(Hx.neon.copy(alpha = 0.28f), r * k / 4f, c, style = Stroke(1.2f))
        drawLine(Hx.neon.copy(alpha = 0.22f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.2f)
        drawLine(Hx.neon.copy(alpha = 0.22f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.2f)
        if (scanning) {
            rotate(sweep, c) {
                drawCircle(
                    Brush.sweepGradient(0f to Color.Transparent, 0.72f to Color.Transparent, 1f to Hx.neon.copy(alpha = 0.55f), center = c),
                    r, c,
                )
                drawLine(Hx.neon, c, Offset(c.x + r, c.y), 3f)
            }
        }
        // coins being watched
        for ((i, sym) in vm.scanSymbols.withIndex()) {
            val (ang, rad) = blip(sym)
            val a = ang * (PI / 180.0).toFloat()
            val p = Offset(c.x + cos(a) * r * rad, c.y + sin(a) * r * rad)
            // glow right after the sweep passes
            val diff = ((sweep - ang) % 360f + 360f) % 360f
            val glow = if (scanning) (1f - diff / 160f).coerceIn(0f, 1f) else 0f
            val active = scanning && i == vm.scanCursor
            drawCircle(Hx.neon.copy(alpha = 0.25f + 0.75f * glow), if (active) 7f else 4f, p)
            if (active) drawCircle(Hx.cyan, 12f, p, style = Stroke(2f))
        }
        // fresh signals
        for (sg in hot) {
            val (ang, rad) = blip(sg.symbol)
            val a = ang * (PI / 180.0).toFloat()
            val p = Offset(c.x + cos(a) * r * rad, c.y + sin(a) * r * rad)
            val col = sideColor(sg.side)
            drawCircle(col, 8f, p)
            drawCircle(col.copy(alpha = 1f - pulse * 0.7f), 10f + 22f * pulse, p, style = Stroke(2.5f))
        }
        drawCircle(Hx.neon, 5f, c)
    }
}

@Composable
private fun Chip2(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(vertical = 9.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

@Composable
fun ScannerScreen(vm: MainVM) {
    var view by remember { mutableStateOf(0) }       // 0 = all signals that came, 1 = followed
    var filter by remember { mutableStateOf("all") }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    val base = if (view == 1) vm.scanSignals.filter { it.followed } else vm.scanSignals
    val shown = base.filter { filter == "all" || it.interval == filter }
    val st = Scan.stats(shown)
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> SIGNAL SCANNER", "Radar asks all strategies about the top coins", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Radar(vm, Modifier.fillMaxWidth().widthIn(max = 320.dp).aspectRatio(1f).align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(6.dp))
            T(vm.scanStatusText, if (vm.scanOn) Hx.neon else Hx.dim, 12.sp, bold = true, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (iv in listOf("1m", "5m", "15m")) Chip2(iv, vm.scanInterval == iv, Hx.cyan, Modifier.weight(1f)) { vm.chooseScanInterval(iv) }
            }
            Spacer(Modifier.height(8.dp))
            T("Which strategies vote", Hx.dim, 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Chip2("ALL 70", vm.scanPanel >= 50, Hx.cyan, Modifier.weight(1f)) { vm.chooseScanPanel(70) }
                Chip2("POPULAR 20", vm.scanPanel < 50, Hx.cyan, Modifier.weight(1f)) { vm.chooseScanPanel(20) }
            }
            Spacer(Modifier.height(8.dp))
            T("How many coins to scan (most liquid first)", Hx.dim, 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                for (n in listOf(30, 60, 100)) Chip2("$n", vm.scanCoins == n, Hx.cyan, Modifier.weight(1f)) { vm.chooseScanCoins(n) }
            }
            T("More coins = more chances but slower cycles and more battery and data. Coins need 24h volume over 5M USDT and a tight spread.", Hx.dim, 9.sp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(8.dp))
            T("How many of the voting strategies must agree", Hx.dim, 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                for (m in listOf(60, 70, 80, 90)) Chip2("$m%", vm.scanMin == m, Hx.amber, Modifier.weight(1f)) { vm.chooseScanMin(m) }
            }
            Spacer(Modifier.height(10.dp))
            HxButton(if (vm.scanOn) "STOP SCANNING" else "START SCANNING", if (vm.scanOn) Hx.red else Hx.neon) { vm.toggleScan() }
            if (vm.scanOn) T("Keeps scanning in the background. A small notification stays on while it runs.", Hx.neon, 10.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(6.dp))
            val ctx = androidx.compose.ui.platform.LocalContext.current
            T(
                "ALLOW BACKGROUND (battery settings)", Hx.cyan, 11.sp, bold = true,
                modifier = Modifier.clickable {
                    try { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                }.padding(vertical = 6.dp),
            )
            T(
                "Every cycle each coin is shown to the strategies you chose. A strategy votes BUY or SELL if it gave that signal in the last ${com.trademaster.app.engine.Consensus.WINDOW} candles. " +
                    "A strategy with no recent signal stays silent and is not counted. An alert needs enough voters and the agreement you picked. " +
                    "Agreement is NOT the chance of winning. Stop = 1.5 x ATR, target = 2 x the stop distance. Scans the 30 biggest coins.",
                Hx.dim, 10.sp,
            )
            Spacer(Modifier.height(14.dp))
            T("SIGNAL RECORD", Hx.cyan, 13.sp, bold = true)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip2("ALL SIGNALS", view == 0, Hx.neon, Modifier.weight(1f)) { view = 0 }
                Chip2("I FOLLOWED", view == 1, Hx.amber, Modifier.weight(1f)) { view = 1 }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((k, label) in listOf("all" to "ALL", "1m" to "1m", "5m" to "5m", "15m" to "15m")) Chip2(label, filter == k, Hx.cyan, Modifier.weight(1f)) { filter = k }
            }
            Spacer(Modifier.height(8.dp))
            StatsCard(st, if (view == 1) "Signals you followed" else "All signals the scanner found")
            Spacer(Modifier.height(10.dp))
            if (shown.isEmpty()) T(if (view == 1) "You have not followed any signal yet." else "No signals yet. Start the scanner and wait for the next closed candles.", Hx.dim, 12.sp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (sg in shown.take(80)) SignalRow(vm, sg, fmt)
            }
            Spacer(Modifier.height(14.dp))
            T("The record counts signals that reached the target or stop on real prices. Past results do not promise future results.", Hx.dim, 10.sp)
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StatsCard(st: ScanStats, title: String) {
    Panel(Modifier.fillMaxWidth(), border = Hx.cyan.copy(alpha = 0.6f)) {
        Column {
            T(title, Hx.dim, 11.sp)
            Spacer(Modifier.height(6.dp))
            Row {
                Stat("TOTAL", "${st.total}", Hx.text, Modifier.weight(1f))
                Stat("TP HIT", "${st.tp}", Hx.neon, Modifier.weight(1f))
                Stat("SL HIT", "${st.sl}", Hx.red, Modifier.weight(1f))
                Stat("OPEN", "${st.open}", Hx.amber, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            val hr = st.hitRate
            T(
                if (hr == null) "Hit rate: no finished signals yet" else String.format(Locale.US, "Hit rate: %.0f%% of %d finished (TP before SL)", hr, st.finished),
                Hx.text, 12.sp, bold = true,
            )
            if (st.expired > 0) T("${st.expired} ended with neither (time ran out)", Hx.dim, 10.sp)
            if (st.finished in 1..29) T("Under 30 finished signals: too few to trust this percentage.", Hx.dim, 10.sp)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) { T(label, Hx.dim, 10.sp); T(value, color, 20.sp, bold = true) }
}

@Composable
private fun SignalRow(vm: MainVM, sg: ScanSignal, fmt: SimpleDateFormat) {
    val c = sideColor(sg.side)
    val (stText, stColor) = when (sg.status) {
        ScanStatus.OPEN -> "OPEN" to Hx.amber
        ScanStatus.TP -> "TP HIT" to Hx.neon
        ScanStatus.SL -> "SL HIT" to Hx.red
        ScanStatus.EXPIRED -> "EXPIRED" to Hx.dim
    }
    Panel(Modifier.fillMaxWidth(), border = c.copy(alpha = 0.55f)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { vm.openCoin(sg.symbol, Screen.Scanner) }) {
                    T("${sg.symbol.removeSuffix("USDT")}  ${sideName(sg.side)}  ${sg.interval}${if (sg.followed) "  [FOLLOWED]" else ""}", c, 13.sp, bold = true)
                    T(
                        "${fmt.format(Date(sg.found))}   " + if (sg.voters > 0) "${sg.agree} of ${sg.voters} strategies agree (${sg.confirm}%)" else "confirmation ${sg.confirm}%",
                        Hx.dim, 10.sp,
                    )
                }
                T(stText, stColor, 12.sp, bold = true)
            }
            Spacer(Modifier.height(4.dp))
            T("Entry ${fmtPrice(sg.entry)}   TP ${fmtPrice(sg.tp)}   SL ${fmtPrice(sg.sl)}", Hx.text, 11.sp)
            if (!sg.followed && sg.status == ScanStatus.OPEN) {
                Spacer(Modifier.height(6.dp))
                T("+ FOLLOW", Hx.amber, 12.sp, bold = true, modifier = Modifier.clickable { vm.scanFollow(sg.id) }.padding(vertical = 4.dp))
            }
        }
    }
}

/** The big popup. The screen behind it is blurred and dimmed, the border pulses like it is breathing. */
@Composable
fun ScanPopup(vm: MainVM) {
    val sg = vm.scanPopup ?: return
    val t = rememberInfiniteTransition(label = "breath")
    val breath by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "b")
    val scale by t.animateFloat(0.985f, 1.015f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "s")
    val c = sideColor(sg.side)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).clickable(enabled = true) {}, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(20.dp).fillMaxWidth().widthIn(max = 420.dp)
                .graphicsScale(scale)
                .background(Color(0xFF050C09), RoundedCornerShape(18.dp))
                .border(2.5.dp, c.copy(alpha = breath), RoundedCornerShape(18.dp))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("SIGNAL DETECTED", Hx.amber, 12.sp, bold = true, modifier = Modifier.weight(1f))
                if (vm.scanQueue.size > 1) T("+${vm.scanQueue.size - 1} more", Hx.dim, 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            T(sg.symbol.removeSuffix("USDT") + " / USDT", Hx.text, 24.sp, bold = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(sideName(sg.side), c, 34.sp, bold = true)
                Spacer(Modifier.padding(horizontal = 6.dp))
                T("${sg.interval} chart", Hx.dim, 13.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Column(Modifier.weight(1f)) { T("ENTRY", Hx.dim, 10.sp); T(fmtPrice(sg.entry), Hx.text, 15.sp, bold = true) }
                Column(Modifier.weight(1f)) { T("TAKE PROFIT", Hx.dim, 10.sp); T(fmtPrice(sg.tp), Hx.neon, 15.sp, bold = true) }
                Column(horizontalAlignment = Alignment.End) { T("STOP LOSS", Hx.dim, 10.sp); T(fmtPrice(sg.sl), Hx.red, 15.sp, bold = true) }
            }
            Spacer(Modifier.height(10.dp))
            T(if (sg.voters > 0) "${sg.agree} of ${sg.voters} strategies say ${sideName(sg.side)}" else "Technical confirmation ${sg.confirm}%", Hx.cyan, 14.sp, bold = true)
            if (sg.voters > 0) T("${sg.panel} strategies asked, ${sg.panel - sg.voters} had no opinion.", Hx.dim, 10.sp)
            Box(Modifier.fillMaxWidth().height(6.dp).padding(top = 2.dp).background(Hx.line, RoundedCornerShape(3.dp))) {
                Box(Modifier.fillMaxWidth(sg.confirm / 100f).height(6.dp).background(c, RoundedCornerShape(3.dp)))
            }
            Spacer(Modifier.height(4.dp))
            if (sg.who.isNotEmpty()) T("e.g. ${sg.who}", Hx.dim, 10.sp)
            T("Agreement of the strategies. Not a chance of winning.", Hx.dim, 10.sp)
            Spacer(Modifier.height(14.dp))
            HxButton("FOLLOW THIS SIGNAL", c) { vm.scanFollow(sg.id) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { HxButton("OPEN CHART", Hx.cyan) { vm.scanOpenChart() } }
                Box(Modifier.weight(1f)) { HxButton("SKIP", Hx.dim) { vm.scanSkip() } }
            }
        }
    }
}

private fun Modifier.graphicsScale(s: Float): Modifier = this.then(Modifier.graphicsLayer(scaleX = s, scaleY = s))
