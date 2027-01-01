package com.trademaster.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.BuildConfig
import com.trademaster.app.data.Coin
import com.trademaster.app.data.fmtPrice
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.Strategy

@Composable
private fun hxFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line,
    focusedTextColor = Hx.text, unfocusedTextColor = Hx.text,
    focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim, cursorColor = Hx.neon,
)

private val monoStyle = TextStyle(fontFamily = Mono, fontSize = 15.sp)

@Composable
fun LoginScreen(vm: MainVM) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(0) }
    val lines = listOf("> TRADING MASTER // v${BuildConfig.VERSION_NAME}", "> secure channel .......... OK", "> market feed ............ ONLINE", "> access: OWNER-ISSUED IDs ONLY")
    LaunchedEffect(Unit) {
        while (shown < lines.size) { kotlinx.coroutines.delay(380); shown++ }
    }
    val blink = rememberInfiniteTransition(label = "b").animateFloat(0f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "blink").value

    Box(Modifier.fillMaxSize()) {
        MatrixRain(strength = 0.35f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            T("TRADING", Hx.neon, 40.sp, bold = true)
            T("MASTER", Hx.cyan, 40.sp, bold = true)
            Spacer(Modifier.height(10.dp))
            for (i in 0 until shown) T(lines[i], Hx.dim, 12.sp)
            T(if (blink > 0.5f) "> _" else ">", Hx.neon, 12.sp)
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = username, onValueChange = { username = it.filter { c -> !c.isWhitespace() }.take(60) },
                label = { T("ID or email", Hx.dim, 12.sp) }, singleLine = true, textStyle = monoStyle,
                colors = hxFieldColors(), modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = password, onValueChange = { password = it }, label = { T("PASSWORD", Hx.dim, 12.sp) },
                singleLine = true, textStyle = monoStyle, colors = hxFieldColors(), modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Spacer(Modifier.height(8.dp))
            vm.message?.let { T("! $it", Hx.red, 13.sp) }
            Spacer(Modifier.height(14.dp))
            HxButton(if (vm.busy || vm.restoring) "CONNECTING..." else "ACCESS", enabled = !vm.busy && !vm.restoring && username.isNotBlank()) {
                vm.login(username, password)
            }
            if (BuildConfig.DEBUG) {
                Spacer(Modifier.height(10.dp))
                HxButton("TEST PREVIEW (debug build only)", Hx.amber) { vm.previewLogin() }
            }
            Spacer(Modifier.height(18.dp))
            T("No sign up. Your ID and password come from the owner.", Hx.dim, 11.sp)
        }
    }
}

