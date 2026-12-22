package com.wifiknowledge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiknowledge.app.AppContainer
import com.wifiknowledge.app.domain.Severity

@Composable
fun SecurityScreen(c: AppContainer, back: () -> Unit) {
  val r by c.securityReport.collectAsStateWithLifecycle()
  val p = pal
  ScreenFrame("NETWORK SECURITY", back) {
    val rep = r
    if (rep == null) { Body("Calculating…"); return@ScreenFrame }
    val col = if (rep.score >= 75) p.green else if (rep.score >= 50) p.amber else p.red
    GlassCard(accent = col) {
      Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Gauge(rep.score, "${rep.score}", "grade ${rep.grade}", col)
        Body(rep.explanation)
      }
    }
    H("Findings")
    rep.findings.forEach { f ->
      val fc = when (f.severity) { Severity.HIGH -> p.red; Severity.MEDIUM -> p.amber; Severity.LOW -> p.cyan; Severity.INFO -> p.dim }
      GlassCard(accent = fc) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(f.severity.label.uppercase(), fc); if (f.deduction > 0) Pill("-${f.deduction}", fc) }
        androidx.compose.material3.Text(f.title, color = p.text, fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp))
        Body(f.detail); Body("Recommendation: ${f.recommendation}", p.text, 12)
      }
    }
    Body("Unknown devices are listed for review only; the app never labels a device malicious without evidence. Service checks are plain TCP connects to a few common ports on your own network.", size = 12)
  }
}
