package com.trademaster.app.ui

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Binance
import com.trademaster.app.engine.Records
import java.util.Locale

@Composable
private fun C5(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

@Composable
fun RecordsScreen(vm: MainVM) {
    val rc = vm.records
    var open by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> STRATEGY RECORDS", "Which strategy hit the most TP on real past data", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Panel(Modifier.fillMaxWidth()) {
                Column {
                    T("CANDLE SIZE", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (iv in listOf("1m", "5m", "15m", "1h")) C5(iv, rc.interval == iv, Hx.cyan, Modifier.weight(1f)) { rc.chooseInterval(iv) }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("HOW MANY COINS (most traded first)", Hx.dim, 10.sp)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in listOf(10, 20, 40)) C5("$n", rc.coinCount == n, Hx.cyan, Modifier.weight(1f)) { rc.chooseCount(n) }
                    }
                    Spacer(Modifier.height(10.dp))
                    HxButton(if (rc.running) "RUNNING..." else "BUILD LEADERBOARD", if (rc.running) Hx.dim else Hx.neon) {
                        if (vm.coins.isEmpty()) vm.loadCoins()
                        rc.run(vm.coins.filter { it.quoteVolume >= 5_000_000 }.map { it.symbol }.ifEmpty { listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT") }, if (Binance.futures) "Futures" else "Spot")
                    }
                    if (rc.progress.isNotEmpty()) T(rc.progress, Hx.amber, 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            if (rc.rows.isEmpty() && !rc.running) {
                Panel(Modifier.fillMaxWidth()) { T("Tap BUILD LEADERBOARD. All 70 strategies are run on about 1000 recent candles of each coin and every signal is followed until it hits TP or SL.", Hx.dim, 11.sp) }
            }
            if (rc.rows.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    C5("MOST TP HITS", rc.sortMode == 0, Hx.neon, Modifier.weight(1f)) { rc.sortMode = 0 }
                    C5("BEST TP RATE", rc.sortMode == 1, Hx.amber, Modifier.weight(1f)) { rc.sortMode = 1 }
                }
                Spacer(Modifier.height(6.dp))
                T(rc.info, Hx.dim, 9.sp)
                if (rc.sortMode == 1) T("TP rate ranks only strategies with at least ${Records.MIN_FINISHED} finished trades.", Hx.dim, 9.sp)
                Spacer(Modifier.height(6.dp))
                val sorted = if (rc.sortMode == 0) rc.rows.sortedByDescending { it.tp }
                else rc.rows.filter { it.finished >= Records.MIN_FINISHED }.sortedByDescending { it.tpRate ?: 0.0 }
                for ((i, r) in sorted.withIndex()) {
                    val rate = r.tpRate
                    val good = (r.avgR ?: -1.0) > 0.05 && r.finished >= Records.MIN_FINISHED
                    Panel(Modifier.fillMaxWidth().clickable { open = if (open == r.id) null else r.id }, border = if (good) Hx.neon else Hx.line) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T("#${i + 1}", Hx.dim, 11.sp, modifier = Modifier.padding(end = 8.dp))
                                T(r.name, Hx.text, 12.sp, bold = true, modifier = Modifier.weight(1f))
                                T("TP ${r.tp}", Hx.neon, 12.sp, bold = true)
                                T("  SL ${r.sl}", Hx.red, 12.sp, bold = true)
                            }
                            T(
                                "${r.signals} signals, ${r.finished} finished, ${r.open} still open   " +
                                    (if (rate == null) "no finished trade" else String.format(Locale.US, "TP rate %.0f%%   avg %+.2fR before fees", rate, r.avgR) ) +
                                    if (r.finished in 1 until Records.MIN_FINISHED) "   SMALL SAMPLE" else "",
                                Hx.dim, 10.sp,
                            )
                            if (open == r.id) {
                                Spacer(Modifier.height(4.dp))
                                T("Best coins for this strategy (TP / SL):", Hx.dim, 10.sp)
                                for (c in r.coins.take(5)) T("${c.symbol.removeSuffix("USDT")}   TP ${c.tp}   SL ${c.sl}", Hx.text, 11.sp)
                                T("Tap the chart section of the app to try this strategy on a coin live.", Hx.dim, 9.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            T(
                "Honest note: this is history, not a promise. With reward:risk of 2, a strategy needs a TP rate above 33% just to break even before fees, " +
                    "and a high TP count can simply mean it gave many signals. Look at TP rate AND sample size. A strategy that did well on past data can fail on the next days. " +
                    "Green border = positive average R before fees with enough trades. Not financial advice.",
                Hx.dim, 9.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