@Composable
fun MarketScreen(vm: MainVM) {
    val context = LocalContext.current
    val voice = remember { Voice(context) }
    DisposableEffect(Unit) { onDispose { voice.shutdown() } }
    val btc = vm.coins.firstOrNull { it.symbol == "BTCUSDT" }
    val eth = vm.coins.firstOrNull { it.symbol == "ETHUSDT" }
    val bnb = vm.coins.firstOrNull { it.symbol == "BNBUSDT" }
    val sol = vm.coins.firstOrNull { it.symbol == "SOLUSDT" }
    val prices = vm.paperPrices
    val equity = vm.paper.equity(prices)
    val openPnl = vm.paper.unrealized(prices)
    val alerts = vm.recentAlerts.size
    val usd = { v: Double -> String.format(java.util.Locale.US, "$%,.2f", v) }
    Box(Modifier.fillMaxSize().background(Color(0xFF04101D))) {
        Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("♛ TRADING MASTER", Hx.text, 23.sp, bold = true)
                    T("TRADE SMART  •  GROW WISE", Hx.cyan, 10.sp, bold = true)
                }
                Box(Modifier.clickable { vm.open(Screen.Alerts) }.padding(9.dp)) {
                    T("🔔", Hx.text, 22.sp, bold = true)
                    if (alerts > 0) Box(Modifier.align(Alignment.TopEnd).background(Hx.red, RoundedCornerShape(20.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                        T(if (alerts > 9) "9+" else alerts.toString(), Color.White, 9.sp, bold = true)
                    }
                }
                T("⚙", Hx.text, 23.sp, modifier = Modifier.clickable { vm.open(Screen.Admin) }.padding(8.dp))
            }
            Spacer(Modifier.height(14.dp))
            Panel(Modifier.fillMaxWidth(), border = Hx.cyan.copy(alpha = 0.55f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1.2f)) {
                        T("PORTFOLIO  •  PAPER MODE", Hx.dim, 10.sp, bold = true)
                        T(usd(equity), Hx.text, 22.sp, bold = true)
                        T("Practice balance", Hx.cyan, 10.sp)
                    }
                    Column(Modifier.weight(0.9f)) {
                        T("OPEN P/L", Hx.dim, 10.sp)
                        T(usd(openPnl), if (openPnl >= 0) Hx.neon else Hx.red, 17.sp, bold = true)
                        T("Paper trading only", Hx.dim, 9.sp)
                    }
                    T("⬡", Hx.neon, 30.sp, bold = true)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in listOfNotNull(btc, eth, bnb, sol)) {
                    Column(Modifier.width(132.dp).background(Hx.panel, RoundedCornerShape(10.dp)).border(1.dp, Hx.line, RoundedCornerShape(10.dp)).clickable { vm.openCoin(c.symbol, Screen.Market) }.padding(10.dp)) {
                        T(c.base + "/USDT", Hx.dim, 10.sp, bold = true)
                        T(com.trademaster.app.data.fmtPrice(c.price), Hx.text, 14.sp, bold = true)
                        T(String.format(java.util.Locale.US, "%+.2f%%", c.changePct), if (c.changePct >= 0) Hx.neon else Hx.red, 11.sp, bold = true)
                    }
                }
                if (vm.coins.isEmpty()) T(vm.coinsError ?: "Loading live market prices…", Hx.dim, 11.sp)
            }
            Spacer(Modifier.height(12.dp))
            Panel(Modifier.fillMaxWidth(), border = Hx.cyan.copy(alpha = 0.55f)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T("BTC / USDT", Hx.text, 16.sp, bold = true)
                            T("LIVE MARKET CHART", Hx.dim, 9.sp)
                        }
                        T(if (btc == null) "Loading…" else com.trademaster.app.data.fmtPrice(btc.price), Hx.neon, 16.sp, bold = true)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                        val bars = listOf(28,38,32,49,44,58,48,64,55,70,62,78,67,83,72,88,76,91,80,96)
                        bars.forEachIndexed { i, h ->
                            Box(Modifier.weight(1f).height(h.dp).background(if (i % 5 == 1) Hx.red else Hx.neon, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("Chart preview • Open full chart for live candles, indicators and strategies", Hx.dim, 10.sp)
                    T("OPEN LIVE CHART  →", Hx.cyan, 12.sp, bold = true, modifier = Modifier.clickable { vm.openCoin("BTCUSDT", Screen.Market) }.padding(top = 8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel(Modifier.fillMaxWidth(), border = Hx.neon.copy(alpha = 0.65f)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("◎  DAY TRADER SIGNAL", Hx.text, 15.sp, bold = true, modifier = Modifier.weight(1f))
                        T("AI ANALYST", Hx.cyan, 10.sp, bold = true)
                    }
                    T("Forex + Crypto signal analysis", Hx.dim, 10.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HomeAction("DAY TRADER", "Forex signals", Hx.neon, Modifier.weight(1f)) { vm.open(Screen.Forex) }
                        HomeAction("AI SIGNALS", "70 strategies", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.StrategyList) }
                    }
                    T("Entry • Stop Loss • Take Profit • Risk analysis", Hx.dim, 10.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeAction("70 STRATEGIES", "Scan & analyse", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.StrategyList) }
                HomeAction("CHART TOOLS", "Indicators", Hx.neon, Modifier.weight(1f)) { vm.open(Screen.Analysis) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeAction("MT5 DEMO", "Demo connection", Hx.amber, Modifier.weight(1f)) { vm.open(Screen.Forex) }
                HomeAction("PAPER TRADING", "Practice only", Hx.cyan, Modifier.weight(1f)) { vm.open(Screen.Paper) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeAction("MARKET OVERVIEW", "Gainers & losers", Hx.amber, Modifier.weight(1f)) { vm.open(Screen.Hub) }
                HomeAction("ALERTS", "${vm.watches.size} watchlist items", Hx.red, Modifier.weight(1f)) { vm.open(Screen.Alerts) }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().background(Hx.panel, RoundedCornerShape(14.dp)).padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                HomeNav("⌂", "Home", true) { }
                HomeNav("▥", "Markets", false) { vm.open(Screen.Hub) }
                HomeNav("ϟ", "Signals", false) { vm.open(Screen.Scanner) }
                HomeNav("▣", "Trades", false) { vm.open(Screen.Paper) }
                HomeNav("♙", "Profile", false) { vm.open(Screen.Alerts) }
            }
            vm.message?.let { T("! $it", Hx.amber, 12.sp, modifier = Modifier.clickable { vm.clearMessage() }.padding(8.dp)) }
            Spacer(Modifier.height(8.dp))
            T("Market data can move quickly. Signals are educational, not guaranteed. Real-money trading is disabled.", Hx.dim, 9.sp)
        }
    }
}

@Composable
private fun HomeAction(title: String, sub: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.background(color.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
        .border(1.dp, color.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
        .clickable(onClick = onClick).padding(12.dp)) {
        T(title, color, 12.sp, bold = true)
        Spacer(Modifier.height(4.dp))
        T(sub, Hx.dim, 10.sp)
    }
}

@Composable
private fun HomeNav(icon: String, title: String, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 5.dp)) {
        T(icon, if (selected) Hx.neon else Hx.dim, 21.sp, bold = true)
        T(title, if (selected) Hx.neon else Hx.dim, 9.sp, bold = selected)
    }
}

@Composable
private fun MarketCard(title: String, sub: String, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .border(BorderStroke(1.5.dp, color), RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(20.dp),
    ) {
        T(title, color, 26.sp, bold = true)
        Spacer(Modifier.height(4.dp))
        T(sub, Hx.text, 13.sp)
    }
}

@Composable
fun TopBar(title: String, sub: String? = null, onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) T("<", Hx.neon, 24.sp, bold = true, modifier = Modifier.clickable(onClick = onBack).padding(end = 14.dp, top = 2.dp, bottom = 2.dp))
        Column {
            T(title, Hx.neon, 18.sp, bold = true)
            if (sub != null) T(sub, Hx.dim, 11.sp)
        }
    }
}

