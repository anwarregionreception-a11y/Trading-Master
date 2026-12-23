package com.wifiknowledge.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.mobile_protection.PairingSession
import com.wifiknowledge.app.mobile_protection.ProtectionService
import com.wifiknowledge.app.mobile_protection.QrCode
import kotlinx.coroutines.delay

@Composable
fun AddChildDeviceScreen(c: AppContainer, back: () -> Unit) {
  val ctx = androidx.compose.ui.platform.LocalContext.current
  val devices by c.mobileProtection.repo.devices.collectAsStateWithLifecycle()
  val pending by c.mobileProtection.repo.pendingFlow.collectAsStateWithLifecycle()
  var session by remember { mutableStateOf<PairingSession?>(null) }
  var qr by remember { mutableStateOf<Bitmap?>(null) }
  var secondsLeft by remember { mutableIntStateOf(0) }
  val snap by c.snapshots.collectAsStateWithLifecycle()
  val countBefore = remember { devices.size }

  LaunchedEffect(Unit) { ProtectionService.start(ctx) } // ensure the local server is running before we generate a session
  LaunchedEffect(Unit) {
    delay(400) // give the service a moment to bind its port
    val s = c.mobileProtection.repo.startSession(android.os.Build.MODEL)
    session = s
    val port = c.mobileProtection.server.boundPort.takeIf { it > 0 } ?: com.wifiknowledge.app.mobile_protection.PortRange.DEFAULT
    val ip = snap.localIp
    if (ip != null) qr = QrCode.bitmap(QrCode.payload(s, ip, port))
  }
  LaunchedEffect(session) {
    while (true) {
      val s = session ?: break
      secondsLeft = ((s.expiresAt - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0)
      if (secondsLeft <= 0) break
      delay(1000)
    }
  }
  val approvedNow = devices.size > countBefore
  LaunchedEffect(approvedNow) { if (approvedNow) back() }

  ScreenFrame("ADD CHILD DEVICE", back) {
    GlassCard {
      H("1 · Install the Services app")
      Body("On the child's phone, install the \"Services\" app (Wifi Knowledge Child Protection) and open it.")
    }
    GlassCard(accent = pal.green) {
      H("2 · Scan this QR on the child's phone")
      if (snap.localIp == null) {
        Body("This phone is not connected to Wi-Fi. Connect to the same Wi-Fi network the child device will use.", pal.amber)
      } else if (qr == null) {
        Body("Preparing…")
      } else {
        Image(qr!!.asImageBitmap(), "Pairing QR code", Modifier.size(220.dp))
        val s = session
        if (s != null) {
          Body("Confirmation code: ${s.code}", pal.text)
          Body("The child's phone will show the same code after scanning. Make sure it matches before you approve.", size = 12)
          Body(if (secondsLeft > 0) "Expires in ${secondsLeft}s" else "Expired — go back and try again", if (secondsLeft > 0) pal.dim else pal.red)
        }
      }
    }
    if (pending.isNotEmpty()) GlassCard(accent = pal.amber) {
      H("Waiting for your approval", pal.amber)
      pending.forEach { r -> Body("${r.deviceModel} scanned the code. Approve it from Mobile Protection once you go back.", pal.text) }
    }
    GlassCard(accent = pal.amber) {
      H("Requirements", pal.amber)
      Body("• Both phones on the SAME Wi-Fi network.\n• This screen (or Mobile Protection) stays open on this phone until pairing finishes.\n• Not encrypted: do not use on a public Wi-Fi.", size = 12)
    }
  }
}
