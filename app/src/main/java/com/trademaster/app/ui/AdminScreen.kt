package com.trademaster.app.ui

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trademaster.app.data.Admin
import com.trademaster.app.data.ManagedUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun colors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Hx.neon, unfocusedBorderColor = Hx.line,
    focusedTextColor = Hx.text, unfocusedTextColor = Hx.text,
    focusedLabelColor = Hx.neon, unfocusedLabelColor = Hx.dim, cursorColor = Hx.neon,
)

private val DURATIONS = listOf("7 days" to 7, "30 days" to 30, "90 days" to 90, "1 year" to 365, "No limit" to 0)

private fun randomPassword(): String {
    val chars = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    val rnd = java.security.SecureRandom()
    return String(CharArray(10) { chars[rnd.nextInt(chars.length)] })
}

@Composable
fun AdminScreen(vm: MainVM) {
    val context = LocalContext.current
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(30) }
    val fmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    val created = vm.created

    Column(Modifier.fillMaxSize().background(Hx.bg)) {
        TopBar("> ADMIN PANEL", "Only you can make IDs. Nobody can sign up.", onBack = { vm.back() })
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Panel(Modifier.fillMaxWidth(), border = Hx.neon) {
                    Column {
                        T("NEW ID", Hx.neon, 14.sp, bold = true)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = username, onValueChange = { username = it.filter { c -> !c.isWhitespace() }.take(24) },
                            singleLine = true, textStyle = TextStyle(fontFamily = Mono, fontSize = 15.sp),
                            label = { T("ID (3-24: letters, digits . _ -)", Hx.dim, 12.sp) }, colors = colors(), modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = password, onValueChange = { password = it.filter { c -> !c.isWhitespace() }.take(40) },
                            singleLine = true, textStyle = TextStyle(fontFamily = Mono, fontSize = 15.sp),
                            label = { T("password (min 6)", Hx.dim, 12.sp) }, colors = colors(), modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                            trailingIcon = { T("GENERATE", Hx.cyan, 11.sp, bold = true, modifier = Modifier.clickable { password = randomPassword() }.padding(10.dp)) },
                        )
                        Spacer(Modifier.height(10.dp))
                        T("How long can this ID be used?", Hx.text, 12.sp)
                        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((label, d) in DURATIONS) {
                                val on = days == d
                                Box(
                                    Modifier.border(1.dp, if (on) Hx.neon else Hx.line, RoundedCornerShape(6.dp))
                                        .background(if (on) Hx.neon.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(6.dp))
                                        .clickable { days = d }.padding(horizontal = 8.dp, vertical = 7.dp),
                                ) { T(label, if (on) Hx.neon else Hx.dim, 11.sp, bold = on) }
                            }
                        }
                        vm.adminMessage?.let { T("! $it", Hx.red, 12.sp, modifier = Modifier.padding(vertical = 4.dp)) }
                        Spacer(Modifier.height(6.dp))
                        HxButton(if (vm.adminBusy) "WORKING..." else "CREATE ID", enabled = !vm.adminBusy && username.length >= 3 && password.length >= 6) {
                            vm.adminCreate(username, password, if (days == 0) null else days)
                        }
                    }
                }
            }
            if (created != null) item {
                Panel(Modifier.fillMaxWidth(), border = Hx.amber) {
                    Column {
                        T("ID CREATED. Share it now:", Hx.amber, 13.sp, bold = true)
                        Spacer(Modifier.height(6.dp))
                        T("ID:        ${created.first}", Hx.text, 15.sp, bold = true)
                        T("Password:  ${created.second}", Hx.text, 15.sp, bold = true)
                        Spacer(Modifier.height(6.dp))
                        T("The password is not shown again after you close this. The app cannot show it later.", Hx.dim, 11.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) {
                                HxButton("COPY", Hx.cyan) {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("login", "Trading Master\nID: ${created.first}\nPassword: ${created.second}"))
                                }
                            }
                            Box(Modifier.weight(1f)) { HxButton("DONE", Hx.dim) { vm.dismissCreated(); username = ""; password = "" } }
                        }
                    }
                }
            }
            item { T("IDs (${vm.adminUsers.size})", Hx.cyan, 13.sp, bold = true) }
            if (vm.adminUsers.isEmpty()) item { T(if (vm.adminBusy) "loading..." else "No IDs yet.", Hx.dim, 13.sp) }
            items(vm.adminUsers, key = { it.uid }) { u -> UserRow(vm, u, fmt) }
            item {
                T(
                    "To change someone's password, make a new ID for them and switch the old one off. " +
                        "Time limits are checked when the app opens and every 10 minutes while it runs.",
                    Hx.dim, 11.sp, modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun UserRow(vm: MainVM, u: ManagedUser, fmt: SimpleDateFormat) {
    val status = when {
        u.owner -> "OWNER" to Hx.cyan
        u.disabled -> "OFF" to Hx.red
        u.expired() -> "EXPIRED" to Hx.amber
        else -> "ACTIVE" to Hx.neon
    }
    Panel(Modifier.fillMaxWidth(), border = status.second.copy(alpha = 0.6f)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(u.username, Hx.text, 15.sp, bold = true, modifier = Modifier.weight(1f))
                T(status.first, status.second, 12.sp, bold = true)
            }
            T(if (u.expiresAt == null) "no time limit" else "until ${fmt.format(Date(u.expiresAt))}", Hx.dim, 11.sp)
            if (!u.owner) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Small("+7 DAYS", Hx.neon) { vm.adminAction { Admin.extend(u, 7) } }
                    Small("+30 DAYS", Hx.neon) { vm.adminAction { Admin.extend(u, 30) } }
                    if (u.expiresAt != null) Small("NO LIMIT", Hx.cyan) { vm.adminAction { Admin.removeLimit(u.uid) } }
                    Small(if (u.disabled) "SWITCH ON" else "SWITCH OFF", if (u.disabled) Hx.neon else Hx.red) { vm.adminAction { Admin.setDisabled(u.uid, !u.disabled) } }
                }
            }
        }
    }
}

@Composable
private fun Small(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.border(1.dp, color, RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    ) { T(label, color, 10.sp, bold = true) }
}
