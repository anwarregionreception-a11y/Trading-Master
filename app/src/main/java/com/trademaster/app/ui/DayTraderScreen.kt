package com.trademaster.app.ui

import android.content.Context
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Binance
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.DayTrader
import com.trademaster.app.engine.Dir
import com.trademaster.app.engine.Market
import com.trademaster.app.engine.Paper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private class Found(val symbol: String, val setup: DayTrader.Setup)

private fun n2(v: Double) = String.format(Locale.US, "%.2f", v)

/** Closed candles of the current UTC day. */
private suspend fun today(symbol: String): List<Candle> {
    val now = System.currentTimeMillis()
    return Binance.candlesSince(symbol, "5m", DayTrader.dayStart(now)).filter { it.time + DayTrader.BAR <= now }
}

private fun stateText(s: DayTrader.Setup) = when (s.state) {
    DayTrader.State.FORMING -> "RANGE FORMING (first 15 minutes)"
    DayTrader.State.WAITING -> "WAITING: needs a close above ${fmtPrice(s.high)}"
    DayTrader.State.TRIGGERED -> "TRIGGERED at ${fmtPrice(s.plan!!.entry)}"
    DayTrader.State.FINISHED -> "OVER: already hit its stop or target, or the day ended"
    DayTrader.State.TOO_TIGHT -> "SKIP: stop too close, fees would eat it"
    DayTrader.State.EXPIRED -> "NO BREAKOUT TODAY"
    DayTrader.State.NO_DATA -> "NO DATA for today's opening range"
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' }.take(10)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp),
        label = { T(label, Hx.dim, 10.sp) },
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = Hx.neon),
        modifier = modifier,
    )
}

