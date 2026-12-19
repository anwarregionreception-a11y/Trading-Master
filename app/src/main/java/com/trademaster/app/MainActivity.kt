package com.trademaster.app

import android.os.Bundle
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
        setContent { HxTheme { Root(vm) } }
    }
}

@Composable
private fun Root(vm: MainVM) {
    val screen = vm.screen
    BackHandler(enabled = screen !is Screen.Login && screen !is Screen.Market) { vm.back() }
    Box(Modifier.fillMaxSize().background(Hx.bg).systemBarsPadding()) {
        when (screen) {
            Screen.Login -> LoginScreen(vm)
            Screen.Market -> MarketScreen(vm)
            Screen.Admin -> AdminScreen(vm)
            Screen.StrategyList -> StrategyListScreen(vm)
            is Screen.CoinList -> CoinListScreen(vm, screen.strategyId)
            is Screen.Chart -> ChartScreen(vm, screen.strategyId, screen.symbol)
        }
    }
}
