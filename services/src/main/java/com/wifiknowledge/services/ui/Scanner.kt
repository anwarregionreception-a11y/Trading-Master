package com.wifiknowledge.services.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

fun hasCameraPermission(ctx: android.content.Context) =
  ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
fun QrScanner(modifier: Modifier = Modifier, onFound: (String) -> Unit) {
  val ctx = LocalContext.current
  val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  val executor = remember { Executors.newSingleThreadExecutor() }
  val scanner = remember { BarcodeScanning.getClient() }
  AndroidView(factory = { c ->
    val previewView = PreviewView(c)
    val providerFuture = ProcessCameraProvider.getInstance(c)
    providerFuture.addListener({
      val provider = providerFuture.get()
      val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
      val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
      var handled = false
      analysis.setAnalyzer(executor) { proxy ->
        val mediaImage = proxy.image
        if (mediaImage != null && !handled) {
          val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
          scanner.process(image).addOnSuccessListener { codes ->
            codes.firstOrNull { it.valueType == Barcode.TYPE_TEXT || it.rawValue != null }?.rawValue?.let {
              if (!handled) { handled = true; onFound(it) }
            }
          }.addOnCompleteListener { proxy.close() }
        } else proxy.close()
      }
      try {
        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
      } catch (_: Exception) {}
    }, ContextCompat.getMainExecutor(c))
    previewView
  }, modifier = modifier)
  DisposableEffect(Unit) { onDispose { executor.shutdown() } }
}
