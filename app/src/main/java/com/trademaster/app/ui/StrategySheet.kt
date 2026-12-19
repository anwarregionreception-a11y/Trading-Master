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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.trademaster.app.engine.Strategies
import com.trademaster.app.engine.Strategy

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line,
    focusedTextColor = Hx.text, unfocusedTextColor = Hx.text,
    focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim, cursorColor = Hx.neon,
)

/** Full screen picker: ranking for this chart, all 70 strategies, and your own mixes. */
@Composable
fun StrategySheet(vm: MainVM, onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var building by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadRanking() }

    fun pick(id: Int) { vm.selectStrategy(id); onClose() }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Hx.bg).padding(top = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("> STRATEGIES", Hx.neon, 18.sp, bold = true)
                    T("${vm.chart.symbol.removeSuffix("USDT")} · ${vm.chart.interval} chart", Hx.dim, 11.sp)
                }
                T("CLOSE", Hx.red, 13.sp, bold = true, modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
            }
            if (!building) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("RANKING", "ALL 70", "MY MIXES").forEachIndexed { i, label ->
                        val on = tab == i
                        Box(
                            Modifier.weight(1f).border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(6.dp))
                                .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable { tab = i }.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) { T(label, if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            when {
                building -> MixBuilder(vm, onCancel = { building = false }, onDone = { id -> pick(id) })
                tab == 0 -> RankingTab(vm, ::pick)
                tab == 1 -> {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it.take(24) }, singleLine = true,
                        textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp),
                        label = { T("search strategy", Hx.dim, 12.sp) }, colors = fieldColors(),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                    val q = query.trim().lowercase()
                    val shown = Strategies.all.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.id.toString() == q }
                    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(shown, key = { it.id }) { s -> PickRow(s, vm.chartStrategyId == s.id, null) { pick(s.id) } }
                    }
                }
                else -> MixesTab(vm, ::pick, onNew = { building = true })
            }
        }
    }
}

@Composable
private fun PickRow(s: Strategy, selected: Boolean, rightText: String?, rank: Int? = null, onClick: () -> Unit) {
    Panel(Modifier.fillMaxWidth().clickable(onClick = onClick), border = if (selected) Hx.neon else Hx.line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (rank != null) "#$rank" else String.format("%02d", s.id % 1000), Hx.cyan, 16.sp, bold = true, modifier = Modifier.width(44.dp))
            Column(Modifier.weight(1f)) {
                T(s.name, Hx.text, 14.sp, bold = true)
                T(s.about, Hx.dim, 11.sp)
            }
            if (rightText != null) T(rightText, Hx.neon, 12.sp, bold = true, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun RankingTab(vm: MainVM, pick: (Int) -> Unit) {
    val r = vm.ranking
    if (r == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { T("testing all strategies on this chart...", Hx.neon, 13.sp) }
        return
    }
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            T(
                "Ranked by take-profit hits on the last ${vm.chart.candles.size} candles of this coin and timeframe. " +
                    "Past results do not promise future results.",
                Hx.dim, 11.sp, modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (r.isEmpty()) item { T("No strategy has finished trades on this chart yet.", Hx.amber, 13.sp) }
        items(r.size) { i ->
            val x = r[i]
            PickRow(x.strategy, vm.chartStrategyId == x.strategy.id, "TP ${x.summary.tp} · SL ${x.summary.sl} · ${String.format("%.0f", x.summary.winRate)}%", rank = i + 1) { pick(x.strategy.id) }
        }
    }
}

@Composable
private fun MixesTab(vm: MainVM, pick: (Int) -> Unit, onNew: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HxButton("+ CREATE A MIX (2 to 5 strategies)", onClick = onNew)
        T("A mix gives a signal only when the chosen strategies agree. More agreement means fewer but stronger signals.", Hx.dim, 11.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (vm.combos.isEmpty()) item { T("No mixes yet.", Hx.dim, 13.sp) }
            items(vm.combos, key = { it.id }) { c ->
                Panel(Modifier.fillMaxWidth(), border = if (vm.chartStrategyId == c.id) Hx.neon else Hx.line) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { pick(c.id) }) {
                            T(c.name, Hx.text, 14.sp, bold = true)
                            T(c.about, Hx.dim, 11.sp)
                        }
                        T("DELETE", Hx.red, 11.sp, bold = true, modifier = Modifier.clickable { vm.deleteCombo(c.id) }.padding(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MixBuilder(vm: MainVM, onCancel: () -> Unit, onDone: (Int) -> Unit) {
    val picked = remember { mutableStateListOf<Int>() }
    var need by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val effectiveNeed = if (need in 1..picked.size) need else picked.size
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        T("> NEW MIX", Hx.neon, 16.sp, bold = true)
        T("Pick 2 to 5 strategies. Selected: ${picked.size}/5", Hx.dim, 12.sp)
        Spacer(Modifier.height(6.dp))
        if (picked.size >= 2) {
            T("How many must agree?", Hx.text, 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                for (k in 1..picked.size) {
                    val on = effectiveNeed == k
                    Box(
                        Modifier.border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(6.dp))
                            .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(6.dp))
                            .clickable { need = k }.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) { T(if (k == picked.size) "ALL $k" else "$k", if (on) Hx.neon else Hx.dim, 12.sp, bold = on) }
                }
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it.take(24) }, singleLine = true,
            textStyle = TextStyle(fontFamily = Mono, fontSize = 14.sp),
            label = { T("search strategy", Hx.dim, 12.sp) }, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
        )
        val q = query.trim().lowercase()
        val shown = Strategies.all.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.id.toString() == q }
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { s ->
                val on = s.id in picked
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (on) picked.remove(s.id) else if (picked.size < 5) picked.add(s.id)
                    }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = on, onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = Hx.neon, uncheckedColor = Hx.dim, checkmarkColor = Color.Black),
                    )
                    Spacer(Modifier.width(6.dp))
                    T(String.format("%02d  %s", s.id, s.name), if (on) Hx.neon else Hx.text, 13.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { HxButton("CANCEL", Hx.dim, onClick = onCancel) }
            Box(Modifier.weight(1f)) {
                HxButton("TEST MIX", enabled = picked.size in 2..5) { onDone(vm.saveCombo(picked.toList(), effectiveNeed)) }
            }
        }
    }
}
