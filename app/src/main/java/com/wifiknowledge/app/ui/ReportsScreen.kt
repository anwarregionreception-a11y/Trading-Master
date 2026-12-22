package com.wifiknowledge.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.reports.ReportBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun shareFile(ctx: Context, f: File, mime: String) {
  val uri = FileProvider.getUriForFile(ctx, "com.wifiknowledge.app.files", f)
  val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  ctx.startActivity(Intent.createChooser(i, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ReportsScreen(c: AppContainer, back: () -> Unit) {
  val ctx = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var msg by remember { mutableStateOf<String?>(null) }
  fun export(pdf: Boolean) {
    busy = true; msg = null
    scope.launch {
      try {
        val f = withContext(Dispatchers.IO) { val d = c.reportData(); if (pdf) ReportBuilder.writePdf(ctx, d) else ReportBuilder.writeCsv(ctx, d) }
        shareFile(ctx, f, if (pdf) "application/pdf" else "text/csv")
      } catch (e: Exception) { msg = "Export failed: ${e.message}" }
      busy = false
    }
  }
  ScreenFrame("REPORTS", back) {
    GlassCard {
      H("Network report")
      Body("Contains: network configuration, discovered devices with first/last-seen times, signal history, diagnostic results and security findings. It is built from what is stored on this phone right now.")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton("EXPORT PDF", { export(true) }, Modifier.weight(1f), enabled = !busy)
        NeonButton("EXPORT CSV", { export(false) }, Modifier.weight(1f), enabled = !busy, accent = pal.cyan)
      }
      msg?.let { Body(it, pal.red) }
      Body("The report contains your network details (names, IP and MAC addresses). Share it only with people you trust.", pal.amber, 12)
    }
  }
}
