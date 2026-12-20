package com.trademaster.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Coin chooser with search over every Binance USDT market the app loaded (not only the top few).
 * Typing filters by name; with an empty search box the most traded coins are shown.
 */
@Composable
fun CoinPicker(vm: MainVM, selected: String, accent: Color = Hx.cyan, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (vm.coins.isEmpty() && !vm.coinsLoading) vm.loadCoins() }
    Column {
        OutlinedTextField(
            value = query, onValueChange = { query = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) }, singleLine = true,
            textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp),
            label = { T("search any coin (${vm.coins.size} coins), e.g. PEPE", Hx.dim, 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = Hx.line, focusedTextColor = Hx.text, unfocusedTextColor = Hx.text, cursorColor = accent, focusedLabelColor = accent, unfocusedLabelColor = Hx.dim),
            modifier = Modifier.fillMaxWidth(),
        )
        val pool = when {
            query.isNotEmpty() -> vm.coins.filter { it.base.startsWith(query) }.ifEmpty { vm.coins.filter { it.base.contains(query) } }.take(30).map { it.symbol }
            vm.coins.isEmpty() -> listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT")
            else -> vm.coins.take(24).map { it.symbol }
        }
        val shown = if (query.isEmpty() && selected !in pool) listOf(selected) + pool else pool
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shown.isEmpty()) T("No coin starts with \"$query\".", Hx.dim, 11.sp)
            for (s in shown) {
                val on = s == selected
                Box(
                    Modifier.border(1.dp, if (on) accent else Hx.line, RoundedCornerShape(8.dp))
                        .background(if (on) accent.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(8.dp))
                        .clickable { onPick(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
                ) { T(s.removeSuffix("USDT"), if (on) accent else Hx.dim, 12.sp, bold = on) }
            }
        }
    }
}
