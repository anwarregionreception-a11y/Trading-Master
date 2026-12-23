package com.wifiknowledge.services.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.wifiknowledge.services.HeartbeatService
import com.wifiknowledge.services.ServicesApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StatusScreen(app: ServicesApp, hasCamera: Boolean, onUnpaired: () -> Unit) {
  var confirmUnpair by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  var lastResult by remember { mutableStateOf<String?>(null) }
  var tick by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) { while (true) { delay(5000); tick++ } }

  Frame("Protection status") {
    key(tick) {
      Card(accent = Green) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Dot(true); Text("CONNECTED", color = Green, fontSize = 15.sp) }
        KV("Parent", app.store.parentNickname)
        KV("This device", app.store.nickname)
        KV("Camera permission", if (hasCamera) "granted" else "not granted")
        KV("Microphone permission", "not requested (not used yet)")
        KV("Location permission", "not requested (not used yet)")
      }
    }
    Card(accent = Amber) {
      Head("What is shared right now", Amber)
      Txt("Only this device's online status and battery percentage, sent about every 30 seconds while this app's protection service is running. Nothing else is read or sent yet (no location, camera, microphone or screen in this version).")
    }
    Card {
      Head("Privacy")
      Txt("You can see everything that is shared on this screen. There is no hidden or background monitoring beyond what is listed above, and you can unpair at any time below.")
    }
    Btn("SEND TEST UPDATE NOW", { scope.launch { lastResult = app.client.heartbeat(app.store, null).fold({ "Sent." }, { "Failed: ${it.message}" }) } })
    lastResult?.let { Txt(it) }
    Btn("UNPAIR THIS DEVICE", { confirmUnpair = true }, accent = Red)
    if (confirmUnpair) {
      Card(accent = Red) {
        Txt("Stop sharing status with ${app.store.parentNickname ?: "the parent"} and remove this device from Mobile Protection?", TextColor)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Btn("YES, UNPAIR", {
            scope.launch { app.client.unpair(app.store) }
            HeartbeatService.stop(app); app.store.clear(); onUnpaired()
          }, accent = Red)
          Btn("CANCEL", { confirmUnpair = false })
        }
      }
    }
  }
}
