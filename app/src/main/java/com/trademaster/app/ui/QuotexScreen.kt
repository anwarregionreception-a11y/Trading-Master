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
import androidx.compose.runtime.getValue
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
import com.trademaster.app.engine.QxVerdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Cq(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

@Composable
fun QuotexScreen(vm: MainVM) {
    val q = vm.quotex
    var query by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> QUOTEX SIGNALS", "Signal only. Nothing connects to Quotex.", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.uppercase().filter { c -> c.isLetterOrDigit() || c == ' ' }.take(10) }, singleLine = true,
                        textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("search pair (${Forex.quotexAssets.size}), e.g. EUR, GOLD, BTC", Hx.dim, 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon, focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val list = Forex.quotexAssets.filter { query.isEmpty() || it.label.uppercase().replace("/", "").contains(query.replace("/", "")) }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (list.isEmpty()) T("No pair matches.", Hx.dim, 11.sp)
                        for (a in list) Cq(a.label, a.label == q.asset.label, Hx.cyan) { q.chooseAsset(a) }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("EXPIRY of your trade", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in listOf(1, 2, 5, 15)) Cq("$m min", q.expiry == m, Hx.amber, Modifier.weight(1f)) { q.chooseExpiry(m) }
                    }
                    Spacer(Modifier.height(10.dp))
                    HxButton(if (q.busy) "READING CHART..." else "GET SIGNAL: ${q.asset.label}", if (q.busy) Hx.dim else Hx.neon, enabled = !q.busy) { q.getSignal() }
                    Spacer(Modifier.height(8.dp))
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    HxButton("FLOATING ANALYSER (over other apps)", Hx.amber) {
                        if (!android.provider.Settings.canDrawOverlays(ctx)) {
                            vm.say("Allow 'Display over other apps' for Trading Master, then come back and tap again.")
                            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else {
                            com.trademaster.app.alerts.OverlayService.start(ctx, q.asset.label, q.asset.yahoo)
                            vm.say("Floating window started. Open IQ Option and tap ANALYSE in the small window.")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HxButton("QUICK SIGNAL (floating, scans all forex pairs)", Hx.neon) {
                        if (!android.provider.Settings.canDrawOverlays(ctx)) {
                            vm.say("Allow 'Display over other apps' for Trading Master, then come back and tap again.")
                            ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else {
                            com.trademaster.app.alerts.QuickSignalService.start(ctx)
                            vm.say("Quick Signal started. Open your trading app: the small window scans by itself.")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HxButton("SCREEN READER (reads the chart on screen)", Hx.cyan) { vm.onScreenRead?.invoke() }
                    T("Experimental. Reads candles from a screenshot of the app you open, e.g. IQ Option.", Hx.dim, 9.sp, modifier = Modifier.padding(top = 2.dp))
                    q.error?.let { T("! $it", Hx.amber, 11.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            val r = q.result
            if (r != null) {
                Spacer(Modifier.height(10.dp))
                val col = when (r.verdict) { QxVerdict.UP -> Hx.neon; QxVerdict.DOWN -> Hx.red; else -> Hx.amber }
                Panel(Modifier.fillMaxWidth(), border = col) {
                    Column {
                        T("${q.resultAsset}   read at ${fmt.format(Date(q.resultAt))}   chart ${r.interval}", Hx.dim, 10.sp)
                        T(r.headline, col, 20.sp, bold = true)
                        T("Price at last closed candle: ${com.trademaster.app.data.fmtPrice(r.price)}", Hx.dim, 11.sp)
                        if (r.verdict != QxVerdict.WAIT) {
                            T("Evidence checklist: ${r.checks} of ${r.checksTotal} agree. This is NOT a win chance.", Hx.dim, 10.sp)
                            T("Open the trade now. This reading is for the next ${r.expiryMin} min only and goes stale quickly.", Hx.amber, 10.sp)
                        }
                        for (w in r.warnings) T("! $w", Hx.amber, 11.sp)
                    }
                }
                @Composable fun group(title: String, lines: List<String>) {
                    if (lines.isEmpty()) return
                    Spacer(Modifier.height(8.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            T(title, Hx.cyan, 11.sp, bold = true)
                            for (l in lines) T(l, Hx.text, 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HxButton("TRY THIS IN PRACTICE TERMINAL", Hx.cyan) { vm.forex.chooseTAsset(q.asset); vm.open(Screen.Terminal) }
                group("BUY / SELL RANGES", r.ranges)
                group("INDICATORS", r.indicators)
                group("PATTERNS (candle, chart, price action)", r.patterns)
                group("STRATEGIES (70 vote)", r.strategies)
                group("CONTEXT", r.context)
            }
            Spacer(Modifier.height(12.dp))
            T(
                "How this works: the app reads the real market chart (closed candles only) from a free public source, mixes indicators, patterns and a vote of 70 strategies, and answers UP, DOWN or WAIT. " +
                    "Quotex's own chart and weekend OTC prices are made by Quotex and cannot be read, so on weekends there is no signal. Prices can be 1 to 2 minutes behind. " +
                    "No accuracy has been measured, so no win percentage is shown. Binary options pay fixed profit and lose the whole stake: at 85% payout you must win 54% just to break even. " +
                    "Quotex is not regulated by a major authority. Practice first in the Forex section. Not financial advice.",
                Hx.dim, 9.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
