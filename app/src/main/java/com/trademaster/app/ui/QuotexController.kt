package com.trademaster.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trademaster.app.data.Forex
import com.trademaster.app.data.QxAsset
import com.trademaster.app.engine.QxResult
import com.trademaster.app.engine.QxSignal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Signal-only section for time-based (binary option) trading. It reads the real market chart and never connects to any broker. */
class QuotexController(private val scope: CoroutineScope) {
    var asset by mutableStateOf(Forex.quotexAssets.first()); private set
    var expiry by mutableIntStateOf(5); private set
    var busy by mutableStateOf(false); private set
    var result by mutableStateOf<QxResult?>(null); private set
    var resultAsset by mutableStateOf(""); private set
    var resultAt by mutableStateOf(0L); private set
    var error by mutableStateOf<String?>(null); private set

    fun chooseAsset(a: QxAsset) { asset = a; result = null; error = null }
    fun chooseExpiry(m: Int) { expiry = m; result = null }

    fun getSignal() {
        if (busy) return
        busy = true; error = null
        val a = asset; val exp = expiry
        scope.launch {
            try {
                val main = QxSignal.expiryInterval(exp)
                val hi = QxSignal.higherInterval(main)
                val s = Forex.seriesFor(a.yahoo, main)
                val h = try { Forex.seriesFor(a.yahoo, hi).candles } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val now = System.currentTimeMillis()
                result = withContext(Dispatchers.Default) { QxSignal.read(main, s.candles, h, hi, exp, now) }
                resultAsset = a.label; resultAt = now
            } catch (e: CancellationException) { throw e } catch (e: Exception) { error = "Could not load the chart for ${a.label}. Check internet or try another pair." }
            busy = false
        }
    }
}
