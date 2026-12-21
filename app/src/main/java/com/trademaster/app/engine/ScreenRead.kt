package com.trademaster.app.engine

import kotlin.math.abs

class ScreenReading(val verdict: QxVerdict, val candles: Int, val lines: List<String>, val warnings: List<String>)

/**
 * Reads a chart from the pixels of a screenshot: green and red candles are found by colour. The price scale is unknown, so prices
 * are in made-up units (pixels). That is enough for shape-based ideas (trend, momentum, candle patterns) and nothing more.
 */
object ScreenCandles {
    /** Numbers from the last extract call, shown on screen so a failed reading can be understood. */
    @Volatile var debug: String = ""

    private fun isGreen(p: Int): Boolean { val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; return g > 110 && g > r + 40 && g > b + 30 }
    private fun isRed(p: Int): Boolean { val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; return r > 150 && r > g + 60 && r > b + 40 }

    private class Run(val x0: Int, val x1: Int, val green: Boolean, val minY: Int, val maxY: Int, val bodyTop: Int, val bodyBottom: Int) { val width get() = x1 - x0 + 1 }

    /** [region] = left, top, right, bottom in pixels. Returns candles left to right, or an empty list. */
    fun extract(px: IntArray, w: Int, h: Int, region: IntArray): List<Candle> {
        val l = region[0].coerceIn(0, w - 1); val t = region[1].coerceIn(0, h - 1); val r = region[2].coerceIn(l + 1, w); val b = region[3].coerceIn(t + 1, h)
        val g0 = IntArray(r - l) { Int.MAX_VALUE }; val g1 = IntArray(r - l) { -1 }; val gc = IntArray(r - l)
        val r0 = IntArray(r - l) { Int.MAX_VALUE }; val r1 = IntArray(r - l) { -1 }; val rc = IntArray(r - l)
        for (y in t until b) {
            val row = y * w
            for (x in l until r) {
                val p = px[row + x]
                val i = x - l
                if (isGreen(p)) { gc[i]++; if (y < g0[i]) g0[i] = y; if (y > g1[i]) g1[i] = y }
                else if (isRed(p)) { rc[i]++; if (y < r0[i]) r0[i] = y; if (y > r1[i]) r1[i] = y }
            }
        }
        val runs = ArrayList<Run>()
        var i = 0
        while (i < r - l) {
            if (gc[i] + rc[i] < 2) { i++; continue }
            var j = i
            while (j + 1 < r - l && gc[j + 1] + rc[j + 1] >= 2) j++
            var gs = 0; var rs = 0
            for (k in i..j) { gs += gc[k]; rs += rc[k] }
            val green = gs >= rs
            var minY = Int.MAX_VALUE; var maxY = -1
            for (k in i..j) { if (green) { if (g1[k] >= 0) { minY = minOf(minY, g0[k]); maxY = maxOf(maxY, g1[k]) } } else if (r1[k] >= 0) { minY = minOf(minY, r0[k]); maxY = maxOf(maxY, r1[k]) } }
            if (maxY >= 0 && maxY - minY >= 2) {
                // body rows: rows where most of the run's width is coloured
                val cnt = IntArray(maxY - minY + 1)
                for (y in minY..maxY) { var c = 0; for (x in (l + i)..(l + j)) { val p = px[y * w + x]; if (if (green) isGreen(p) else isRed(p)) c++ }; cnt[y - minY] = c }
                val mx = cnt.max()
                var bt = -1; var bb = -1
                if (mx >= 3) { for (k in cnt.indices) if (cnt[k] >= 0.6 * mx) { if (bt < 0) bt = k; bb = k } }
                val bodyTop = if (bt < 0) (minY + maxY) / 2 else minY + bt
                val bodyBottom = if (bb < 0) (minY + maxY) / 2 else minY + bb
                runs.add(Run(l + i, l + j, green, minY, maxY, bodyTop, bodyBottom))
            }
            i = j + 1
        }
        var gpx = 0; var rpx = 0
        for (k in g0.indices) { gpx += gc[k]; rpx += rc[k] }
        debug = "area ${r - l}x${b - t}px, green px $gpx, red px $rpx, shapes ${runs.size}"
        if (runs.size < 5) return emptyList()
        val medW = runs.map { it.width }.sorted()[runs.size / 2]
        val chartH = b - t
        val kept = runs.filter { it.width <= maxOf(3, (medW * 2.2).toInt()) && (it.maxY - it.minY) < chartH * 0.92 }
        fun p(y: Int) = 1000.0 + (b - y) * 0.02
        debug += ", kept ${kept.size}"
        return kept.mapIndexed { n, c ->
            val top = p(c.bodyTop); val bot = p(c.bodyBottom)
            Candle(n * 60_000L, if (c.green) bot else top, p(c.minY), p(c.maxY), if (c.green) top else bot, 0.0)
        }
    }
}

