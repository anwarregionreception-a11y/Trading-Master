package com.trademaster.app.alerts

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.trademaster.app.data.Followed
import com.trademaster.app.data.Forex
import com.trademaster.app.data.QuickStore
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.QuickScan
import com.trademaster.app.engine.QuickSignal
import com.trademaster.app.engine.QxResult
import com.trademaster.app.engine.QxSignal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quick Signal: a small floating window that scans the major and minor forex pairs on its own, picks the one pair where the evidence
 * (70 strategies, candle patterns, chart patterns, indicators, currency strength) agrees most, and shows it as BUY or SELL with
 * FOLLOW and SKIP. One signal per 30 seconds at most; after FOLLOW or SKIP the next waiting signal appears.
 */
class QuickSignalService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var loop: Job? = null
    private lateinit var status: TextView
    private lateinit var card: LinearLayout
    private lateinit var stats: TextView
    private val queue = ArrayDeque<QuickSignal>()
    private var current: QuickSignal? = null
    private var shownAt = 0L
    private val cooldown = HashMap<String, Long>()
    private val followed = ArrayList<Followed>()
    private class Cached(val s: Forex.Series, val at: Long)
    private val cache = HashMap<String, Cached>()
    private val pairs = Forex.pairs.filter { it.group != "Exotic" }
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.init(this)
        val n = Notifier.monitorNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(4, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(4, n)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (root == null) {
            followed.addAll(QuickStore.load(this))
            build()
            loop = scope.launch { run() }
        }
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.MONOSPACE
    }
    private fun btn(text: String, color: Int) = tv(text, 13f, color, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(6), dp(10), dp(6), dp(10))
        background = GradientDrawable().apply { setColor(Color.argb(70, Color.red(color), Color.green(color), Color.blue(color))); cornerRadius = dp(8).toFloat(); setStroke(dp(1), color) }
    }

    private fun build() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.argb(238, 8, 14, 20)); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.parseColor("#FFC107")) }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("QUICK SIGNAL", 13f, Color.parseColor("#FFC107"), true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(tv("X", 15f, Color.parseColor("#FF5252"), true).apply { setPadding(dp(14), 0, 0, 0); setOnClickListener { stopSelf() } })
        box.addView(top)
        status = tv("Starting...", 9f, Color.LTGRAY)
        box.addView(status)
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        stats = tv("", 9f, Color.GRAY)
        box.addView(stats)
        val lp = WindowManager.LayoutParams(
            dp(225), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(6); y = dp(100) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        top.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; true }
                MotionEvent.ACTION_MOVE -> { lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm?.updateViewLayout(box, lp); true }
                else -> false
            }
        }
        wm?.addView(box, lp)
        root = box
        refreshStats()
    }

    private suspend fun series(code: String, yahoo: String, interval: String, ttl: Long): Forex.Series? {
        val key = "$code|$interval"
        val c = cache[key]
        if (c != null && System.currentTimeMillis() - c.at < ttl) return c.s
        return try { Forex.seriesFor(yahoo, interval).also { cache[key] = Cached(it, System.currentTimeMillis()) } } catch (e: CancellationException) { throw e } catch (_: Exception) { c?.s }
    }

    private suspend fun run() {
        var lastScan = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (now - lastScan >= 30_000L) {
                lastScan = now
                scan()
                settle()
            }
            // one signal per 30 seconds: show the next waiting signal when none is on screen
            if (current == null && queue.isNotEmpty()) next()
            val wait = ((lastScan + 30_000L - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            if (current == null && queue.isEmpty() && !status.text.startsWith("No data")) status.text = "No clear signal now. Next scan in ${wait}s"
            delay(1000)
        }
    }

    private suspend fun scan() {
        status.text = "Scanning ${pairs.size} pairs..."
        val gate = Semaphore(6)
        var failed = 0
        val t0 = System.currentTimeMillis()
        val data = coroutineScope {
            pairs.map { p -> async(Dispatchers.IO) {
                gate.withPermit {
                    val m1 = series(p.code, p.yahoo, "1m", 20_000L)
                    val m5 = if (m1 == null) null else series(p.code, p.yahoo, "5m", 45_000L)
                    Triple(p.code, m1, m5)
                }
            } }.awaitAll()
        }
        val ok = data.filter { it.second != null && it.third != null }
        failed = data.size - ok.size
        if (ok.isEmpty() || failed > data.size / 2) { status.text = "No data: the data source is slow or offline. Retrying."; return }
        val now = System.currentTimeMillis()
        val results = withContext(Dispatchers.Default) {
            ok.map { (code, m1, m5) -> async { code to QxSignal.read("1m", m1!!.candles, m5!!.candles, "5m", 1, now) } }.awaitAll().toMap()
        }
        val closes = ok.associate { it.first to it.second!!.candles }
        val strength = QuickScan.strength(closes)
        val labels = pairs.associate { it.code to it.label }
        val ranked = QuickScan.rank(results, labels, strength, now).filter { (cooldown[it.code] ?: 0L) < now }
        queue.clear(); queue.addAll(ranked)
        val bull = results.values.count { it.verdict == com.trademaster.app.engine.QxVerdict.UP }
        val bear = results.values.count { it.verdict == com.trademaster.app.engine.QxVerdict.DOWN }
        status.text = "scan ${fmt.format(Date())}: ${(System.currentTimeMillis() - t0) / 1000}s, $bull up / $bear down of ${results.size}" + if (failed > 0) ", $failed pairs no data" else ""
        // a signal that is still on screen but no longer first or no longer valid is replaced
        val cur = current
        if (cur != null && ranked.none { it.code == cur.code && it.up == cur.up } && System.currentTimeMillis() - shownAt > 30_000L) { current = null; card.removeAllViews() }
    }

    private fun next() {
        val s = queue.removeFirstOrNull() ?: return
        current = s; shownAt = System.currentTimeMillis()
        card.removeAllViews()
        val col = if (s.up) "#22C55E" else "#E5483B"
        val c = Color.parseColor(col)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply { setColor(Color.argb(60, Color.red(c), Color.green(c), Color.blue(c))); cornerRadius = dp(8).toFloat() }
        }
        box.addView(tv(s.label, 18f, Color.WHITE, true))
        box.addView(tv(if (s.up) "BUY (UP) 1 min" else "SELL (DOWN) 1 min", 15f, c, true))
        box.addView(tv("price ${com.trademaster.app.data.fmtPrice(s.price)}   found ${fmt.format(Date(s.time))}", 9f, Color.LTGRAY))
        for (r in s.reasons.take(3)) box.addView(tv("- " + r.take(75), 9f, Color.LTGRAY))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btn("FOLLOW", Color.parseColor("#22C55E")).apply { setOnClickListener { act(true) } }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) })
        row.addView(btn("SKIP", Color.parseColor("#9E9E9E")).apply { setOnClickListener { act(false) } }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        card.addView(box)
        buzz()
    }

    private fun act(follow: Boolean) {
        val s = current ?: return
        cooldown[s.code] = System.currentTimeMillis() + 5 * 60_000L
        if (follow) { followed.add(Followed(s.code, s.up, s.price, System.currentTimeMillis(), 1)); QuickStore.save(this, followed) }
        current = null; card.removeAllViews()
        refreshStats()
        // next waiting signal appears at once, if there is one
        if (queue.isNotEmpty()) next() else status.text = "Waiting for the next scan..."
    }

    /** Closes followed signals after their expiry using the closing price of the 1 minute candle that ends at expiry. */
    private suspend fun settle() {
        var changed = false
        val now = System.currentTimeMillis()
        for (f in followed.filter { it.status == "OPEN" && now > it.time + (it.expiryMin + 2) * 60_000L }) {
            try {
                val p = pairs.firstOrNull { it.code == f.code } ?: continue
                val s = Forex.seriesFor(p.yahoo, "1m")
                val expiry = ((f.time + f.expiryMin * 60_000L + 59_999L) / 60_000L) * 60_000L
                val c: Candle = s.candles.firstOrNull { it.time == expiry - 60_000L } ?: continue
                f.exit = c.close
                f.status = if (c.close == f.entry) "TIE" else if ((c.close > f.entry) == f.up) "WIN" else "LOSS"
                changed = true
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        if (changed) { QuickStore.save(this, followed); refreshStats() }
    }

    private fun refreshStats() {
        val w = followed.count { it.status == "WIN" }; val l = followed.count { it.status == "LOSS" }; val o = followed.count { it.status == "OPEN" }
        stats.text = "followed ${followed.size}: won $w, lost $l, open $o" + if (w + l >= 1) "  (${w * 100 / (w + l)}% of finished)" else "" + "\nSignal only. Not a win chance."
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(200)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        loop?.cancel(); scope.cancel()
        root?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        root = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) { androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, QuickSignalService::class.java)) }
    }
}
