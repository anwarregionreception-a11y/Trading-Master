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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.BotOutcome
import com.trademaster.app.data.BotRecord
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.BotSignal
import com.trademaster.app.engine.TfMath
import com.trademaster.app.engine.Verdict
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
private fun C3(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

private fun verdictText(s: BotSignal) = when (s.verdict) {
    Verdict.BUY -> if (s.derivatives) "BUY / LONG" else "BUY"
    Verdict.SELL -> if (s.derivatives) "SELL / SHORT" else "SELL (close position)"
    Verdict.WAIT -> "WAIT / NO TRADE"
}

private fun verdictColor(v: Verdict) = when (v) { Verdict.BUY -> Hx.neon; Verdict.SELL -> Hx.red; Verdict.WAIT -> Hx.amber }

private fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return String.format(Locale.US, "%02d:%02d", s / 60, s % 60) }

@Composable
fun BotScreen(vm: MainVM) {
    val bot = vm.bot
    val ctx = LocalContext.current
    val voice = remember { Voice(ctx) }
    DisposableEffect(Unit) { onDispose { voice.shutdown() } }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    var speaking by remember { mutableStateOf(false) }
    val sg = bot.signal
    // the bot speaks only when it really has a result, and the mouth moves only while it speaks
    LaunchedEffect(bot.state, sg?.generatedAt) {
        if (bot.voice && sg != null && (bot.state == BotState.SIGNAL_READY || bot.state == BotState.WAITING)) {
            val text = if (sg.verdict == Verdict.WAIT) "No trade. Current market conditions do not provide sufficient evidence."
            else "Signal ready. ${if (sg.verdict == Verdict.BUY) "Buy" else "Sell"} ${sg.symbol.removeSuffix("USDT")}. Horizon ${sg.horizonMin} minutes. Confidence ${sg.confidence}. This is analysis, not advice."
            voice.speak(text); speaking = true; delay(text.length * 62L); speaking = false
        }
    }
    val accent = when {
        bot.state == BotState.SIGNAL_READY && sg != null -> verdictColor(sg.verdict)
        bot.state == BotState.WAITING -> Hx.amber
        bot.state == BotState.ERROR -> Hx.red
        else -> Hx.cyan
    }
    var showLog by remember { mutableStateOf(false) }
    var listMode by remember { mutableStateOf(0) }   // 0 top coins, 1 favorites, 2 recent
    var query by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US) }

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar(if (vm.screen == Screen.ModernAiSignal) "> MODERN AI SIGNAL" else "> TRADING MASTER AI", if (vm.screen == Screen.ModernAiSignal) "Adaptive strategy-family weighting for Crypto + Forex. Paper trading only." else "AI assistant. Decision support only, not a financial advisor.", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BotAvatar(bot.state, accent, speaking, Modifier.fillMaxWidth().widthIn(max = 300.dp).height(270.dp))
            }
            T(bot.state.label, accent, 16.sp, bold = true, modifier = Modifier.align(Alignment.CenterHorizontally))
            T(bot.detail, Hx.dim, 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 8.dp))
            Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
                T(if (showLog) "HIDE TASK LOG" else "SHOW TASK LOG", Hx.cyan, 10.sp, bold = true, modifier = Modifier.clickable { showLog = !showLog }.padding(6.dp))
                T(if (bot.voice) "VOICE ON" else "VOICE OFF", if (bot.voice) Hx.neon else Hx.dim, 10.sp, bold = true, modifier = Modifier.clickable { bot.chooseVoice(!bot.voice) }.padding(6.dp))
            }
            if (showLog) Panel(Modifier.fillMaxWidth()) {
                Column {
                    if (bot.log.isEmpty()) T("No work yet.", Hx.dim, 10.sp)
                    for (l in bot.log.takeLast(14)) T("+${l.ms}ms  ${l.text}", Hx.dim, 10.sp)
                }
            }
            Spacer(Modifier.height(10.dp))

            // ---- controls ----
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        C3("AUTO SCAN", bot.auto, Hx.neon, Modifier.weight(1f)) { bot.chooseAuto(true) }
                        C3("MANUAL", !bot.auto && listMode == 0, Hx.cyan, Modifier.weight(1f)) { bot.chooseAuto(false); listMode = 0 }
                        C3("FAVORITES", !bot.auto && listMode == 1, Hx.amber, Modifier.weight(1f)) { bot.chooseAuto(false); listMode = 1 }
                        C3("RECENT", !bot.auto && listMode == 2, Hx.dim, Modifier.weight(1f)) { bot.chooseAuto(false); listMode = 2 }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (bot.auto) {
                        T("Auto scan reads volume and spread of every USDT coin, drops illiquid ones, and fully analyses the 4 best readable markets. Speed of price is not used to pick a coin. Your manual coin is never changed.", Hx.dim, 10.sp)
                        T("COINS TO CHECK QUICKLY", Hx.dim, 10.sp, modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (n in listOf(12, 30, 60, 100)) C3("$n", bot.scanCoins == n, Hx.cyan, Modifier.weight(1f)) { bot.chooseScanCoins(n) }
                        }
                        T("Only coins with 10M+ USDT volume and a spread of 0.1% or less count. A bigger number can find fewer coins than chosen.", Hx.dim, 9.sp)
                    } else {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) }, singleLine = true,
                            textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("search coin (e.g. SOL)", Hx.dim, 11.sp) },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon, focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val pool = when {
                            query.isNotEmpty() -> vm.coins.filter { it.base.startsWith(query) }.take(10).map { it.symbol }
                            listMode == 1 -> bot.favorites
                            listMode == 2 -> bot.recents
                            else -> if (vm.coins.isEmpty()) listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT") else vm.coins.take(16).map { it.symbol }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (pool.isEmpty()) T("Nothing here yet.", Hx.dim, 11.sp)
                            for (s in pool) C3(s.removeSuffix("USDT"), s == bot.symbol, Hx.cyan) { bot.chooseSymbol(s) }
                        }
                        val c = vm.coins.firstOrNull { it.symbol == bot.symbol }
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                T("${bot.symbol.removeSuffix("USDT")} / USDT", Hx.text, 14.sp, bold = true)
                                if (c != null) T("${fmtPrice(c.price)}   24h ${String.format(Locale.US, "%+.2f%%", c.changePct)}   vol ${String.format(Locale.US, "$%.1fM", c.quoteVolume / 1e6)}", Hx.dim, 10.sp)
                            }
                            T(if (bot.symbol in bot.favorites) "FAVORITE *" else "+ FAVORITE", Hx.amber, 11.sp, bold = true, modifier = Modifier.clickable { bot.toggleFavorite(bot.symbol) }.padding(6.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("FORECAST HORIZON (how far ahead the signal looks)", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (h in listOf(1, 3, 5, 10, 15)) C3("${h}m", bot.horizon == h, Hx.neon, Modifier.weight(1f)) { bot.chooseHorizon(h) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("ANALYSIS CHARTS", Hx.dim, 10.sp, modifier = Modifier.weight(1f))
                        C3("AUTO", bot.tfAuto, Hx.cyan) { bot.chooseTfAuto(true) }
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        C3("MANUAL", !bot.tfAuto, Hx.cyan) { bot.chooseTfAuto(false) }
                    }
                    if (bot.tfAuto) T("Using ${TfMath.defaultTfs(bot.horizon).joinToString(" + ")} for a ${bot.horizon}-minute forecast.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 4.dp))
                    else Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (tf in listOf("1m", "3m", "5m", "10m", "15m", "1h")) C3(tf, tf in bot.manualTfs, Hx.cyan, Modifier.weight(1f)) { bot.toggleTf(tf) }
                    }
                    if (!bot.tfAuto) T("Pick 2 or 3 charts. The middle one is the main chart.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        C3("SPOT", !bot.derivatives, Hx.neon, Modifier.weight(1f)) { bot.chooseDerivatives(false) }
                        C3("DERIVATIVES", bot.derivatives, Hx.amber, Modifier.weight(1f)) { bot.chooseDerivatives(true) }
                    }
                    T(if (bot.derivatives) "Short signals are allowed. Futures fees are used." else "SELL means closing an existing position. No shorting.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(10.dp))
                    if (bot.auto) {
                        if (bot.scanning) HxButton("STOP SCAN", Hx.red) { bot.stopScan() } else HxButton("START SCAN", Hx.neon) { bot.startScan() }
                    } else HxButton(if (bot.busy) "WORKING..." else "ANALYZE NOW", Hx.neon, enabled = !bot.busy) { bot.analyzeNow() }
                    T("Paper trading only. The bot never places real orders.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 6.dp))
                    T("Strict High-quality signals trigger an Android heads-up popup with entry, TP and SL. Allow Trading Master notifications in Android settings. High is a confluence grade, not a guaranteed win rate.", Hx.amber, 10.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }

            // ---- result ----
            if (sg != null) { Spacer(Modifier.height(12.dp)); SignalCard(sg, now, fmt) }
            val ev = sg?.let { bot.evidence[it.symbol] }
            if (ev != null) {
                Spacer(Modifier.height(10.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        T("EVIDENCE ON THE CHART (${sg.symbol.removeSuffix("USDT")}, shown for BUY, SELL and WAIT)", Hx.cyan, 11.sp, bold = true)
                        for (l in ev) {
                            if (l == l.uppercase() || l.startsWith("CANDLE") || l.startsWith("CHART") || l.startsWith("TOP STRATEGIES")) T(l, Hx.amber, 10.sp, bold = true, modifier = Modifier.padding(top = 4.dp))
                            else T(l, Hx.text, 11.sp)
                        }
                        T("This is information only. It does not change the BUY / SELL / WAIT decision above.", Hx.dim, 9.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }

            if (bot.ranking.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                T("LAST SCAN RANKING", Hx.cyan, 12.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                Panel(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (r in bot.ranking) Row(verticalAlignment = Alignment.CenterVertically) {
                            T(r.symbol.removeSuffix("USDT"), Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f).clickable { bot.chooseAuto(false); bot.chooseSymbol(r.symbol) })
                            T(when (r.verdict) { Verdict.BUY -> "BUY"; Verdict.SELL -> "SELL"; Verdict.WAIT -> "WAIT" }, verdictColor(r.verdict), 12.sp, bold = true, modifier = Modifier.padding(end = 10.dp))
                            T("score ${String.format(Locale.US, "%+.2f", r.combined)}", Hx.dim, 11.sp)
                        }
                    }
                }
            }

            // ---- strategies on/off ----
            Spacer(Modifier.height(12.dp))
            T("STRATEGY FAMILIES (tap to switch off)", Hx.cyan, 12.sp, bold = true)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in bot.familyNames.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (name in n) C3(name, name !in bot.disabled, Hx.neon, Modifier.weight(1f)) { bot.toggleFamily(name) }
                    if (n.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            T("Strategies that measure the same thing are grouped and count as one opinion.", Hx.dim, 10.sp, modifier = Modifier.padding(top = 4.dp))

            // ---- history ----
            Spacer(Modifier.height(12.dp))
            HistoryBlock(bot.history, fmt)

            Spacer(Modifier.height(14.dp))
            T(
                "This is a research and decision-support tool. It does not guarantee profit. Short-term crypto moves are very hard to predict. " +
                    "A WAIT answer is a valid result. The strategy results shown are measured on this phone's own record, not promises.",
                Hx.dim, 10.sp,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SignalCard(s: BotSignal, now: Long, fmt: SimpleDateFormat) {
    val c = verdictColor(s.verdict)
    val left = s.expiresAt - now
    val step = TfMath.stepMs[s.mainTf] ?: 60_000L
    Panel(Modifier.fillMaxWidth(), border = c) {
        Column {
            T("${s.symbol.removeSuffix("USDT")} / USDT   price ${fmtPrice(s.price)}", Hx.dim, 11.sp)
            T(verdictText(s), c, 26.sp, bold = true)
            Row {
                T("Forecast ${s.horizonMin} min", Hx.text, 12.sp, bold = true, modifier = Modifier.weight(1f))
                T(if (s.verdict == Verdict.WAIT) "" else if (left > 0) "valid ${clock(left)}" else "EXPIRED", if (left > 0) Hx.neon else Hx.red, 12.sp, bold = true)
            }
            T("Analysis charts ${s.tfs.joinToString(" + ")}  (main ${s.mainTf})", Hx.dim, 10.sp)
            T("Current ${s.mainTf} candle is still forming, closes in ${clock(step - now % step)}", Hx.dim, 10.sp)
            T("Generated ${fmt.format(Date(s.generatedAt))}   data ${if (s.dataTime > 0) fmt.format(Date(s.dataTime)) else "-"} (UTC candle times shown in your local time)", Hx.dim, 10.sp)
            if (s.verdict != Verdict.WAIT) {
                Spacer(Modifier.height(8.dp))
                Row {
                    Column(Modifier.weight(1f)) { T("ENTRY REF", Hx.dim, 10.sp); T(fmtPrice(s.entry), Hx.text, 13.sp, bold = true) }
                    Column(Modifier.weight(1f)) { T("STOP / INVALID", Hx.dim, 10.sp); T(fmtPrice(s.sl), Hx.red, 13.sp, bold = true) }
                    Column(horizontalAlignment = Alignment.End) { T("TAKE PROFIT", Hx.dim, 10.sp); T("${fmtPrice(s.tp1)} / ${fmtPrice(s.tp2)}", Hx.neon, 12.sp, bold = true) }
                }
                T("Risk : reward = 1 : 1.5 and 1 : 3. Costs about ${String.format(Locale.US, "%.3f", s.costPct * 100)}% round trip (fees + spread + slippage).", Hx.dim, 10.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(6.dp))
                T("Confidence: ${s.confidence}", c, 14.sp, bold = true)
                T("Probability not yet validated. Confidence is a checklist of agreeing evidence, not a chance of winning.", Hx.amber, 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            s.regime?.let {
                T("Regime: ${it.regime.label} (${(it.confidence * 100).toInt()}% sure)", Hx.cyan, 12.sp, bold = true)
                T(it.features.joinToString("  |  "), Hx.dim, 9.sp)
            }
            if (s.readings.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                for (r in s.readings) T(
                    "${r.tf}: ${if (r.score > 0.05) "BULLISH" else if (r.score < -0.05) "BEARISH" else "NEUTRAL"}  score ${String.format(Locale.US, "%+.2f", r.score)}  trend ${when (r.trend) { 1 -> "up"; -1 -> "down"; else -> "mixed" }}",
                    if (r.score > 0.05) Hx.neon else if (r.score < -0.05) Hx.red else Hx.dim, 11.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            T("WHY", Hx.cyan, 11.sp, bold = true)
            for (r in s.reasons) T("+ $r", Hx.text, 11.sp)
            if (s.supportResistance.isNotEmpty()) T(s.supportResistance, Hx.dim, 10.sp)
            if (s.warnings.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                for (w in s.warnings) T("! $w", Hx.amber, 11.sp)
            }
            val main = s.readings.firstOrNull { it.tf == s.mainTf }
            if (main != null) {
                Spacer(Modifier.height(8.dp))
                T("STRATEGY FAMILIES ON ${s.mainTf}", Hx.cyan, 11.sp, bold = true)
                for (v in main.votes) T(
                    "${if (v.stance == 1) "▲" else if (v.stance == -1) "▼" else "-"} ${v.family.name}  (${v.buyN} buy / ${v.sellN} sell)",
                    if (v.stance == 1) Hx.neon else if (v.stance == -1) Hx.red else Hx.dim, 10.sp,
                )
            }
        }
    }
}

@Composable
private fun HistoryBlock(history: List<BotRecord>, fmt: SimpleDateFormat) {
    var period by remember { mutableStateOf(0) } // 0 today, 1 last 7 calendar days, 2 all time
    val now = System.currentTimeMillis()
    val start = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (period == 1) add(Calendar.DAY_OF_YEAR, -6)
    }.timeInMillis
    val shown = when (period) {
        0 -> history.filter { it.generatedAt >= start && it.generatedAt <= now }
        1 -> history.filter { it.generatedAt >= start && it.generatedAt <= now }
        else -> history
    }
    T("SIGNAL HISTORY AND PAPER RESULTS", Hx.cyan, 12.sp, bold = true)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        C3("TODAY", period == 0, Hx.neon, Modifier.weight(1f)) { period = 0 }
        C3("7 DAYS", period == 1, Hx.cyan, Modifier.weight(1f)) { period = 1 }
        C3("ALL TIME", period == 2, Hx.amber, Modifier.weight(1f)) { period = 2 }
    }
    Spacer(Modifier.height(6.dp))
    val done = shown.filter { it.outcome != BotOutcome.OPEN }
    val good = done.count { it.outcome == BotOutcome.TP || it.outcome == BotOutcome.WIN_AT_EXPIRY }
    Panel(Modifier.fillMaxWidth()) {
        Column {
            T("${shown.size} signals given, ${done.size} finished, ${shown.size - done.size} open", Hx.text, 12.sp, bold = true)
            if (done.isNotEmpty()) {
                T("$good of ${done.size} finished signals ended in profit after costs (${done.count { it.outcome == BotOutcome.TP }} hit take-profit, ${done.count { it.outcome == BotOutcome.SL }} hit the stop).", Hx.text, 11.sp)
            }
            T(if (done.size < 100) "Probability not yet validated: fewer than 100 finished signals (${done.size})." else "100+ finished signals recorded. Still only this phone's own record, not a promise.", Hx.amber, 10.sp)
            T("A signal is judged after its horizon ends, using real 1-minute prices. If both stop and target are touched in one minute the stop counts.", Hx.dim, 10.sp)
        }
    }
    Spacer(Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in shown.take(40)) {
            val (txt, col) = when (r.outcome) {
                BotOutcome.OPEN -> "OPEN" to Hx.amber
                BotOutcome.TP -> "TP HIT" to Hx.neon
                BotOutcome.SL -> "STOP HIT" to Hx.red
                BotOutcome.WIN_AT_EXPIRY -> "PROFIT AT END" to Hx.neon
                BotOutcome.LOSS_AT_EXPIRY -> "LOSS AT END" to Hx.red
            }
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    Row {
                        T("${r.symbol.removeSuffix("USDT")} ${if (r.buy) "BUY" else "SELL"} ${r.horizonMin}m  ${r.confidence}", if (r.buy) Hx.neon else Hx.red, 12.sp, bold = true, modifier = Modifier.weight(1f))
                        T(txt, col, 11.sp, bold = true)
                    }
                    T("${fmt.format(Date(r.generatedAt))}  entry ${fmtPrice(r.entry)}  SL ${fmtPrice(r.sl)}  TP ${fmtPrice(r.tp1)}  ${r.regime}", Hx.dim, 9.sp)
                }
            }
        }
    }
}
