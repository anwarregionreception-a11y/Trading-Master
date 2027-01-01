package com.trademaster.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.trademaster.app.alerts.AlertBus
import com.trademaster.app.alerts.Notifier
import com.trademaster.app.ui.AlertPopup
import com.trademaster.app.ui.AlertsScreen
import com.trademaster.app.ui.AnalysisScreen
import com.trademaster.app.ui.HubScreen
import com.trademaster.app.ui.OverviewScreen
import com.trademaster.app.ui.PaperScreen
import com.trademaster.app.ui.BotScreen
import com.trademaster.app.ui.BacktestScreen
import com.trademaster.app.ui.PatternsScreen
import com.trademaster.app.ui.RecordsScreen
import com.trademaster.app.ui.ForexScreen
import com.trademaster.app.ui.QuotexScreen
import com.trademaster.app.ui.TerminalScreen
import com.trademaster.app.ui.ScanPopup
import com.trademaster.app.ui.ScannerScreen
import com.trademaster.app.ui.SniperSettingsScreen
import com.trademaster.app.ui.SniperSignalsScreen
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.trademaster.app.ui.AdminScreen
import com.trademaster.app.ui.ChartScreen
import com.trademaster.app.ui.CoinListScreen
import com.trademaster.app.ui.HxTheme
import com.trademaster.app.ui.Hx
import com.trademaster.app.ui.LoginScreen
import com.trademaster.app.ui.MainVM
import com.trademaster.app.ui.MarketScreen
import com.trademaster.app.ui.Screen
import com.trademaster.app.ui.StrategyListScreen

class MainActivity : ComponentActivity() {
    private val vm: MainVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifier.init(this)
        val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
        if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        val proj = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val d = r.data
            if (r.resultCode == RESULT_OK && d != null) com.trademaster.app.alerts.ScreenReadService.start(this, r.resultCode, d)
            else vm.say("Screen capture was not allowed, so the screen reader did not start.")
        }
        vm.onScreenRead = {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                vm.say("Allow 'Display over other apps' for Trading Master, then tap the button again.")
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
            } else {
                val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                proj.launch(mpm.createScreenCaptureIntent())
            }
        }
        handleIntent(intent)
        setContent { HxTheme { Root(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val sym = i?.getStringExtra("symbol") ?: return
        i.removeExtra("symbol")
        vm.openFromNotification(sym)
    }

    override fun onStart() { super.onStart(); AlertBus.foreground = true; vm.catchUpScan() }
    override fun onStop() { AlertBus.foreground = false; super.onStop() }
}

@Composable
private fun Root(vm: MainVM) {
    val screen = vm.screen
    BackHandler(enabled = screen !is Screen.Login && screen !is Screen.Market) { vm.back() }
    Box(Modifier.fillMaxSize().background(Hx.bg).systemBarsPadding()) {
      Box(Modifier.fillMaxSize().then(if (vm.scanPopup != null) Modifier.blur(14.dp) else Modifier)) {
        when (screen) {
            Screen.Login -> LoginScreen(vm)
            Screen.Market -> MarketScreen(vm)
            Screen.Admin -> AdminScreen(vm)
            Screen.Alerts -> AlertsScreen(vm)
            Screen.Hub -> HubScreen(vm)
            Screen.Overview -> OverviewScreen(vm)
            Screen.Analysis -> AnalysisScreen(vm)
            Screen.Paper -> PaperScreen(vm)
            Screen.Scanner -> ScannerScreen(vm)
            Screen.Bot -> BotScreen(vm)
            Screen.ModernAiSignal -> BotScreen(vm)
            Screen.Backtest -> BacktestScreen(vm)
            Screen.Patterns -> PatternsScreen(vm)
            Screen.Records -> RecordsScreen(vm)
            Screen.Forex -> ForexScreen(vm)
            Screen.Quotex -> QuotexScreen(vm)
            Screen.Terminal -> TerminalScreen(vm)
            Screen.StrategyList -> StrategyListScreen(vm)
            Screen.SniperSettings -> SniperSettingsScreen(vm)
            Screen.SniperSignals -> SniperSignalsScreen(vm)
            is Screen.CoinList -> CoinListScreen(vm, screen.strategyId)
            is Screen.Chart -> ChartScreen(vm, screen.strategyId, screen.symbol)
        }
      }
        AlertPopup(vm)
        ScanPopup(vm)
    }
}
