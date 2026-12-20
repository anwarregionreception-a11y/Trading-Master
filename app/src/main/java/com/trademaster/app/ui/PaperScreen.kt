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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Dir
import com.trademaster.app.engine.Market
import com.trademaster.app.engine.Paper
import com.trademaster.app.engine.PaperPosition
import com.trademaster.app.engine.PaperTrade
import java.math.BigDecimal
import java.math.MathContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun usd(v: Double) = String.format(Locale.US, "%s$%,.2f", if (v < 0) "-" else "", kotlin.math.abs(v))
private fun signed(v: Double) = String.format(Locale.US, "%s$%,.2f", if (v >= 0) "+" else "-", kotlin.math.abs(v))
private fun raw(v: Double) = BigDecimal(v).round(MathContext(7)).stripTrailingZeros().toPlainString()
private val LEVS = listOf(1, 2, 3, 5, 10, 20, 50, 100)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text,
    focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim, cursorColor = Hx.neon,
)

@Composable
private fun Chip(label: String, on: Boolean, color: Color = Hx.neon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.border(1.dp, if (on) color else Hx.line, RoundedCornerShape(8.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) color else Hx.dim, 12.sp, bold = on) }
}

@Composable
fun PaperScreen(vm: MainVM) {
    var tab by remember { mutableStateOf(0) }
    val prices = vm.paperPrices
    val acc = vm.paper
    val eq = acc.equity(prices)
    val un = acc.unrealized(prices)
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> PAPER TRADING", "Practice money only. No real orders, ever.", onBack = { vm.back() })
        Panel(Modifier.fillMaxWidth().padding(horizontal = 12.dp), border = Hx.cyan.copy(alpha = 0.6f)) {
            Row {
                Column(Modifier.weight(1f)) { T("EQUITY", Hx.dim, 10.sp); T(usd(eq), Hx.text, 18.sp, bold = true) }
                Column(Modifier.weight(1f)) { T("FREE CASH", Hx.dim, 10.sp); T(usd(acc.balance), Hx.text, 14.sp, bold = true) }
                Column(horizontalAlignment = Alignment.End) { T("OPEN P/L", Hx.dim, 10.sp); T(signed(un), if (un >= 0) Hx.neon else Hx.red, 14.sp, bold = true) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("TRADE", tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
            Chip("POSITIONS (${acc.positions.size})", tab == 1, Hx.cyan, Modifier.weight(1f)) { tab = 1 }
            Chip("HISTORY", tab == 2, Hx.amber, Modifier.weight(1f)) { tab = 2 }
        }
        Spacer(Modifier.height(8.dp))
        vm.paperMessage?.let { T("> $it", Hx.amber, 12.sp, bold = true, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp).clickable { vm.clearPaperMessage() }) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            when (tab) {
                0 -> TradeTab(vm) { tab = 1 }
                1 -> PositionsTab(vm)
                else -> HistoryTab(vm)
            }
            Spacer(Modifier.height(16.dp))
            T("Practice results are not real results. Real markets have slippage, delays and different fees, and most Futures traders lose money, especially with high leverage.", Hx.dim, 10.sp)
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun TradeTab(vm: MainVM, onOpened: () -> Unit) {
    var market by remember { mutableStateOf(Market.FUTURES) }
    var dir by remember { mutableStateOf(Dir.LONG) }
    var lev by remember { mutableStateOf(5) }
    var amount by remember { mutableStateOf("") }
    var tp by remember { mutableStateOf("") }
    var sl by remember { mutableStateOf("") }
    val pre = vm.paperPrefill
    LaunchedEffect(pre) {
        if (pre != null) { dir = pre.first; tp = raw(pre.second); sl = raw(pre.third); if (pre.first == Dir.SHORT) market = Market.FUTURES }
    }
    val price = vm.paperPrices[vm.paperSymbol]
    val symbols = if (vm.coins.isEmpty()) listOf("BTCUSDT", "ETHUSDT", "BNBUSDT", "SOLUSDT", "XRPUSDT", "DOGEUSDT") else vm.coins.take(20).map { it.symbol }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val all = if (vm.paperSymbol in symbols) symbols else listOf(vm.paperSymbol) + symbols
        for (s in all) Chip(s.removeSuffix("USDT"), s == vm.paperSymbol, Hx.cyan) { vm.paperSymbol = s }
    }
    Spacer(Modifier.height(8.dp))
    Panel(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("${vm.paperSymbol.removeSuffix("USDT")} / USDT", Hx.text, 15.sp, bold = true, modifier = Modifier.weight(1f))
                T(if (price == null) "loading price..." else fmtPrice(price), Hx.neon, 18.sp, bold = true)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("SPOT", market == Market.SPOT, modifier = Modifier.weight(1f)) { market = Market.SPOT; dir = Dir.LONG }
                Chip("FUTURES", market == Market.FUTURES, Hx.cyan, Modifier.weight(1f)) { market = Market.FUTURES }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(if (market == Market.SPOT) "BUY" else "LONG", dir == Dir.LONG, Hx.neon, Modifier.weight(1f)) { dir = Dir.LONG }
                if (market == Market.FUTURES) Chip("SHORT", dir == Dir.SHORT, Hx.red, Modifier.weight(1f)) { dir = Dir.SHORT }
            }
            if (market == Market.FUTURES) {
                Spacer(Modifier.height(8.dp))
                T("LEVERAGE ${lev}x", Hx.dim, 11.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (l in LEVS) Chip("${l}x", l == lev, if (l >= 20) Hx.red else Hx.cyan) { lev = l }
                }
                if (lev >= 20) T("High leverage: a small move against you wipes out the whole amount.", Hx.red, 10.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, singleLine = true,
                textStyle = TextStyle(fontFamily = Mono, fontSize = 15.sp), label = { T("amount you put in (USDT)", Hx.dim, 12.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (f in listOf(10, 25, 50, 100)) Chip("$f%", false) {
                    val max = vm.paper.balance / (1 + (if (market == Market.SPOT) Paper.FEE_SPOT else Paper.FEE_FUT * lev))
                    amount = String.format(Locale.US, "%.2f", max * f / 100.0 - 0.005).trimEnd('0').trimEnd('.')
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = tp, onValueChange = { tp = it.filter { c -> c.isDigit() || c == '.' }.take(14) }, singleLine = true,
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("take profit (optional)", Hx.dim, 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = fieldColors(), modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = sl, onValueChange = { sl = it.filter { c -> c.isDigit() || c == '.' }.take(14) }, singleLine = true,
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp), label = { T("stop loss (optional)", Hx.dim, 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = fieldColors(), modifier = Modifier.weight(1f),
                )
            }
            // preview
            val m = amount.toDoubleOrNull()
            if (m != null && price != null) {
                val l = if (market == Market.SPOT) 1 else lev
                val notional = m * l
                val fee = notional * (if (market == Market.SPOT) Paper.FEE_SPOT else Paper.FEE_FUT)
                val liq = Paper.liquidation(market, dir, l, price)
                Spacer(Modifier.height(8.dp))
                T("Position size ${usd(notional)}   Fee ${usd(fee)}", Hx.dim, 11.sp)
                T(if (liq != null) "Liquidation price ~${fmtPrice(liq)}" else "No liquidation (no leverage)", if (liq != null) Hx.amber else Hx.dim, 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            val buyLabel = if (market == Market.SPOT) "BUY" else if (dir == Dir.LONG) "OPEN LONG" else "OPEN SHORT"
            HxButton(buyLabel, if (dir == Dir.LONG) Hx.neon else Hx.red, enabled = price != null) {
                val before = vm.paper.positions.size
                vm.paperOpen(market, dir, lev, amount.toDoubleOrNull() ?: Double.NaN, tp.toDoubleOrNull(), sl.toDoubleOrNull())
                if (vm.paper.positions.size > before) onOpened()
            }
        }
    }
}

@Composable
private fun PositionsTab(vm: MainVM) {
    val acc = vm.paper
    if (acc.positions.isEmpty()) T("No open positions. Open one in the TRADE tab.", Hx.dim, 12.sp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (p in acc.positions) PositionCard(p, vm.paperPrices[p.symbol]) { vm.paperClose(p.id) }
    }
}

@Composable
private fun PositionCard(p: PaperPosition, price: Double?, onClose: () -> Unit) {
    val pnl = if (price == null) 0.0 else Paper.pnl(p, price)
    val c = if (p.dir == Dir.LONG) Hx.neon else Hx.red
    Panel(Modifier.fillMaxWidth(), border = c.copy(alpha = 0.7f)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("${p.symbol.removeSuffix("USDT")}  ${if (p.dir == Dir.LONG) "LONG" else "SHORT"}  ${p.leverage}x  ${if (p.market == Market.SPOT) "SPOT" else "FUTURES"}", c, 13.sp, bold = true, modifier = Modifier.weight(1f))
                T(signed(pnl), if (pnl >= 0) Hx.neon else Hx.red, 15.sp, bold = true)
            }
            T("Entry ${fmtPrice(p.entry)}   Now ${price?.let { fmtPrice(it) } ?: "-"}", Hx.text, 11.sp)
            T("Put in ${usd(p.margin)}   Return ${String.format(Locale.US, "%+.2f%%", pnl / p.margin * 100)}", Hx.dim, 11.sp)
            T("TP ${p.tp?.let { fmtPrice(it) } ?: "none"}   SL ${p.sl?.let { fmtPrice(it) } ?: "none"}   Liq ${p.liq?.let { fmtPrice(it) } ?: "none"}", Hx.dim, 11.sp)
            Spacer(Modifier.height(8.dp))
            HxButton("CLOSE NOW", Hx.amber, enabled = price != null, onClick = onClose)
        }
    }
}

@Composable
private fun HistoryTab(vm: MainVM) {
    val h = vm.paper.history
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    val wins = h.count { it.pnl > 0 }
    val net = h.sumOf { it.pnl }
    Panel(Modifier.fillMaxWidth()) {
        Column {
            T("YOUR PRACTICE RESULTS", Hx.cyan, 12.sp, bold = true)
            if (h.isEmpty()) T("No closed trades yet.", Hx.dim, 12.sp) else {
                T("${h.size} trades   ${wins} won   ${h.size - wins} lost   win rate ${String.format(Locale.US, "%.0f", wins * 100.0 / h.size)}%", Hx.text, 12.sp)
                T("Net result ${signed(net)} (after fees)", if (net >= 0) Hx.neon else Hx.red, 13.sp, bold = true)
                if (h.size < 30) T("Fewer than 30 trades is too few to say anything about skill.", Hx.dim, 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            T("RESET ACCOUNT TO $10,000", Hx.red, 11.sp, bold = true, modifier = Modifier.clickable { vm.paperReset() }.padding(vertical = 6.dp))
        }
    }
    Spacer(Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in h.take(60)) TradeRow(t, fmt)
    }
}

@Composable
private fun TradeRow(t: PaperTrade, fmt: SimpleDateFormat) {
    Panel(Modifier.fillMaxWidth()) {
        Column {
            Row {
                T("${t.symbol.removeSuffix("USDT")} ${if (t.dir == Dir.LONG) "LONG" else "SHORT"} ${t.leverage}x", Hx.text, 12.sp, bold = true, modifier = Modifier.weight(1f))
                T(signed(t.pnl), if (t.pnl >= 0) Hx.neon else Hx.red, 13.sp, bold = true)
            }
            T("${fmtPrice(t.entry)} > ${fmtPrice(t.exit)}   ${t.reason}   ${fmt.format(Date(t.closeTime))}", Hx.dim, 10.sp)
        }
    }
}
