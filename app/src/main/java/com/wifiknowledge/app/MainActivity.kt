package com.wifiknowledge.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.wifiknowledge.app.core.Perms
import com.wifiknowledge.app.ui.WkRoot

class MainActivity : ComponentActivity() {
  private val permTick = mutableIntStateOf(0)
  private val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permTick.intValue++ }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val c = (application as WkApp).container
    setContent {
      val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
      DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) permTick.intValue++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
      }
      WkRoot(c, permTick.intValue, Perms.missing(this, Build.VERSION.SDK_INT)) { launcher.launch(arrayOf(it)) }
    }
  }
}