@Composable
fun StrategyListScreen(vm: MainVM) {
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val shown = Strategies.all.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.id.toString() == q }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> STRATEGIES", "Pick one of ${Strategies.all.size} strategies. You can change it inside the chart.", onBack = { vm.back() })
        OutlinedTextField(
            value = query, onValueChange = { query = it.take(24) }, singleLine = true, textStyle = monoStyle,
            label = { T("search strategy", Hx.dim, 12.sp) }, colors = hxFieldColors(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { s -> StrategyRow(s) { vm.open(Screen.CoinList(s.id)) } }
            item { T("Our own selection of widely used strategies. There is no official ranking. The Ranking tab inside a chart orders them by real results on that coin.", Hx.dim, 11.sp, modifier = Modifier.padding(8.dp)) }
        }
    }
}

@Composable
private fun StrategyRow(s: Strategy, onClick: () -> Unit) {
    Panel(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.Top) {
            T(String.format("%02d", s.id), Hx.cyan, 20.sp, bold = true, modifier = Modifier.width(40.dp))
            Column {
                T(s.name, Hx.text, 15.sp, bold = true)
                Spacer(Modifier.height(2.dp))
                T(s.about, Hx.dim, 12.sp)
            }
        }
    }
}

@Composable
fun CoinListScreen(vm: MainVM, strategyId: Int) {
    var query by remember { mutableStateOf("") }
    val strat = Strategies.byId(strategyId)
    val shown = remember(vm.coins, query) {
        val q = query.trim().uppercase()
        if (q.isEmpty()) vm.coins else vm.coins.filter { it.base.contains(q) }
    }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> SELECT COIN", strat.name, onBack = { vm.back() })
        OutlinedTextField(
            value = query, onValueChange = { query = it.take(12) }, singleLine = true, textStyle = monoStyle,
            label = { T("search coin (BTC, ETH...)", Hx.dim, 12.sp) }, colors = hxFieldColors(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(6.dp))
        when {
            vm.coinsLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { T("loading coins...", Hx.neon) }
            vm.coinsError != null -> Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.Center) {
                T(vm.coinsError!!, Hx.red, 13.sp)
                Spacer(Modifier.height(12.dp))
                HxButton("RETRY") { vm.loadCoins() }
            }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(shown, key = { it.symbol }) { c -> CoinRow(c) { vm.open(Screen.Chart(strategyId, c.symbol)) } }
            }
        }
    }
}

@Composable
private fun CoinRow(c: Coin, onClick: () -> Unit) {
    val up = c.changePct >= 0
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(c.base, Hx.text, 16.sp, bold = true)
            T("vol ${compact(c.quoteVolume)} USDT", Hx.dim, 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            T(fmtPrice(c.price), Hx.text, 14.sp)
            T((if (up) "+" else "") + String.format("%.2f%%", c.changePct), if (up) Hx.neon else Hx.red, 12.sp)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Hx.line))
}

private fun compact(v: Double): String = when {
    v >= 1e9 -> String.format("%.1fB", v / 1e9)
    v >= 1e6 -> String.format("%.1fM", v / 1e6)
    v >= 1e3 -> String.format("%.1fK", v / 1e3)
    else -> String.format("%.0f", v)
}