@Composable
fun DayTraderScreen(vm: MainVM) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.applicationContext.getSharedPreferences("tm_day", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var symbol by remember { mutableStateOf("BTCUSDT") }
    var rr by remember { mutableStateOf(2.0) }
    var maxLoss by remember { mutableStateOf(prefs.getString("maxLoss", "50")!!) }
    var dayLimit by remember { mutableStateOf(prefs.getString("dayLimit", "150")!!) }
    var maxTrades by remember { mutableStateOf(prefs.getString("maxTrades", "3")!!) }
    var found by remember { mutableStateOf<List<Found>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanNote by remember { mutableStateOf("") }
    var setup by remember { mutableStateOf<DayTrader.Setup?>(null) }
    var replay by remember { mutableStateOf<DayTrader.Replay?>(null) }
    var replaying by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun save(key: String, v: String) = prefs.edit().putString(key, v).apply()

    // refresh the chosen coin every 20 s while the screen is open
    LaunchedEffect(symbol, rr, vm.futuresData) {
        setup = null; replay = null; message = null
        while (true) {
            try {
                setup = DayTrader.setup(today(symbol), rr)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Could not load $symbol: ${e.message}"
            }
            delay(20_000)
        }
    }

    fun scan() {
        scanning = true; found = emptyList(); scanNote = ""
        scope.launch {
            val list = vm.coins.filter { it.base !in listOf("USDC", "FDUSD", "TUSD", "USDP", "DAI", "EUR", "USD1") }.take(40)
            var failed = 0
            val out = ArrayList<Found>()
            for ((i, c) in list.withIndex()) {
                scanNote = "scanning ${i + 1} / ${list.size}"
                try {
                    val s = DayTrader.setup(today(c.symbol), rr)
                    if (s.state == DayTrader.State.TRIGGERED || s.state == DayTrader.State.WAITING) out.add(Found(c.symbol, s))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) { failed++ }
            }
            found = out.sortedWith(compareBy<Found> { it.setup.state != DayTrader.State.TRIGGERED }.thenBy { (it.setup.high - it.setup.last) / it.setup.high })
            scanNote = if (list.isEmpty()) "Coin list is still loading. Try again." else "${out.size} open setups in ${list.size} coins" + if (failed > 0) ", $failed failed to load" else ""
            scanning = false
        }
    }

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> DAY TRADER", "Opening-range breakout, long only, paper money", onBack = { vm.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            T("One day = one UTC day (starts 5:00 AM Pakistan). The first 15 minutes make the range. A 5-minute close above it is the entry.", Hx.dim, 10.sp)
            Spacer(Modifier.height(10.dp))

            T("1. YOUR LIMITS (USDT)", Hx.cyan, 12.sp, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField("max loss/trade", maxLoss, Modifier.weight(1f)) { maxLoss = it; save("maxLoss", it) }
                NumberField("max loss/day", dayLimit, Modifier.weight(1f)) { dayLimit = it; save("dayLimit", it) }
                NumberField("trades/day", maxTrades, Modifier.weight(1f)) { maxTrades = it; save("maxTrades", it) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (v in listOf(1.0, 2.0)) {
                    val on = rr == v
                    Box(
                        Modifier.weight(1f).border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(8.dp))
                            .background(if (on) Hx.neon.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable { rr = v }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { T("TARGET ${v.toInt()}R", if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
                }
            }

            Spacer(Modifier.height(14.dp))
            T("2. SCANNER", Hx.cyan, 12.sp, bold = true)
            Spacer(Modifier.height(6.dp))
            HxButton(if (scanning) "SCANNING..." else "SCAN TOP 40 COINS", Hx.amber, enabled = !scanning) { scan() }
            if (scanNote.isNotEmpty()) T(scanNote, Hx.dim, 10.sp)
            for (f in found.take(12)) {
                Row(Modifier.fillMaxWidth().clickable { symbol = f.symbol }.padding(vertical = 8.dp)) {
                    T(f.symbol.removeSuffix("USDT"), Hx.text, 13.sp, bold = true, modifier = Modifier.weight(1f))
                    T(
                        if (f.setup.state == DayTrader.State.TRIGGERED) "TRIGGERED" else "${n2((f.setup.high - f.setup.last) / f.setup.last * 100)}% below breakout",
                        if (f.setup.state == DayTrader.State.TRIGGERED) Hx.neon else Hx.dim, 12.sp,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            T("3. ENTRY AND EXIT", Hx.cyan, 12.sp, bold = true)
            CoinPicker(vm, symbol, Hx.neon) { symbol = it }
            Spacer(Modifier.height(8.dp))
            val s = setup
            val plan = s?.plan
            val live = s?.state == DayTrader.State.TRIGGERED
            Panel(Modifier.fillMaxWidth(), border = if (live) Hx.neon else Hx.line) {
                Column {
                    T(symbol.removeSuffix("USDT") + " / USDT", Hx.dim, 11.sp)
                    T(if (s == null) "loading..." else stateText(s), if (live) Hx.neon else Hx.amber, 14.sp, bold = true)
                    if (s != null && s.high > 0) T("Range ${fmtPrice(s.low)} to ${fmtPrice(s.high)}  |  last close ${fmtPrice(s.last)}", Hx.text, 11.sp)
                    if (plan != null && live) {
                        T("Stop ${fmtPrice(plan.stop)}  |  Target ${fmtPrice(plan.target)}", Hx.text, 13.sp, bold = true)
                        T("Close it yourself by 23:55 UTC (4:55 AM Pakistan) if neither is hit.", Hx.dim, 10.sp)
                    }
                }
            }

            if (plan != null && live) {
                Spacer(Modifier.height(14.dp))
                T("4. TIME MACHINE", Hx.cyan, 12.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                HxButton(if (replaying) "REPLAYING..." else "REPLAY 10,000 TIMES", Hx.cyan, enabled = !replaying) {
                    replaying = true; replay = null; message = null
                    val coin = symbol
                    val want = rr
                    scope.launch {
                        try {
                            val start = DayTrader.dayStart(System.currentTimeMillis())
                            val history = Binance.candlesPaged(coin, "5m", 31 * DayTrader.SLOTS).filter { it.time < start }
                            val bars = today(coin)
                            val last = bars.last()
                            val r = withContext(Dispatchers.Default) {
                                DayTrader.replay(history, plan, last.close, DayTrader.slot(last.time) + 1, want, Paper.FEE_SPOT)
                            }
                            if (coin == symbol && want == rr) {
                                replay = r
                                if (r == null) message = "Not enough history for this coin."
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = "Replay failed: ${e.message}"
                        }
                        replaying = false
                    }
                }
                replay?.let { r ->
                    Spacer(Modifier.height(6.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Column {
                            T("Target first ${n2(r.targetPct)}%  |  stop first ${n2(r.stopPct)}%  |  neither ${n2(r.openPct)}%", Hx.text, 12.sp)
                            T("Average result ${n2(r.avgR)}R after fees", Hx.text, 12.sp, bold = true)
                            T("Past ${r.pastDays} days: fired ${r.fired}, target ${r.hit}, stop ${r.stopped}, neither ${r.neither}, average ${n2(r.pastAvgR)}R", Hx.dim, 11.sp)
                            T(DayTrader.verdict(r), Hx.amber, 12.sp, bold = true)
                            T("A simulation from past candles, not a prediction.", Hx.dim, 10.sp)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                T("5. SIZE, RISK CHECK, PAPER BUY", Hx.cyan, 12.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                val account = vm.paper
                val size = DayTrader.size(plan.entry, plan.stop, maxLoss.toDoubleOrNull() ?: 0.0, account.balance, Paper.FEE_SPOT)
                val dayStart = DayTrader.dayStart(System.currentTimeMillis())
                val closedToday = account.history.filter { it.closeTime >= dayStart }
                val usedRisk = -closedToday.sumOf { minOf(0.0, it.pnl) } +
                    account.positions.sumOf { p -> p.sl?.let { maxOf(0.0, (p.entry - it) * p.qty * if (p.dir == Dir.LONG) 1 else -1) } ?: p.margin }
                val trades = account.history.count { it.openTime >= dayStart } + account.positions.count { it.openTime >= dayStart }
                val blocked = size.error ?: DayTrader.riskCheck(size.lossAtStop, usedRisk, dayLimit.toDoubleOrNull() ?: 0.0, trades, maxTrades.toIntOrNull() ?: 0)
                if (size.error == null) {
                    T("Buy ${String.format(Locale.US, "%.6f", size.qty)} ${symbol.removeSuffix("USDT")} (about $${n2(size.cost)})", Hx.text, 12.sp, bold = true)
                    T("Loss at stop with fees: about $${n2(size.lossAtStop)}. It can be worse in a fast market.", Hx.dim, 10.sp)
                }
                T(if (blocked == null) "RISK CHECK: PASS" else "BLOCKED: $blocked", if (blocked == null) Hx.neon else Hx.red, 12.sp, bold = true)
                Spacer(Modifier.height(6.dp))
                HxButton("PAPER BUY (fake money)", Hx.neon, enabled = blocked == null) {
                    val coin = symbol
                    scope.launch {
                        message = try {
                            val price = Binance.prices(listOf(coin))[coin]
                            val now = price?.let { DayTrader.size(it, plan.stop, maxLoss.toDoubleOrNull() ?: 0.0, vm.paper.balance, Paper.FEE_SPOT) }
                            when {
                                price == null || now == null -> "No live price. Nothing was bought."
                                price <= plan.stop || price >= plan.target -> "Price already passed the stop or target. Nothing was bought."
                                price > plan.entry + (plan.entry - plan.stop) / 2 -> "Price has run too far above the entry. Do not chase."
                                now.error != null -> now.error
                                else -> vm.dayBuy(coin, price, now.cost, plan.target, plan.stop)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            "Failed: ${e.message}"
                        }
                    }
                }
            }

            message?.let { T(it, Hx.amber, 12.sp, bold = true, modifier = Modifier.padding(vertical = 8.dp)) }
            Spacer(Modifier.height(10.dp))
            HxButton("OPEN PAPER TRADING (positions)", Hx.cyan) { vm.open(Screen.Paper) }
            Spacer(Modifier.height(8.dp))
            T("Educational only, not financial advice. Most day traders lose money. This screen never places a real order. Based on the MIT day-trader-skill by Jake Schincariol.", Hx.dim, 10.sp)
            Spacer(Modifier.height(20.dp))
        }
    }
}
