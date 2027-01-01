package com.trademaster.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.SniperSignalRecord
import com.trademaster.app.data.SniperSignalStore
import com.trademaster.app.data.SniperSettingsStore
import com.trademaster.app.data.fmtPrice
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SniperSignalsScreen(vm: MainVM) {
    val uid = vm.user?.uid
    val scope = rememberCoroutineScope()
    var signals by remember { mutableStateOf<List<SniperSignalRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        if (uid == null || uid == "preview") {
            loading = false
            error = "Sign in with your Firebase account to load private Sniper signals."
            return
        }
        loading = true
        error = null
        scope.launch {
            try {
                SniperSettingsStore.load(uid)
                signals = SniperSignalStore.load(uid)
            } catch (e: Exception) {
                error = "Signals could not load. Check Firestore rules and internet."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(uid) { refresh() }

    Column(Modifier.fillMaxSize().background(Hx.bg).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("<", Hx.neon, 22.sp, bold = true, modifier = Modifier.clickable { vm.back() }.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                T("> SNIPER TRADING", Hx.neon, 19.sp, bold = true)
                T("STRICT 5/5 • PAPER MODE ONLY", Hx.dim, 10.sp)
            }
            T("REFRESH", Hx.cyan, 11.sp, bold = true, modifier = Modifier.clickable { refresh() }.padding(8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Panel(Modifier.weight(1f), border = Hx.amber) {
                Column { T("SIGNALS", Hx.dim, 9.sp); T("${signals.size}", Hx.text, 19.sp, bold = true) }
            }
            Panel(Modifier.weight(1f), border = Hx.cyan) {
                Column { T("BUY", Hx.dim, 9.sp); T("${signals.count { it.direction == "BUY" }}", Hx.neon, 19.sp, bold = true) }
            }
            Panel(Modifier.weight(1f), border = Hx.red) {
                Column { T("SELL", Hx.dim, 9.sp); T("${signals.count { it.direction == "SELL" }}", Hx.red, 19.sp, bold = true) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HxButton("SETTINGS", enabled = true) { vm.open(Screen.SniperSettings) }
            HxButton("PAPER ONLY", enabled = false) {}
        }
        when {
            loading -> T("Loading private Sniper signals…", Hx.dim, 12.sp)
            error != null -> T(error!!, Hx.amber, 11.sp)
            signals.isEmpty() -> Panel(Modifier.fillMaxWidth(), border = Hx.line) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("NO 5/5 SIGNALS YET", Hx.text, 14.sp, bold = true)
                    T("Only complete, fresh market data with all five checks aligned can create a signal. A 4/5 Near Miss is always NO TRADE.", Hx.dim, 11.sp)
                    T("No fake or delayed-price signals are displayed.", Hx.amber, 10.sp)
                }
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(signals, key = { it.id }) { signal ->
                    Panel(Modifier.fillMaxWidth(), border = if (signal.direction == "BUY") Hx.neon else Hx.red) {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    T(signal.pair, Hx.text, 15.sp, bold = true)
                                    T("${signal.timeframe} • 5/5 CONFIRMED", Hx.dim, 10.sp)
                                }
                                T(signal.direction, if (signal.direction == "BUY") Hx.neon else Hx.red, 14.sp, bold = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                PriceCell("ENTRY", signal.entry, Modifier.weight(1f))
                                PriceCell("STOP LOSS", signal.stopLoss, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                PriceCell("TP1", signal.tp1, Modifier.weight(1f))
                                PriceCell("TP2", signal.tp2, Modifier.weight(1f))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                T(signal.status, Hx.amber, 10.sp, bold = true, modifier = Modifier.weight(1f))
                                T(if (signal.createdAtMillis > 0) SimpleDateFormat("dd MMM HH:mm", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("Asia/Karachi") }.format(Date(signal.createdAtMillis)) + " PKT" else "Time unavailable", Hx.dim, 9.sp)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        T("Educational paper-trading candidates only. No broker orders are placed and outcomes are not guaranteed.", Hx.dim, 9.sp)
    }
}

@Composable
private fun PriceCell(label: String, value: Double, modifier: Modifier) {
    Column(modifier.border(1.dp, Hx.line, RoundedCornerShape(7.dp)).background(Color.Transparent, RoundedCornerShape(7.dp)).padding(8.dp)) {
        T(label, Hx.dim, 9.sp)
        T(fmtPrice(value), Hx.text, 12.sp, bold = true)
    }
}
