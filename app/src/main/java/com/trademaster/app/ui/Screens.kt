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
    Box(Modifier.fillMaxSize()) {
        MatrixRain(strength = 0.25f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("> SELECT MARKET", Hx.neon, 22.sp, bold = true)
                    T("user: ${vm.user?.username ?: "?"}${if (vm.user?.owner == true) "  [OWNER]" else ""}", Hx.dim, 12.sp)
                }
                T("LOGOUT", Hx.red, 12.sp, bold = true, modifier = Modifier.clickable { vm.logout() }.padding(8.dp))
            }
            Spacer(Modifier.height(24.dp))
            MarketCard("CRYPTO", "Spot coins from Binance. Live charts and signals.", Hx.neon) {
                voice.speak("Welcome to Master Trading App. We will help you with trading signals according to our technical analysis.")
                vm.open(Screen.Hub)
            }
            Spacer(Modifier.height(14.dp))
            MarketCard("DAY TRADER", "Forex signals on 30M, 1H and 4H. MT5 demo workflow + paper-only practice.", Hx.cyan) {
                vm.open(Screen.DayTrader)
            }
            Spacer(Modifier.height(14.dp))
            MarketCard("QUOTEX SIGNALS", "Pick a pair and expiry. Get UP / DOWN / WAIT from the chart. Signal only.", Hx.amber) {
                vm.open(Screen.Quotex)
            }
            Spacer(Modifier.height(14.dp))
            MarketCard("PRACTICE TERMINAL", "IQ Option style screen: live chart, BUY / SELL, expiry, countdown. Fake money.", Hx.neon) {
                vm.open(Screen.Terminal)
            }
            vm.message?.let {
                Spacer(Modifier.height(14.dp))
                T("! $it", Hx.amber, 13.sp, modifier = Modifier.clickable { vm.clearMessage() })
            }
        }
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
        TopBar("> STRATEGIES", "Pick manually or let AI choose for each coin.", onBack = { vm.back() })
        Box(Modifier.padding(horizontal = 12.dp)) {
            HxButton("AI AUTOPILOT  ·  CHOOSE COIN FIRST", Hx.cyan) { vm.open(Screen.CoinList(0)) }
        }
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
    val strat = if (strategyId == 0) null else Strategies.byId(strategyId)
    val shown = remember(vm.coins, query) {
        val q = query.trim().uppercase()
        if (q.isEmpty()) vm.coins else vm.coins.filter { it.base.contains(q) }
    }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> SELECT COIN", strat?.name ?: "AI Autopilot will select the best-fit strategy", onBack = { vm.back() })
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
