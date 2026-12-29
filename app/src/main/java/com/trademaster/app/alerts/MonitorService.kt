package com.trademaster.app.alerts

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.trademaster.app.data.Binance
import com.trademaster.app.data.Forex
import com.trademaster.app.ui.ForexController
import com.trademaster.app.engine.Candle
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
    private var forexController: ForexController? = null
    private var nextForexScanAt = 0L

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
            val forexAuto = ForexSignalStore.autoEnabled(this)
            val forexFollow = ForexSignalStore.active(this)
            if (!unusual && watches.isEmpty() && !AlertStore.scanOn(this) && !forexAuto && forexFollow.isEmpty()) { stopSelf(); return }
            if (detector != null && detectorFutures != com.trademaster.app.data.Binance.futures) { detector?.stop(); detector = null }
            if (unusual && detector == null) { detectorFutures = com.trademaster.app.data.Binance.futures; detector = UnusualDetector { deliver(it) }.also { it.start() } }
            if (!unusual) { detector?.stop(); detector = null }
            for (w in watches) {
                try { check(w) } catch (_: Exception) {}
            }
            if (forexFollow.isNotEmpty()) {
                for (f in forexFollow) try { checkForexFollow(f) } catch (_: Exception) {}
            }
            if (forexAuto && System.currentTimeMillis() >= nextForexScanAt) {
                try { scanForexHighScore() } catch (_: Exception) {}
                nextForexScanAt = System.currentTimeMillis() + 5 * 60_000L
            }
            delay(45_000)
        }
    }


    /** Reuses the same TMP engine shown in Day Trader; scans 1H and 4H, never executes trades. */
    private suspend fun scanForexHighScore() {
        val controller = forexController ?: ForexController(this, scope) { "background-auto-analysis" }.also { forexController = it }
        for (tf in listOf("1h", "4h")) {
            controller.chooseInterval(tf)
            controller.scanNow(setOf("Major", "Minor", "Exotic"))
            while (controller.scanning) delay(500)
            for (s in controller.signals.filter { it.consensusPct >= 90 }) {
                val key = "${s.pair}_${s.interval}_${if (s.up) "BUY" else "SELL"}_${s.found}"
                if (ForexSignalStore.lastAutoKey(this, key) == null) {
                    ForexSignalStore.markAutoKey(this, key)
                    val side = if (s.up) "BUY" else "SELL"
                    val msg = "${s.pair} ${s.interval.uppercase()} · TMP technical score ${s.consensusPct}/100. Entry ${fmtPrice(s.price)}, SL ${fmtPrice(s.stopLoss)}, TP1 ${fmtPrice(s.takeProfit1)}, TP2 ${fmtPrice(s.takeProfit2)}. Paper analysis only; not a probability or guarantee."
                    deliver(AlertEvent(s.pair, "FOREX ${side} · ${s.consensusPct}/100", msg, side))
                }
            }
        }
    }

    /** Checks selected levels against the latest completed candle range and current quote. */
    private suspend fun checkForexFollow(f: FollowedForexSignal) {
        val pair = Forex.pairs.firstOrNull { it.code == f.pair } ?: return
        val s = if (f.interval == "4h") {
            val h = Forex.series(pair, "1h")
            val bars = h.candles.groupBy { it.time / 14_400_000L }.values.mapNotNull { g ->
                val xs = g.sortedBy { it.time }
                if (xs.size < 4) null else Candle(xs.first().time, xs.first().open, xs.maxOf { it.high }, xs.minOf { it.low }, xs.last().close, xs.sumOf { it.volume })
            }.sortedBy { it.time }
            Forex.Series(bars.takeLast(600), h.price, h.priceTime)
        } else Forex.series(pair, f.interval)
        if (!s.price.isFinite() || s.price <= 0.0) return
        val candles = s.candles.filter { it.time >= f.foundAt }
        if (candles.isEmpty()) return
        // Aggregate the full observed range so a brief touch is not lost between service polls.
        val high = maxOf(candles.maxOf { it.high }, s.price)
        val low = minOf(candles.minOf { it.low }, s.price)
        val slHit = f.watchSl && if (f.up) low <= f.sl else high >= f.sl
        val tp1Hit = f.watchTp1 && if (f.up) high >= f.tp1 else low <= f.tp1
        val tp2Hit = f.watchTp2 && if (f.up) high >= f.tp2 else low <= f.tp2
        if (!slHit && !tp1Hit && !tp2Hit) return
        val status = when {
            slHit && (tp1Hit || tp2Hit) -> "AMBIGUOUS"
            slHit -> "SL"
            tp2Hit -> "TP2"
            tp1Hit -> "TP1"
            else -> return
        }
        val now = System.currentTimeMillis()
        ForexSignalStore.finish(this, f.id, status, s.price, now)
        val side = if (f.up) "BUY" else "SELL"
        val detail = if (status == "AMBIGUOUS") "The latest candle touched both the stop and a target; candle data cannot prove which was first."
            else "Selected $status level reached. Current quote: ${fmtPrice(s.price)}."
        deliver(AlertEvent(f.pair, "FOREX FOLLOW · $status", "${f.pair} ${f.interval.uppercase()} $side · $detail This is a paper signal tracker, not a trade.", status))
    }
\n    private fun deliver(e: AlertEvent) {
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
            val needed = AlertStore.unusualOn(app) || AlertStore.watches(app).isNotEmpty() || AlertStore.scanOn(app) || ForexSignalStore.autoEnabled(app) || ForexSignalStore.active(app).isNotEmpty()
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
