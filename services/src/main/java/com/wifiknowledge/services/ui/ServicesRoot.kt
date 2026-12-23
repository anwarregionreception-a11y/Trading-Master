package com.wifiknowledge.services.ui

import androidx.compose.runtime.*
import com.wifiknowledge.services.ServicesApp

@Composable
fun ServicesRoot(app: ServicesApp, permTick: Int, requestCamera: () -> Unit) {
  ServicesTheme {
    var paired by remember { mutableStateOf(app.store.isPaired) }
    val hasCamera = remember(permTick) { hasCameraPermission(app) }
    if (paired) StatusScreen(app, hasCamera) { paired = false }
    else PairingScreen(app, hasCamera, requestCamera) { paired = true }
  }
}