object ScreenRead {
    fun analyze(c: List<Candle>, candleLabel: String): ScreenReading {
        val warn = ArrayList<String>()
        if (c.size < 25) return ScreenReading(QxVerdict.WAIT, c.size, emptyList(), listOf("Only ${c.size} candles found. Zoom the chart out so at least 30 candles show, and select only the chart area."))
        val n = c.size
        val cl = DoubleArray(n) { c[it].close }
        val e5 = Ind.ema(cl, 5); val e13 = Ind.ema(cl, 13)
        val rsi = Ind.rsi(cl, 14)
        val atr = (1 until n).map { maxOf(c[it].high - c[it].low, abs(c[it].high - c[it - 1].close), abs(c[it].low - c[it - 1].close)) }.takeLast(14).average().coerceAtLeast(1e-9)
        val lines = ArrayList<String>()

        // 1. trend and momentum
        var trend = 0.0
        trend += if (e5[n - 1] > e13[n - 1]) 0.4 else -0.4
        trend += if (e13[n - 1] > e13[n - 6]) 0.3 else -0.3
        trend += if (cl[n - 1] > e13[n - 1]) 0.3 else -0.3
        lines.add("Trend: EMA5 ${if (e5[n - 1] > e13[n - 1]) "above" else "below"} EMA13, EMA13 ${if (e13[n - 1] > e13[n - 6]) "rising" else "falling"}")

        // 2. oscillator
        val rv = rsi[n - 1]
        val osc = if (rv.isNaN()) 0.0 else ((rv - 50) / 50).coerceIn(-1.0, 1.0)
        if (!rv.isNaN()) lines.add("RSI 14: ${"%.0f".format(rv)}" + if (rv > 70) " (overbought)" else if (rv < 30) " (oversold)" else "")
        if (!rv.isNaN() && rv > 75) warn.add("RSI is very high: a pause or pullback is possible.")
        if (!rv.isNaN() && rv < 25) warn.add("RSI is very low: a bounce is possible.")

        // 3. candles and structure
        var pa = 0.0
        val l1 = c[n - 1]; val l2 = c[n - 2]; val l3 = c[n - 3]
        fun up(k: Candle) = k.close > k.open
        if (up(l1) && up(l2) && up(l3) && l1.close > l2.close && l2.close > l3.close) { pa += 0.6; lines.add("Last 3 candles all rising") }
        if (!up(l1) && !up(l2) && !up(l3) && l1.close < l2.close && l2.close < l3.close) { pa -= 0.6; lines.add("Last 3 candles all falling") }
        if (!up(l2) && up(l1) && l1.close >= l2.open && l1.open <= l2.close) { pa += 0.5; lines.add("Bullish engulfing on the last candle") }
        if (up(l2) && !up(l1) && l1.close <= l2.open && l1.open >= l2.close) { pa -= 0.5; lines.add("Bearish engulfing on the last candle") }
        val body = abs(l1.close - l1.open); val range = l1.high - l1.low
        if (range > 0 && body <= range * 0.3) {
            val lower = minOf(l1.open, l1.close) - l1.low; val upper = l1.high - maxOf(l1.open, l1.close)
            if (lower >= range * 0.6) { pa += 0.4; lines.add("Long lower wick on the last candle (buyers pushed back)") }
            if (upper >= range * 0.6) { pa -= 0.4; lines.add("Long upper wick on the last candle (sellers pushed back)") }
        }
        val hh = c.takeLast(8).maxOf { it.high } > c.subList(n - 16, n - 8).maxOf { it.high }
        val hl = c.takeLast(8).minOf { it.low } > c.subList(n - 16, n - 8).minOf { it.low }
        if (hh && hl) { pa += 0.5; lines.add("Higher highs and higher lows") } else if (!hh && !hl) { pa -= 0.5; lines.add("Lower highs and lower lows") }
        pa = pa.coerceIn(-1.0, 1.0)
        trend = trend.coerceIn(-1.0, 1.0)

        val total = 0.4 * trend + 0.3 * osc + 0.3 * pa
        val dirs = listOf(trend, osc, pa).map { if (it > 0.15) 1 else if (it < -0.15) -1 else 0 }
        val dir = if (total >= 0.25) 1 else if (total <= -0.25) -1 else 0
        val agree = if (dir == 0) 0 else dirs.count { it == dir }
        val v = if (dir == 0 || agree < 2) QxVerdict.WAIT else if (dir > 0) QxVerdict.UP else QxVerdict.DOWN
        if (atr > 0 && abs(cl[n - 1] - cl[n - 4]) > 4 * atr) warn.add("The last 3 candles moved a lot. A late entry may be chasing.")
        warn.add("Light reading from $n visible candles on a $candleLabel chart. It is the weakest kind of signal here.")
        return ScreenReading(v, n, lines, warn)
    }
}
