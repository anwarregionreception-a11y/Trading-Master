package com.trademaster.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.SniperSettings
import com.trademaster.app.data.SniperSettingsStore
import kotlinx.coroutines.launch

@Composable
fun SniperSettingsScreen(vm: MainVM) {
    val uid = vm.user?.uid
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(SniperSettings()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uid) {
        if (uid == null || uid == "preview") {
            loading = false
        } else {
            try {
                settings = SniperSettingsStore.load(uid)
            } catch (e: Exception) {
                message = "Settings could not load. Check Firestore rules and connection."
            }
            loading = false
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line,
        focusedTextColor = Hx.text, unfocusedTextColor = Hx.text,
        focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim, cursorColor = Hx.neon,
    )

    Column(Modifier.fillMaxSize().background(Hx.bg).padding(14.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            T("<", Hx.neon, 22.sp, bold = true, modifier = Modifier.clickable { vm.back() }.padding(end = 12.dp))
            Column {
                T("> SNIPER TRADING", Hx.neon, 19.sp, bold = true)
                T("PHASE 1 • PRIVATE SETTINGS", Hx.dim, 10.sp)
            }
        }
        Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Panel(Modifier.fillMaxWidth(), border = Hx.amber) {
                Column {
                    T("DEMO MODE", Hx.amber, 13.sp, bold = true)
                    T(if (settings.apiKey.isBlank()) "Market-data key not configured. Existing Yahoo Finance source remains selected; background worker is not active yet." else "A key is saved. Backend activation and validation are still pending.", Hx.dim, 10.sp)
                }
            }
            if (loading) {
                T("Loading your private settings…", Hx.dim, 12.sp)
            } else {
                T("MARKET DATA API KEY", Hx.cyan, 11.sp, bold = true)
                OutlinedTextField(
                    value = settings.apiKey, onValueChange = { settings = settings.copy(apiKey = it) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { T("Optional API key (not active yet)", Hx.dim, 11.sp) },
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp),
                    visualTransformation = PasswordVisualTransformation(), colors = fieldColors,
                )
                T("TELEGRAM NOTIFICATIONS", Hx.cyan, 11.sp, bold = true)
                OutlinedTextField(
                    value = settings.telegramToken, onValueChange = { settings = settings.copy(telegramToken = it) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { T("Telegram Bot Token", Hx.dim, 11.sp) },
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp),
                    visualTransformation = PasswordVisualTransformation(), colors = fieldColors,
                )
                OutlinedTextField(
                    value = settings.telegramChatId, onValueChange = { settings = settings.copy(telegramChatId = it) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { T("Telegram Chat ID", Hx.dim, 11.sp) },
                    textStyle = TextStyle(fontFamily = Mono, fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors,
                )
                T("SCAN DEFAULTS", Hx.cyan, 11.sp, bold = true)
                SettingToggle("XAU/USD GOLD", settings.goldEnabled) { settings = settings.copy(goldEnabled = it) }
                SettingToggle("ASIAN SESSION FILTER", settings.asianSessionEnabled) { settings = settings.copy(asianSessionEnabled = it) }
                T("Maximum signals per day: ${settings.maxSignalsPerDay}", Hx.text, 12.sp, bold = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10).forEach { n ->
                        Box(
                            Modifier.weight(1f).background(if (settings.maxSignalsPerDay == n) Hx.neon.copy(alpha = .15f) else Color.Transparent, RoundedCornerShape(7.dp))
                                .clickable { settings = settings.copy(maxSignalsPerDay = n) }.padding(10.dp),
                        ) { T("$n / DAY", if (settings.maxSignalsPerDay == n) Hx.neon else Hx.dim, 11.sp, bold = true) }
                    }
                }
                T("Timezone: Asia/Karachi • Scan days: Monday–Friday • News filter: manual", Hx.dim, 10.sp)
            }
            message?.let { T(it, Hx.amber, 11.sp) }
            Spacer(Modifier.height(2.dp))
            HxButton(if (saving) "SAVING…" else "SAVE SETTINGS", enabled = !loading && !saving && uid != null && uid != "preview") {
                saving = true
                message = null
                scope.launch {
                    try {
                        SniperSettingsStore.save(uid!!, settings)
                        message = "Settings saved to your private Firestore document."
                    } catch (e: Exception) {
                        message = "Save failed. Firestore rules may need the Sniper settings permission."
                    } finally { saving = false }
                }
            }
            if (uid == "preview") T("Preview login cannot save settings. Sign in with your Firebase account.", Hx.amber, 10.sp)
        }
    }
}

@Composable
private fun SettingToggle(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!enabled) }.padding(vertical = 7.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        T(label, Hx.text, 11.sp, bold = true, modifier = Modifier.weight(1f))
        T(if (enabled) "ON" else "OFF", if (enabled) Hx.neon else Hx.dim, 12.sp, bold = true)
    }
}
