package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
fun ConsentScreen(onAccept: () -> Unit) {
  var ok by remember { mutableStateOf(false) }
  ScreenFrame("WIFI KNOWLEDGE", null) {
    Radar(6, true)
    GlassCard {
      H("Before you start")
      Body("Wifi Knowledge looks at the Wi-Fi network you are connected to: signal, router details, and the devices that answer on your local network. It does this with ordinary connection checks (ping, TCP connect to a few common ports, mDNS).")
      Body("It does NOT read other people's traffic, break encryption, jam Wi-Fi or disconnect anyone by force. Everything it stores stays on this phone.")
    }
    GlassCard(accent = pal.amber) {
      H("Consent required", pal.amber)
      Body("Only scan networks you own or have the owner's permission to test. Scanning someone else's network may be illegal.")
      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(ok, { ok = it })
        Text("I own this network or have permission to scan it.", color = pal.text, modifier = Modifier.weight(1f))
      }
    }
    NeonButton("CONTINUE", onAccept, Modifier.fillMaxWidth(), enabled = ok)
  }
}
