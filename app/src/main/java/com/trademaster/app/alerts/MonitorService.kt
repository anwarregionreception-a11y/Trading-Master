package com.trademaster.app.alerts

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.trademaster.app.data.Binance
import com.trademaster.app.engine.Side
import com.trademaster.app.data.fmtPrice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps running (with a small ongoing notification) so alerts also arrive when the app is closed or the phone is locked.
 * Does two jobs: unusual-volume detection and checking the user's watched coins on every closed candle.
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private var detector: UnusualDetector? = null
    private var detectorFutures = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.init(this)
        val n = Notifier.monitorNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        ScanEngine.resume(this)
        if (loop == null) loop = scope.launch { run() }
        return START_STICKY
    }

    private suspend fun run() {
        while (true) {
            val unusual = AlertStore.unusualOn(this)
            val watches = AlertStore.watches(this)
            if (!unusual && watches.isEmpty() && !AlertStore.scanOn(this)) { stopSelf(); return }
            if (detector != null && detectorFutures != com.trademaster.app.data.Binance.futures) { detector?.stop(); detector = null }
            if (unusual && detector == null) { detectorFutures = com.trademaster.app.data.Binance.futures; detector = UnusualDetector { deliver(it) }.also { it.start() } }
            if (!unusual) { detector?.stop(); detector = null }
            for (w in watches) {
                try { check(w) } catch (_: Exception) {}
            }
            delay(45_000)
        }
    }

    private fun deliver(e: AlertEvent) {
        AlertBus.emit(e)
        if (!AlertBus.foreground) Notifier.alert(this, e)
    }

    private suspend fun check(w: Watch) {
        val all = Binance.candles(w.symbol, w.interval, 300)
        val closed = all.dropLast(1) // the last candle is still forming
        if (closed.size < 60) return
        val strat = AlertStore.resolve(this, w.strategyId)
        val last = strat.run(closed).signals.lastOrNull() ?: return
        if (last.index < closed.size - 2) return // older than the last two candles
        if (last.time <= AlertStore.lastAlerted(this, w.key)) return
        AlertStore.setLastAlerted(this, w.key, last.time)
        val base = w.symbol.removeSuffix("USDT")
        val buy = last.side == Side.BUY
        val now = all.last().close
        val text = "${strat.name} (${w.interval}): ${if (buy) "BUY" else "SELL"} range around ${fmtPrice(last.entry)}. " +
            "Take profit ${fmtPrice(last.tp)}, stop loss ${fmtPrice(last.sl)}. Price now ${fmtPrice(now)}."
        deliver(AlertEvent(w.symbol, "${if (buy) "BUY" else "SELL"} SIGNAL: $base", text, if (buy) "BUY" else "SELL"))
    }

    override fun onDestroy() {
        detector?.stop()
        detector = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Starts the service if something needs watching, otherwise stops it. */
        fun sync(context: Context) {
            val app = context.applicationContext
            val needed = AlertStore.unusualOn(app) || AlertStore.watches(app).isNotEmpty() || AlertStore.scanOn(app)
            val i = Intent(app, MonitorService::class.java)
            if (needed) {
                try { ContextCompat.startForegroundService(app, i) } catch (_: Exception) {}
            } else app.stopService(i)
        }

        fun stop(context: Context) {
            context.applicationContext.stopService(Intent(context.applicationContext, MonitorService::class.java))
        }
    }
}
