package com.wifiknowledge.services.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wifiknowledge.services.HeartbeatService
import com.wifiknowledge.services.ServicesApp
import com.wifiknowledge.services.data.PairingQr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface Step { data object Scan : Step; data class Confirm(val qr: PairingQr) : Step; data class Waiting(val qr: PairingQr, val pollToken: String) : Step; data class Failed(val msg: String) : Step }

@Composable
fun PairingScreen(app: ServicesApp, hasCamera: Boolean, requestCamera: () -> Unit, onPaired: () -> Unit) {
  var step by remember { mutableStateOf<Step>(Step.Scan) }
  val scope = rememberCoroutineScope()

  Frame("Pair with parent") {
    when (val s = step) {
      is Step.Scan -> {
        Card(accent = Amber) {
          Head("Before you scan", Amber)
          Txt("A parent will ask you to scan a QR code shown on their Wifi Knowledge app. This links this device for protection: they will be able to see this device's online status, battery and (in later updates) its location. You can unpair at any time from this app.")
        }
        if (!hasCamera) {
          Card { Txt("Camera permission is needed to scan the code."); Btn("ALLOW CAMERA", requestCamera) }
        } else {
          Card { QrScanner(Modifier.fillMaxWidth().height(320.dp)) { raw ->
            com.wifiknowledge.services.data.PairingQrCodec.parse(raw)?.let { step = Step.Confirm(it) } ?: run { step = Step.Failed("This QR code is not a Wifi Knowledge pairing code.") }
          } }
          Txt("Point the camera at the QR code on the parent's phone.", size = 12)
        }
      }
      is Step.Confirm -> {
        var ok by remember { mutableStateOf(false) }
        Card(accent = Green) {
          Head("Confirm pairing")
          Txt("Parent: ${s.qr.parentNickname}", TextColor)
          Txt("Confirmation code: ${s.qr.code}", TextColor)
          Txt("Make sure this code matches what the parent sees on their screen before continuing.", size = 12)
        }
        Card {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(ok, { ok = it })
            Txt("I agree to share this device's online status and battery with this parent.", TextColor)
          }
          Btn("CONFIRM PAIRING", {
            scope.launch {
              val r = app.client.pairRequest(s.qr.ip, s.qr.port, s.qr.pairingId, s.qr.token, android.os.Build.MODEL, android.os.Build.VERSION.RELEASE ?: "?", app.store.nickname)
              r.fold({ step = Step.Waiting(s.qr, it) }, { step = Step.Failed(it.message ?: "Could not reach the parent phone.") })
            }
          }, Modifier.fillMaxWidth(), enabled = ok)
          Btn("CANCEL", { step = Step.Scan }, accent = Red)
        }
      }
      is Step.Waiting -> {
        Card(accent = Amber) {
          Head("Waiting for approval", Amber)
          Txt("Ask the parent to approve this device in Mobile Protection on their phone.")
        }
        LaunchedEffect(s) {
          repeat(60) {
            delay(2000)
            val r = app.client.pairStatus(s.qr.ip, s.qr.port, s.qr.pairingId, s.pollToken)
            val o = r.getOrNull() ?: return@repeat
            when (o.optString("state")) {
              "APPROVED" -> {
                app.store.parentIp = s.qr.ip; app.store.parentPort = s.qr.port
                app.store.deviceId = o.getString("deviceId"); app.store.secret = o.getString("secret")
                app.store.parentNickname = s.qr.parentNickname
                HeartbeatService.start(app)
                onPaired()
                return@LaunchedEffect
              }
              "REJECTED" -> { step = Step.Failed("The parent rejected this device."); return@LaunchedEffect }
              "EXPIRED" -> { step = Step.Failed("The request timed out."); return@LaunchedEffect }
            }
          }
        }
        Btn("CANCEL", { step = Step.Scan }, accent = Red)
      }
      is Step.Failed -> {
        Card(accent = Red) { Head("Could not pair", Red); Txt(s.msg, TextColor) }
        Btn("TRY AGAIN", { step = Step.Scan })
      }
    }
  }
}
