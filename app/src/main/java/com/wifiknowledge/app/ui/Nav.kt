package com.wifiknowledge.app.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel

sealed interface Route {
  data object Dashboard : Route
  data object Devices : Route
  data class DeviceDetail(val key: String) : Route
  data class Access(val deviceKey: String? = null) : Route
  data object Traffic : Route
  data object Signal : Route
  data object Security : Route
  data object Diagnostics : Route
  data object Alerts : Route
  data object Inventory : Route
  data object Reports : Route
  data object Settings : Route
  data object MobileProtection : Route
  data object AddChildDevice : Route
  data class ChildDeviceDetail(val deviceId: String) : Route
}

class NavVM : ViewModel() {
  val stack = mutableStateListOf<Route>(Route.Dashboard)
  val current: Route get() = stack.last()
  fun go(r: Route) { stack.add(r) }
  fun back(): Boolean { if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }; return false }
}
