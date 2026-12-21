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
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.TextView
import com.trademaster.app.data.Forex
import com.trademaster.app.engine.Candle
import com.trademaster.app.engine.QxResult
import com.trademaster.app.engine.QxSignal
import com.trademaster.app.engine.QxVerdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small draggable window shown over other apps (for example IQ Option). It has one button, ANALYSE. It reads the real market
 * chart of the chosen pair from the public data source (not from the other app's screen) and shows BUY / SELL / WAIT for the
 * next 1, 5 and 15 minutes.
 */
class OverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var job: Job? = null
    private var yahoo = ""
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var rows: LinearLayout
    private lateinit var button: TextView
    private lateinit var autoBtn: TextView
    private lateinit var pairList: ScrollView
    private var auto = false
    private var autoJob: Job? = null
    private val last = HashMap<Int, QxVerdict>()
    private class Cached(val s: Forex.Series, val at: Long)
    private val cache = HashMap<String, Cached>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.init(this)
        val n = Notifier.monitorNotification(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(2, n)
        val l = intent?.getStringExtra("label") ?: return START_NOT_STICKY
        val y = intent.getStringExtra("yahoo") ?: return START_NOT_STICKY
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (root == null) build()
        choosePair(l, y)
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.MONOSPACE
    }

    private fun build() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.argb(235, 8, 14, 20)); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.parseColor("#1FD6A5")) }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        title = tv("", 13f, Color.WHITE, true).apply { setOnClickListener { pairList.visibility = if (pairList.visibility == View.VISIBLE) View.GONE else View.VISIBLE } }
        top.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val close = tv("X", 15f, Color.parseColor("#FF5252"), true).apply { setPadding(dp(14), 0, 0, 0); setOnClickListener { stopSelf() } }
        top.addView(close)
        box.addView(top)
        box.addView(tv("tap the pair name to change it", 8f, Color.GRAY))
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (a in Forex.quotexAssets) {
            listBox.addView(tv(a.label + "   " + a.group.lowercase(), 12f, Color.WHITE).apply {
                setPadding(dp(6), dp(7), dp(6), dp(7))
                setOnClickListener { choosePair(a.label, a.yahoo) }
            })
        }
        pairList = ScrollView(this).apply { addView(listBox); visibility = View.GONE }
        box.addView(pairList, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(190)))
        button = tv("ANALYSE", 14f, Color.parseColor("#1FD6A5"), true).apply {
            gravity = Gravity.CENTER; setPadding(dp(8), dp(9), dp(8), dp(9))
            background = GradientDrawable().apply { setColor(Color.argb(60, 31, 214, 165)); cornerRadius = dp(8).toFloat(); setStroke(dp(1), Color.parseColor("#1FD6A5")) }
            setOnClickListener { analyse() }
        }
        box.addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        autoBtn = tv("[ ] AUTO every 10 s", 12f, Color.LTGRAY, true).apply {
            setPadding(dp(4), dp(8), dp(4), dp(4))
            setOnClickListener { setAuto(!auto) }
        }
        box.addView(autoBtn)
        status = tv("", 10f, Color.LTGRAY)
        box.addView(status)
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(rows)

        val lp = WindowManager.LayoutParams(
            dp(215), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(120) }
        // drag by the title row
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
    }

    private var label = ""

    private fun choosePair(l: String, y: String) {
        label = l; yahoo = y; title.text = l
        cache.clear(); last.clear(); rows.removeAllViews()
        pairList.visibility = View.GONE
        status.text = "Tap ANALYSE"
    }

    private fun setAuto(on: Boolean) {
        auto = on
        autoBtn.text = if (on) "[x] AUTO every 10 s: ON" else "[ ] AUTO every 10 s"
        autoBtn.setTextColor(if (on) Color.parseColor("#1FD6A5") else Color.LTGRAY)
        autoJob?.cancel()
        if (on) autoJob = scope.launch { while (true) { runOnce(true); delay(10_000) } }
    }

    private fun analyse() {
        if (auto) return
        scope.launch { runOnce(false) }
    }

    /** Chart data is reused for a while so that the 10 second loop does not call the data source too often. */
    private suspend fun get(interval: String, ttl: Long): Forex.Series {
        val key = "$yahoo|$interval"
        val c = cache[key]
        if (c != null && System.currentTimeMillis() - c.at < ttl) return c.s
        val s = Forex.seriesFor(yahoo, interval)
        cache[key] = Cached(s, System.currentTimeMillis())
        return s
    }

    private var running = false
    private suspend fun runOnce(fromAuto: Boolean) {
        if (running || yahoo.isEmpty()) return
        running = true
        if (!fromAuto) button.text = "READING CHART..."
        try {
            val s1 = get("1m", 8_000); val s5 = get("5m", 45_000); val s15 = get("15m", 120_000); val s60 = get("1h", 300_000)
            val now = System.currentTimeMillis()
            val res = withContext(Dispatchers.Default) {
                listOf(
                    QxSignal.read("1m", s1.candles, s5.candles, "5m", 1, now),   // used for 30 s and 1 min
                    QxSignal.read("5m", s5.candles, s15.candles, "15m", 5, now),
                    QxSignal.read("15m", s15.candles, s60.candles, "1h", 15, now),
                )
            }
            show(res, s1.priceTime, s1.price, now)
            // buzz when 1, 5 or 15 minute direction changes to BUY or SELL during auto mode
            if (fromAuto) {
                var changed = false
                for ((i, r) in res.withIndex()) { val prev = last[i]; if (prev != null && prev != r.verdict && r.verdict != QxVerdict.WAIT) changed = true; last[i] = r.verdict }
                if (changed) buzz()
            } else res.forEachIndexed { i, r -> last[i] = r.verdict }
        } catch (e: CancellationException) { running = false; throw e } catch (e: Exception) { status.text = "Could not load data. Check internet." }
        if (!fromAuto) button.text = "ANALYSE"
        running = false
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(250)
        } catch (_: Exception) {}
    }

    private fun show(res: List<QxResult>, priceTime: Long, price: Double, now: Long) {
        rows.removeAllViews()
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val behind = if (priceTime > 0) (now - priceTime) / 1000 else -1
        status.text = (if (auto) "auto, " else "") + "read ${fmt.format(Date(now))}  price ${com.trademaster.app.data.fmtPrice(price)}" + if (behind >= 0) "\ndata ${behind}s behind" else ""
        // rows: 30 s and 1 min both come from the 1 minute chart
        val view = listOf("30 sec" to res[0], "1 min" to res[0], "5 min" to res[1], "15 min" to res[2])
        for ((name, r) in view) {
            val (word, col) = when (r.verdict) { QxVerdict.UP -> "BUY (UP)" to "#22C55E"; QxVerdict.DOWN -> "SELL (DOWN)" to "#E5483B"; else -> "WAIT" to "#FFC107" }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(5), dp(8), dp(5))
                background = GradientDrawable().apply { setColor(Color.argb(70, Color.red(Color.parseColor(col)), Color.green(Color.parseColor(col)), Color.blue(Color.parseColor(col)))); cornerRadius = dp(6).toFloat() }
            }
            box.addView(tv("next $name:  $word", 13f, Color.parseColor(col), true))
            if (name == "30 sec") box.addView(tv("uses 1 min candles: weakest", 8f, Color.LTGRAY))
            else if (r.verdict != QxVerdict.WAIT) r.ranges.firstOrNull()?.let { box.addView(tv(it.take(90), 9f, Color.LTGRAY)) }
            else r.warnings.firstOrNull()?.let { box.addView(tv(it.take(70), 9f, Color.LTGRAY)) }
            rows.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5) })
        }
        rows.addView(tv("Signal only. Not a win chance.", 8f, Color.GRAY))
    }

    override fun onDestroy() {
        job?.cancel(); autoJob?.cancel(); scope.cancel()
        root?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        root = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, label: String, yahoo: String) {
            val i = Intent(context, OverlayService::class.java).putExtra("label", label).putExtra("yahoo", yahoo)
            androidx.core.content.ContextCompat.startForegroundService(context, i)
        }
    }
}
