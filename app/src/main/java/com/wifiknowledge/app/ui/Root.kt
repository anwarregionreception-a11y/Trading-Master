package com.wifiknowledge.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.settings.SettingsScreen

@Composable
fun WkRoot(c: AppContainer, permTick: Int, missingPerms: List<String>, requestPerm: (String) -> Unit) {
  val theme by c.theme.collectAsStateWithLifecycle()
  WkTheme(theme) {
    var consent by remember { mutableStateOf(c.settings.consent) }
    if (!consent) {
      ConsentScreen { c.settings.consent = true; consent = true; c.applyScanSchedule() }
      return@WkTheme
    }
    val nav: NavVM = viewModel()
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }
    val back = { nav.back(); Unit }
    when (val r = nav.current) {
      Route.Dashboard -> DashboardScreen(c, missingPerms, requestPerm) { nav.go(it) }
      Route.Devices -> DevicesScreen(c, back) { nav.go(it) }
      is Route.DeviceDetail -> DeviceDetailScreen(c, r.key, back) { nav.go(it) }
      is Route.Access -> AccessScreen(c, r.deviceKey, back) { nav.go(it) }
      Route.Traffic -> TrafficScreen(back)
      Route.Signal -> SignalScreen(c, back)
      Route.Security -> SecurityScreen(c, back)
      Route.Diagnostics -> DiagnosticsScreen(c, back)
      Route.Alerts -> AlertsScreen(c, back)
      Route.Inventory -> InventoryScreen(c, back)
      Route.Reports -> ReportsScreen(c, back)
      Route.Settings -> SettingsScreen(c, back, requestPerm, missingPerms)
      Route.MobileProtection -> MobileProtectionScreen(c, back) { nav.go(it) }
      Route.AddChildDevice -> AddChildDeviceScreen(c, back)
      is Route.ChildDeviceDetail -> ChildDeviceDetailScreen(c, r.deviceId, back)
    }
  }
}
