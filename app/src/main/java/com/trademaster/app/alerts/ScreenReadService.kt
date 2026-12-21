package com.trademaster.app.alerts

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.trademaster.app.data.Forex
import com.trademaster.app.data.QxAsset
import com.trademaster.app.engine.QxResult
import com.trademaster.app.engine.QxSignal
import com.trademaster.app.engine.QxVerdict
import com.trademaster.app.engine.ScreenCandles
import com.trademaster.app.engine.ScreenRead
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Experimental screen reader. With the user's permission (Android's screen-capture dialog) it takes one screenshot when the user taps
 * READ SCREEN, finds the candles of the chart area the user selected by their colour, reads the pair name from the top of the screen
 * with on-device text recognition, and shows a direction. It only looks; it never taps or trades.
 */
class ScreenReadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var panel: LinearLayout? = null
    private var picker: FrameLayout? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var sw = 0; private var sh = 0
    private var job: Job? = null
    private var lastSize = 0
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var readBtn: TextView
    private lateinit var sizeBtn: TextView
    private val sizes = listOf("10s", "15s", "30s", "1m", "2m", "5m", "15m")
    private fun prefs() = getSharedPreferences("tm", 0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.init(this)
        val n = Notifier.monitorNotification(this)
        if (Build.VERSION.SDK_INT >= 29) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(3, n)
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra("data")
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        teardown()
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = mpm.getMediaProjection(code, data) ?: throw IllegalStateException("no projection")
            p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { handler.post { stopSelf() } } }, handler)
            projection = p
            wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION") wm!!.defaultDisplay.getRealMetrics(dm)
            sw = dm.widthPixels; sh = dm.heightPixels
            val r = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 2)
            reader = r
            display = p.createVirtualDisplay("tm_read", sw, sh, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)
            if (panel == null) buildPanel()
            status.text = if (hasRegion()) "Open your chart app, then tap READ SCREEN." else "First tap SET AREA and mark the chart."
        } catch (e: Exception) { stopSelf() }
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.MONOSPACE
    }
    private fun btn(text: String, color: Int) = tv(text, 12f, color, true).apply {
        gravity = Gravity.CENTER; setPadding(dp(8), dp(8), dp(8), dp(8))
        background = GradientDrawable().apply { setColor(Color.argb(60, Color.red(color), Color.green(color), Color.blue(color))); cornerRadius = dp(8).toFloat(); setStroke(dp(1), color) }
    }

    /** The chart area is saved separately for the phone held upright and held sideways. */
    private fun key(k: String) = (if (sw > sh) "srL_" else "srP_") + k
    private fun hasRegion() = prefs().contains(key("l"))
    private fun region(): IntArray? {
        val p = prefs()
        if (!p.contains(key("l"))) return null
        return intArrayOf((p.getFloat(key("l"), 0f) * sw).toInt(), (p.getFloat(key("t"), 0f) * sh).toInt(), (p.getFloat(key("r"), 1f) * sw).toInt(), (p.getFloat(key("b"), 1f) * sh).toInt())
    }

    /** The phone may have been turned since the service started: make the capture match the current screen size. */
    private fun syncSize() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION") wm!!.defaultDisplay.getRealMetrics(dm)
        if (dm.widthPixels == sw && dm.heightPixels == sh) return
        sw = dm.widthPixels; sh = dm.heightPixels
        val old = reader
        val r = ImageReader.newInstance(sw, sh, PixelFormat.RGBA_8888, 2)
        reader = r
        display?.resize(sw, sh, dm.densityDpi)
        display?.surface = r.surface
        old?.close()
    }

    private fun buildPanel() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { setColor(Color.argb(238, 8, 14, 20)); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.parseColor("#29B6F6")) }
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("SCREEN READER", 12f, Color.WHITE, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(tv("X", 15f, Color.parseColor("#FF5252"), true).apply { setPadding(dp(14), 0, 0, 0); setOnClickListener { stopSelf() } })
        box.addView(top)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val area = btn("SET AREA", Color.parseColor("#FFC107")).apply { setOnClickListener { pickArea() } }
        sizeBtn = btn("CANDLE " + (prefs().getString("sr_tf", "1m") ?: "1m"), Color.parseColor("#B388FF")).apply {
            setOnClickListener { val cur = prefs().getString("sr_tf", "1m") ?: "1m"; val nx = sizes[(sizes.indexOf(cur) + 1) % sizes.size]; prefs().edit().putString("sr_tf", nx).apply(); text = "CANDLE $nx" }
        }
        row.addView(area, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) })
        row.addView(sizeBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        readBtn = btn("READ SCREEN", Color.parseColor("#1FD6A5")).apply { setOnClickListener { readScreen() } }
        box.addView(readBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        status = tv("", 10f, Color.LTGRAY)
        box.addView(status)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val sv = ScrollView(this).apply { addView(results) }
        box.addView(sv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(240)))
        val lp = WindowManager.LayoutParams(
            dp(235), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(6); y = dp(90) }
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        top.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; true }
                MotionEvent.ACTION_MOVE -> { lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm?.updateViewLayout(box, lp); true }
                else -> false
            }
        }
        wm?.addView(box, lp)
        panel = box
    }

    // ---- choosing the chart area ----
    private inner class RegionView(ctx: Context) : View(ctx) {
        var x0 = 0f; var y0 = 0f; var x1 = 0f; var y1 = 0f; var has = false
        private val fill = Paint().apply { color = Color.argb(50, 41, 182, 246) }
        private val line = Paint().apply { color = Color.parseColor("#29B6F6"); style = Paint.Style.STROKE; strokeWidth = 4f }
        private val dim = Paint().apply { color = Color.argb(110, 0, 0, 0) }
        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
            if (has) { c.drawRect(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1), fill); c.drawRect(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1), line) }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; x1 = e.x; y1 = e.y; has = true }
                MotionEvent.ACTION_MOVE -> { x1 = e.x; y1 = e.y }
            }
            invalidate(); return true
        }
    }

    private fun pickArea() {
        if (picker != null) return
        syncSize()
        panel?.visibility = View.GONE
        val rv = RegionView(this)
        val fl = FrameLayout(this)
        fl.addView(rv, FrameLayout.LayoutParams(-1, -1))
        fl.addView(tv("Drag a rectangle around ONLY the candles (not the buy / sell buttons, not the price axis).", 12f, Color.WHITE, true).apply { setPadding(dp(16), dp(40), dp(16), 0) }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        val save = btn("SAVE AREA", Color.parseColor("#1FD6A5")).apply {
            setOnClickListener {
                if (rv.has && Math.abs(rv.x1 - rv.x0) > 80 && Math.abs(rv.y1 - rv.y0) > 80) {
                    prefs().edit().putFloat(key("l"), minOf(rv.x0, rv.x1) / sw).putFloat(key("t"), minOf(rv.y0, rv.y1) / sh).putFloat(key("r"), maxOf(rv.x0, rv.x1) / sw).putFloat(key("b"), maxOf(rv.y0, rv.y1) / sh).apply()
                    status.text = "Area saved. Tap READ SCREEN."
                }
                closePicker()
            }
        }
        val cancel = btn("CANCEL", Color.parseColor("#FF5252")).apply { setOnClickListener { closePicker() } }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), 0, dp(16), dp(40)) }
        bar.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) }); bar.addView(save, LinearLayout.LayoutParams(0, -2, 1f))
        fl.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        val lp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        wm?.addView(fl, lp)
        picker = fl
    }

    private fun closePicker() { picker?.let { try { wm?.removeView(it) } catch (_: Exception) {} }; picker = null; panel?.visibility = View.VISIBLE }

    // ---- reading ----
    private fun grab(): Bitmap? {
        val img = reader?.acquireLatestImage() ?: return null
        try {
            val pl = img.planes[0]
            val bw = pl.rowStride / pl.pixelStride
            val bmp = Bitmap.createBitmap(bw, sh, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(pl.buffer)
            return if (bw > sw) Bitmap.createBitmap(bmp, 0, 0, sw, sh) else bmp
        } finally { img.close() }
    }

    private suspend fun ocr(bmp: Bitmap): Text? = suspendCancellableCoroutine { cont ->
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        rec.process(InputImage.fromBitmap(bmp, 0)).addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resume(null) }
    }

    /** Finds a known pair name in the top of the screen. If several tabs are open, the one on the brightest tab is taken (the active one). */
    private fun findPair(t: Text?, bmp: Bitmap): Pair<QxAsset, Boolean>? {
        if (t == null) return null
        var best: Triple<QxAsset, Boolean, Double>? = null
        for (b in t.textBlocks) for (ln in b.lines) {
            val up = ln.text.uppercase().replace(" ", "")
            val a = Forex.quotexAssets.firstOrNull { up.contains(it.label.uppercase().replace(" ", "")) } ?: continue
            val otc = up.contains("OTC")
            val r = ln.boundingBox ?: continue
            var sum = 0.0; var cnt = 0
            val x0 = (r.left - 10).coerceAtLeast(0); val x1 = (r.right + 10).coerceAtMost(bmp.width - 1); val y0 = (r.top - 10).coerceAtLeast(0); val y1 = (r.bottom + 10).coerceAtMost(bmp.height - 1)
            var y = y0
            while (y <= y1) { var x = x0; while (x <= x1) { val p = bmp.getPixel(x, y); sum += (Color.red(p) + Color.green(p) + Color.blue(p)) / 3.0; cnt++; x += 4 }; y += 4 }
            val lum = if (cnt == 0) 0.0 else sum / cnt
            if (best == null || lum > best.third) best = Triple(a, otc, lum)
        }
        return best?.let { it.first to it.second }
    }

    private fun readScreen() {
        if (job?.isActive == true) return
        syncSize()
        val reg = region()
        if (reg == null) { status.text = "First tap SET AREA and mark the chart (the phone is " + (if (sw > sh) "sideways" else "upright") + ": each way needs its own area)."; return }
        readBtn.text = "READING..."
        results.removeAllViews()
        panel?.visibility = View.INVISIBLE      // so the panel is not in the screenshot
        job = scope.launch {
            try {
                delay(if (lastSize != sw * 10000 + sh) 1500 else 700)
                lastSize = sw * 10000 + sh
                var bmp: Bitmap? = null
                var tries = 0
                while (bmp == null && tries < 8) { bmp = grab(); if (bmp == null) { delay(200); tries++ } }
                panel?.visibility = View.VISIBLE
                if (bmp == null) { status.text = "No screen picture arrived. Try again."; readBtn.text = "READ SCREEN"; return@launch }
                val b = bmp
                val pxs = IntArray(sw * sh); b.getPixels(pxs, 0, sw, 0, 0, sw, sh)
                // an app that blocks screenshots gives a black picture
                var dark = 0; var step = 0; var i = 0
                while (i < pxs.size) { val p = pxs[i]; if (Color.red(p) + Color.green(p) + Color.blue(p) < 12) dark++; step++; i += 97 }
                if (dark > step * 0.985) { status.text = "The screen came out black. The app you are reading blocks screen capture, so it cannot be read."; readBtn.text = "READ SCREEN"; return@launch }
                val tf = prefs().getString("sr_tf", "1m") ?: "1m"
                val candles = withContext(Dispatchers.Default) { ScreenCandles.extract(pxs, sw, sh, reg) }
                val screen = withContext(Dispatchers.Default) { ScreenRead.analyze(candles, tf) }
                val topPart = Bitmap.createBitmap(b, 0, 0, sw, (sh * 0.3).toInt())
                val pair = findPair(ocr(topPart), topPart)
                var market: List<QxResult>? = null
                var priceNote = ""
                if (pair != null && !pair.second) {
                    try {
                        val y = pair.first.yahoo
                        val s1 = Forex.seriesFor(y, "1m"); val s5 = Forex.seriesFor(y, "5m"); val s15 = Forex.seriesFor(y, "15m"); val s60 = Forex.seriesFor(y, "1h")
                        val now = System.currentTimeMillis()
                        market = withContext(Dispatchers.Default) {
                            listOf(QxSignal.read("1m", s1.candles, s5.candles, "5m", 1, now), QxSignal.read("5m", s5.candles, s15.candles, "15m", 5, now), QxSignal.read("15m", s15.candles, s60.candles, "1h", 15, now))
                        }
                        if (s1.priceTime > 0) priceNote = "market data ${(now - s1.priceTime) / 1000}s behind"
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { priceNote = "market data not loaded" }
                }
                show(screen.verdict, screen.candles, screen.lines, screen.warnings, pair, market, tf, priceNote)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { status.text = "Something went wrong: ${e.javaClass.simpleName}" }
            panel?.visibility = View.VISIBLE
            readBtn.text = "READ SCREEN"
        }
    }

    private fun word(v: QxVerdict) = when (v) { QxVerdict.UP -> "BUY (UP)" to "#22C55E"; QxVerdict.DOWN -> "SELL (DOWN)" to "#E5483B"; else -> "WAIT" to "#FFC107" }

    private fun add(text: String, size: Float, color: String, bold: Boolean = false) { results.addView(tv(text, size, Color.parseColor(color), bold)) }

    private fun show(v: QxVerdict, n: Int, lines: List<String>, warns: List<String>, pair: Pair<QxAsset, Boolean>?, market: List<QxResult>?, tf: String, note: String) {
        results.removeAllViews()
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        status.text = "read at ${fmt.format(Date())}"
        // final decision: with market data both must agree; without it the screen reading alone is shown with a caution
        val horizon = when (tf) { "10s", "15s", "30s", "1m" -> 0; "2m", "5m" -> 1; else -> 2 }
        val m = market?.get(horizon)
        val final = if (m == null) v else if (m.verdict == v) v else QxVerdict.WAIT
        val (w, c) = word(final)
        add(w, 20f, c, true)
        add(
            when {
                m == null && pair?.second == true -> "OTC chart: no real market data exists for it, so only the screen reading is used."
                m == null -> "Pair not recognised or no market data: screen reading only."
                m.verdict == v -> "Screen and market data agree."
                else -> "Screen and market data disagree or one says WAIT: no clear direction."
            }, 9f, "#BBBBBB",
        )
        add("Pair on screen: " + (pair?.let { it.first.label + if (it.second) " (OTC)" else "" } ?: "not found"), 10f, "#FFFFFF")
        val (sw2, sc) = word(v)
        add("SCREEN CHART ($n candles, $tf): $sw2", 11f, sc, true)
        for (l in lines.take(4)) add("- $l", 9f, "#DDDDDD")
        if (market != null) {
            add("MARKET DATA ($note)", 11f, "#29B6F6", true)
            for (r in market) { val (mw, mc) = word(r.verdict); add("next ${r.expiryMin} min: $mw", 10f, mc, true) }
        }
        for (x in warns) add("! $x", 9f, "#FFC107")
        add("debug: screen ${sw}x${sh}, ${ScreenCandles.debug}", 8f, "#777777")
        add("Signal only. Not a win chance. Nothing is tapped or traded for you.", 8f, "#888888")
    }

    private fun teardown() {
        display?.release(); display = null
        reader?.close(); reader = null
        projection?.stop(); projection = null
    }

    override fun onDestroy() {
        job?.cancel(); scope.cancel()
        closePicker()
        panel?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        panel = null
        teardown()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, code: Int, data: Intent) {
            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, ScreenReadService::class.java).putExtra("code", code).putExtra("data", data))
        }
    }
}
