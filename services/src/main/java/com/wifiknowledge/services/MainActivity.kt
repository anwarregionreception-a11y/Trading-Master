package com.wifiknowledge.services

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import com.wifiknowledge.services.ui.ServicesRoot

class MainActivity : ComponentActivity() {
  private val tick = mutableIntStateOf(0)
  private val cameraLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick.intValue++ }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val app = application as ServicesApp
    setContent { ServicesRoot(app, tick.intValue) { cameraLauncher.launch(Manifest.permission.CAMERA) } }
  }
}
