package com.wifiknowledge.app.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.core.Perms
import com.wifiknowledge.app.ui.*

@Composable
fun SettingsScreen(c: AppContainer, back: () -> Unit, requestPerm: (String) -> Unit, missing: List<String>) {
  val vm = viewModel<SettingsVM>()
  val ctx = LocalContext.current
  val p = pal
  var interval by remember { mutableIntStateOf(c.settings.scanIntervalMin) }
  var theme by remember { mutableStateOf(c.settings.theme) }
  var retention by remember { mutableIntStateOf(c.settings.retentionDays) }
  var confirmDelete by remember { mutableStateOf(false) }
  var confirmConsent by remember { mutableStateOf(false) }

  ScreenFrame("SETTINGS", back) {
    GlassCard {
      H("Automatic scan")
      ChipRow { for ((m, l) in listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 180 to "3 hours")) Chip(l, interval == m) { interval = m; c.settings.scanIntervalMin = m; c.applyScanSchedule() } }
      Body("Runs in the background only on unmetered Wi-Fi with the battery not low. Android's minimum is 15 minutes and it may delay runs to save power.", size = 12)
      Body("Battery guidance: if scans never run, Android's battery optimisation may be stopping them. Set Wifi Knowledge to \"Unrestricted\" only if you need exact timing; otherwise leave the default.", size = 12)
      NeonButton("BATTERY SETTINGS", { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, accent = p.cyan)
    }
    GlassCard {
      H("Permissions")
      val all = Perms.required(Build.VERSION.SDK_INT)
      all.forEach { perm ->
        val ok = perm !in missing
        KV(Perms.title(perm), if (ok) "granted" else "not granted")
        if (!ok) { Body(Perms.explanation(perm), size = 12); NeonButton("ALLOW", { requestPerm(perm) }, accent = p.amber) }
      }
      NeonButton("APP SYSTEM SETTINGS", { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, accent = p.cyan)
    }
    GlassCard {
      H("Theme")
      ChipRow { for ((k, l) in listOf("dark" to "Dark", "midnight" to "Midnight (black)", "light" to "Light")) Chip(l, theme == k) { theme = k; c.settings.theme = k; c.theme.value = k } }
    }
    GlassCard {
      H("Privacy & data retention")
      Body("Stored only on this phone: discovered devices, alerts, signal history, diagnostics, router settings (password encrypted with the Android Keystore). Nothing is uploaded; there is no tracking.")
      Body("Keep history for:", size = 12)
      ChipRow { for (d in listOf(7, 30, 90)) Chip("$d days", retention == d) { retention = d; c.settings.retentionDays = d; c.prune() } }
      NeonButton("REVOKE SCAN CONSENT", { confirmConsent = true }, accent = p.amber)
      NeonButton("DELETE ALL LOCAL DATA", { confirmDelete = true }, accent = p.red)
      Body("To export your data use Reports (PDF / CSV).", size = 12)
    }
    GlassCard {
      H("Account / cloud sync")
      Body("Not included in this build. Optional Firebase sign-in and cloud sync need your own Firebase project (google-services.json). Until then nothing leaves the phone. See docs/FIREBASE.md.")
    }
    GlassCard(accent = p.amber) {
      H("Router integration", p.amber)
      Body("Needed only for Device Access Control. Only official, documented router APIs are supported. Credentials are encrypted with a key held in the Android Keystore.")
      ChipRow {
        Chip("None", vm.routerType == "none") { vm.routerType = "none" }
        Chip("MikroTik RouterOS v7", vm.routerType == "mikrotik") { vm.routerType = "mikrotik" }
        Chip("Demo (simulated)", vm.routerType == "demo") { vm.routerType = "demo" }
      }
      if (vm.routerType == "demo") Pill("SIMULATED · NOTHING IS BLOCKED", p.amber)
      if (vm.routerType == "mikrotik") {
        Body("Enable the REST API (www-ssl service) on the router. Use a separate router user with the least rights needed (firewall write).", size = 12)
        WkField(vm.host, { vm.host = it }, "Router address (e.g. 192.168.88.1)")
        WkField(vm.user, { vm.user = it }, "Router username")
        WkField(vm.pass, { vm.pass = it }, "Password (leave empty to keep the saved one)", password = true)
        KV("Trusted certificate", vm.pin.ifEmpty { null }?.let { it.take(23) + "…" } ?: "not set")
        NeonButton("FETCH CERTIFICATE FINGERPRINT", { vm.fetchPin() }, enabled = vm.host.isNotBlank(), accent = p.cyan)
        vm.fetched?.let { f ->
          Body("Router certificate SHA-256:\n$f", p.text, 12)
          Body("Check that this matches the fingerprint shown by your router before trusting it.", size = 12)
          NeonButton("TRUST THIS FINGERPRINT", { vm.trustFetched() })
        }
        NeonButton("SAVE & TEST CONNECTION", { vm.test() }, enabled = vm.host.isNotBlank() && vm.pin.isNotEmpty())
        Body("Implemented from MikroTik's documentation; not yet verified on real hardware.", p.amber, 12)
      }
      NeonButton("SAVE", { vm.saveRouter() }, accent = p.cyan)
      vm.routerMsg?.let { Body(it, p.text) }
    }
    GlassCard {
      H("About")
      Body("Wifi Knowledge · version ${com.wifiknowledge.app.BuildConfig.VERSION_NAME}. Estimates and hints are labelled as such. Features that Android or your router cannot support are shown as unavailable.")
    }

    if (confirmConsent) Confirm("Revoke consent?", "Scanning stops until you accept the consent screen again. Stored data is kept.", "Revoke", {
      c.settings.consent = false; c.applyScanSchedule(); confirmConsent = false; android.os.Process.killProcess(android.os.Process.myPid())
    }, { confirmConsent = false })
    if (confirmDelete) Confirm("Delete all data?", "Devices, alerts, history, router credentials and settings will be erased. Any active access pause is NOT removed from the router; resume it first.", "Delete everything", {
      c.deleteAllData(); confirmDelete = false; android.os.Process.killProcess(android.os.Process.myPid())
    }, { confirmDelete = false })
  }
}
