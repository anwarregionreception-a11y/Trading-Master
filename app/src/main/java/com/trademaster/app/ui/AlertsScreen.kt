package com.trademaster.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.alerts.AlertEvent
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun alertColor(e: AlertEvent): Color = when (e.side) {
    "BUY" -> Hx.neon
    "SELL" -> Hx.red
    else -> Hx.cyan
}

/** The popup that slides in on top of any screen. Tap it to open that coin's live chart. */
@Composable
fun AlertPopup(vm: MainVM) {
    val e = vm.popup ?: return
    LaunchedEffect(e) {
        delay(15_000)
        if (vm.popup == e) vm.dismissPopup()
    }
    val c = alertColor(e)
    Column(
        Modifier.fillMaxWidth().padding(10.dp)
            .background(Color(0xF2050C09), RoundedCornerShape(12.dp))
            .border(2.dp, c, RoundedCornerShape(12.dp))
            .clickable { vm.openCoin(e.symbol) }.padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(e.title, c, 16.sp, bold = true, modifier = Modifier.weight(1f))
            T("X", Hx.dim, 16.sp, bold = true, modifier = Modifier.clickable { vm.dismissPopup() }.padding(start = 12.dp, bottom = 6.dp))
        }
        Spacer(Modifier.height(4.dp))
        T(e.text, Hx.text, 12.sp)
        Spacer(Modifier.height(6.dp))
        T("TAP TO OPEN LIVE CHART >", c, 12.sp, bold = true)
    }
}

@Composable
fun AlertsScreen(vm: MainVM) {
    val fmt = androidx.compose.runtime.remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> ALERTS", "Unusual volume and your coin alerts", onBack = { vm.back() })
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel(Modifier.fillMaxWidth(), border = if (vm.unusualOn) Hx.neon else Hx.line) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T("UNUSUAL BUYING / SELLING", Hx.neon, 14.sp, bold = true)
                            T(
                                "Tells you when a coin's volume jumps to 5x normal and the price moves 1% or more in about 5 minutes. " +
                                    "Needs a few minutes after start to learn normal volume.",
                                Hx.dim, 11.sp,
                            )
                        }
                        Box(
                            Modifier.padding(start = 10.dp)
                                .border(1.dp, if (vm.unusualOn) Hx.neon else Hx.dim, RoundedCornerShape(6.dp))
                                .clickable { vm.setUnusual(!vm.unusualOn) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) { T(if (vm.unusualOn) "ON" else "OFF", if (vm.unusualOn) Hx.neon else Hx.dim, 13.sp, bold = true) }
                    }
                }
            }
            item { T("MY COIN ALERTS (${vm.watches.size})", Hx.cyan, 13.sp, bold = true) }
            if (vm.watches.isEmpty()) item {
                T("None yet. Open any chart and tap the ALERT button to be told when a strategy or MIX gives a BUY or SELL on that coin.", Hx.dim, 12.sp)
            }
            items(vm.watches, key = { it.key }) { w ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { vm.openCoin(w.symbol) }) {
                            T(w.symbol.removeSuffix("USDT") + " / USDT  " + w.interval, Hx.text, 14.sp, bold = true)
                            T(vm.resolve(w.strategyId).name, Hx.dim, 11.sp)
                        }
                        T("REMOVE", Hx.red, 11.sp, bold = true, modifier = Modifier.clickable { vm.removeWatch(w) }.padding(8.dp))
                    }
                }
            }
            item { T("RECENT ALERTS", Hx.cyan, 13.sp, bold = true) }
            if (vm.recentAlerts.isEmpty()) item { T("Nothing yet since the app started.", Hx.dim, 12.sp) }
            items(vm.recentAlerts) { e ->
                Panel(Modifier.fillMaxWidth().clickable { vm.openCoin(e.symbol) }, border = alertColor(e).copy(alpha = 0.6f)) {
                    Column {
                        Row {
                            T(e.title, alertColor(e), 13.sp, bold = true, modifier = Modifier.weight(1f))
                            T(fmt.format(Date(e.time)), Hx.dim, 10.sp)
                        }
                        T(e.text, Hx.text, 11.sp)
                    }
                }
            }
            item {
                T(
                    "Alerts while the app is closed: a small ongoing notification keeps Trading Master watching. " +
                        "If your phone stops it to save battery, allow Trading Master to run in the background in phone settings. " +
                        "Alerts are not advice and can be wrong.",
                    Hx.dim, 11.sp, modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}
