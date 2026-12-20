package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PStatus { FORMING, CONFIRMED }

/**
 * A chart pattern found by fixed geometric rules (see each detector). [dir] is +1 / -1 for a bullish / bearish
 * breakout, 0 while it is still undecided. [level] is the neckline or the boundary the price must break.
 */
class ChartPattern(val name: String, val dir: Int, val status: PStatus, val startIdx: Int, val endIdx: Int, val level: Double, val target: Double, val rule: String)

class Pivot(val i: Int, val price: Double, val high: Boolean)

/** Line through points, price = a + b * index. */
class Line(val a: Double, val b: Double, val maxResidual: Double) { fun at(i: Int) = a + b * i }

object ChartPatterns {
    const val MAX_AGE = 12  // a confirmed pattern is shown only if it was confirmed within this many candles

    private fun mirror(c: List<Candle>) = c.map { Candle(it.time, -it.open, -it.low, -it.high, -it.close, it.volume) }

    fun atr(c: List<Candle>): Double {
        val n = c.size
        val h = DoubleArray(n) { c[it].high }; val l = DoubleArray(n) { c[it].low }; val cl = DoubleArray(n) { c[it].close }
        return Ind.atr(h, l, cl, 14)[n - 1]
    }

    /** Swing points that moved at least one ATR from the previous one. A pivot needs [lb] candles after it, so none is ever "future". */
    fun pivots(c: List<Candle>, atr: Double, lb: Int = 4): List<Pivot> {
        val raw = ArrayList<Pivot>()
        for (i in lb until c.size - lb) {
            var hi = true; var lo = true
            for (j in i - lb..i + lb) {
                if (j == i) continue
                if (c[j].high >= c[i].high) hi = false
                if (c[j].low <= c[i].low) lo = false
            }
            if (hi) raw.add(Pivot(i, c[i].high, true))
            if (lo) raw.add(Pivot(i, c[i].low, false))
        }
        val out = ArrayList<Pivot>()
        for (p in raw.sortedBy { it.i }) {
            val last = out.lastOrNull()
            if (last == null) { out.add(p); continue }
            if (last.high == p.high) {
                if ((p.high && p.price > last.price) || (!p.high && p.price < last.price)) out[out.size - 1] = p
            } else if (abs(p.price - last.price) >= atr) out.add(p)
        }
        return out
    }

    fun fit(pts: List<Pivot>): Line {
        val n = pts.size
        val mx = pts.sumOf { it.i.toDouble() } / n; val my = pts.sumOf { it.price } / n
        var sxx = 0.0; var sxy = 0.0
        for (p in pts) { sxx += (p.i - mx) * (p.i - mx); sxy += (p.i - mx) * (p.price - my) }
        val b = if (sxx == 0.0) 0.0 else sxy / sxx
        val a = my - b * mx
        return Line(a, b, pts.maxOf { abs(it.price - (a + b * it.i)) })
    }

    /** Detects everything on closed candles. Bearish-shaped patterns are found on the real and on the mirrored chart, which gives their bullish twins. */
    fun detect(c: List<Candle>): List<ChartPattern> {
        if (c.size < 120) return emptyList()
        val out = ArrayList<ChartPattern>()
        val m = mirror(c)
        for ((chart, mir) in listOf(c to false, m to true)) {
            val atr = atr(chart)
            if (atr.isNaN() || atr <= 0) continue
            val pv = pivots(chart, atr)
            fun add(p: ChartPattern?) { if (p != null) out.add(if (mir) ChartPattern(p.name, -p.dir, p.status, p.startIdx, p.endIdx, -p.level, -p.target, p.rule) else p) }
            add(doubleTop(chart, pv, atr, if (mir) "Double Bottom" else "Double Top"))
            add(tripleTop(chart, pv, atr, if (mir) "Triple Bottom" else "Triple Top"))
            add(headShoulders(chart, pv, atr, if (mir) "Inverse Head and Shoulders" else "Head and Shoulders"))
            add(trendlinePattern(chart, pv, atr, "bearish-triangle", if (mir) "Ascending Triangle" else "Descending Triangle"))
            add(trendlinePattern(chart, pv, atr, "bearish-wedge", if (mir) "Falling Wedge" else "Rising Wedge"))
            add(bullFlag(chart, pv, atr, if (mir) "Bear Flag" else "Bull Flag"))
            if (!mir) {
                add(trendlinePattern(chart, pv, atr, "symmetrical", "Symmetrical Triangle"))
                add(trendlinePattern(chart, pv, atr, "rectangle", "Rectangle"))
                add(trendlinePattern(chart, pv, atr, "channel", "Channel"))
                add(roundingBottom(chart, atr))
                add(cupAndHandle(chart, atr))
            }
        }
        return out.distinctBy { it.name }
    }

    private fun firstBreakIdx(c: List<Candle>, from: Int, below: Boolean, level: Double, margin: Double): Int {
        for (j in from until c.size) if (if (below) c[j].close < level - margin else c[j].close > level + margin) return j
        return -1
    }

    // ---- double top: two equal highs with a trough between; confirmed by a close below the trough ----
    private fun doubleTop(c: List<Candle>, pv: List<Pivot>, atr: Double, name: String): ChartPattern? {
        val n = c.size
        for (k in pv.size - 3 downTo maxOf(0, pv.size - 5)) {
            val a = pv[k]; val t = pv[k + 1]; val b = pv[k + 2]
            if (!a.high || t.high || !b.high) continue
            if (abs(a.price - b.price) > atr) continue
            val depth = min(a.price, b.price) - t.price
            if (depth < 2 * atr || b.i - a.i < 8 || b.i < n - 70) continue
            val top = max(a.price, b.price)
            val j = firstBreakIdx(c, b.i + 1, true, t.price, 0.1 * atr)
            if ((j < 0 && c.last().close > top + 0.1 * atr) || (j >= 0 && c.subList(j, n).any { it.close > top + atr })) return null
            val status = if (j >= 0) PStatus.CONFIRMED else PStatus.FORMING
            if (status == PStatus.CONFIRMED && n - 1 - j > MAX_AGE) return null
            return ChartPattern(name, if (status == PStatus.CONFIRMED) -1 else 0, status, a.i, b.i, t.price, t.price - depth,
                "two highs within 1 ATR, trough at least 2 ATR below, break of the trough by a close")
        }
        return null
    }

    private fun tripleTop(c: List<Candle>, pv: List<Pivot>, atr: Double, name: String): ChartPattern? {
        val n = c.size
        for (k in pv.size - 5 downTo maxOf(0, pv.size - 7)) {
            val h1 = pv[k]; val l1 = pv[k + 1]; val h2 = pv[k + 2]; val l2 = pv[k + 3]; val h3 = pv[k + 4]
            if (!h1.high || l1.high || !h2.high || l2.high || !h3.high) continue
            val hs = listOf(h1.price, h2.price, h3.price)
            if (hs.max() - hs.min() > 1.2 * atr) continue
            val floor = min(l1.price, l2.price)
            if (hs.min() - floor < 2 * atr || h3.i < n - 90) continue
            val j = firstBreakIdx(c, h3.i + 1, true, floor, 0.1 * atr)
            if (j < 0 && c.last().close > hs.max() + 0.1 * atr) return null
            val status = if (j >= 0) PStatus.CONFIRMED else PStatus.FORMING
            if (status == PStatus.CONFIRMED && n - 1 - j > MAX_AGE) return null
            return ChartPattern(name, if (status == PStatus.CONFIRMED) -1 else 0, status, h1.i, h3.i, floor, floor - (hs.average() - floor),
                "three highs within 1.2 ATR, two troughs, break of the lower trough")
        }
        return null
    }

    // ---- head and shoulders: head above both shoulders, shoulders level, neckline through the two troughs ----
    private fun headShoulders(c: List<Candle>, pv: List<Pivot>, atr: Double, name: String): ChartPattern? {
        val n = c.size
        for (k in pv.size - 5 downTo maxOf(0, pv.size - 7)) {
            val ls = pv[k]; val t1 = pv[k + 1]; val hd = pv[k + 2]; val t2 = pv[k + 3]; val rs = pv[k + 4]
            if (!ls.high || t1.high || !hd.high || t2.high || !rs.high) continue
            if (hd.price - max(ls.price, rs.price) < 0.8 * atr) continue
            if (abs(ls.price - rs.price) > 1.5 * atr) continue
            if (hd.price - min(t1.price, t2.price) < 2 * atr || rs.i < n - 90) continue
            val nb = (t2.price - t1.price) / (t2.i - t1.i)
            val neck = Line(t1.price - nb * t1.i, nb, 0.0)
            var j = -1
            for (x in rs.i + 1 until n) if (c[x].close < neck.at(x) - 0.1 * atr) { j = x; break }
            if (j < 0 && c.last().close > hd.price) return null
            val status = if (j >= 0) PStatus.CONFIRMED else PStatus.FORMING
            if (status == PStatus.CONFIRMED && n - 1 - j > MAX_AGE) return null
            val height = hd.price - neck.at(hd.i)
            return ChartPattern(name, if (status == PStatus.CONFIRMED) -1 else 0, status, ls.i, rs.i, neck.at(n - 1), neck.at(n - 1) - height,
                "head at least 0.8 ATR above level shoulders, neckline through the 2 troughs, close below the neckline")
        }
        return null
    }

    // ---- trend-line patterns: lines through recent highs and recent lows ----
    private fun trendlinePattern(c: List<Candle>, pv: List<Pivot>, atr: Double, kind: String, name: String): ChartPattern? {
        val n = c.size
        val recent = pv.filter { it.i >= n - 100 }
        val highs = recent.filter { it.high }.takeLast(3)
        val lows = recent.filter { !it.high }.takeLast(3)
        if (highs.size < 2 || lows.size < 2) return null
        val first = min(highs.first().i, lows.first().i); val last = max(highs.last().i, lows.last().i)
        val span = last - first
        if (span < 20 || last < n - 25) return null
        val up = fit(highs); val lo = fit(lows)
        if (up.maxResidual > 0.6 * atr || lo.maxResidual > 0.6 * atr) return null
        val dH = up.b * span / atr; val dL = lo.b * span / atr          // drift over the pattern in ATR units
        val flatH = abs(dH) <= 1.0; val flatL = abs(dL) <= 1.0
        val width0 = up.at(first) - lo.at(first); val width1 = up.at(n - 1) - lo.at(n - 1)
        if (width1 <= 0) return null
        val converge = width1 < 0.75 * width0
        val upNow = up.at(n - 1); val loNow = lo.at(n - 1)
        val close = c.last().close
        val brokeDown = close < loNow - 0.1 * atr; val brokeUp = close > upNow + 0.1 * atr
        fun result(dir: Int, bias: Int, rule: String): ChartPattern? {
            // bias: expected break direction for directional patterns (0 = either); a break the other way means the pattern failed
            if (bias != 0 && ((bias == -1 && brokeUp) || (bias == 1 && brokeDown))) return null
            val confirmed = if (bias == 0) (brokeUp || brokeDown) else (if (bias == -1) brokeDown else brokeUp)
            val d = if (!confirmed) 0 else if (brokeUp) 1 else -1
            val h = width0
            return ChartPattern(name, d, if (confirmed) PStatus.CONFIRMED else PStatus.FORMING, first, last, if (d >= 0) upNow else loNow,
                if (d == 1) upNow + h else if (d == -1) loNow - h else Double.NaN, rule)
        }
        return when (kind) {
            "bearish-triangle" -> if (flatL && dH <= -1.5 && converge) result(-1, -1, "flat lows, highs falling at least 1.5 ATR, lines converging") else null
            "bearish-wedge" -> if (dH >= 1.5 && dL >= 1.5 && converge && dL > dH) result(-1, -1, "highs and lows both rising at least 1.5 ATR and converging") else null
            "symmetrical" -> if (dH <= -1.5 && dL >= 1.5 && converge) result(0, 0, "highs falling and lows rising, lines converging") else null
            "rectangle" -> if (flatH && flatL && width1 >= 2 * atr) result(0, 0, "flat highs and flat lows at least 2 ATR apart") else null
            "channel" -> if (abs(dH) >= 1.5 && dH * dL > 0 && abs(dH - dL) <= 1.0 && !converge) result(0, 0, "highs and lows sloping the same way, parallel within 1 ATR") else null
            else -> null
        }
    }

    // ---- bull flag: sharp rise (pole) then a small, falling pause that gives back at most half ----
    private fun bullFlag(c: List<Candle>, pv: List<Pivot>, atr: Double, name: String): ChartPattern? {
        val n = c.size
        val top = pv.lastOrNull { it.high && it.i in n - 40..n - 6 } ?: return null
        var poleStart = top.i
        var low = c[top.i].low
        for (j in top.i - 1 downTo max(0, top.i - 12)) if (c[j].low < low) { low = c[j].low; poleStart = j }
        val pole = top.price - low
        if (pole < 4 * atr) return null
        // the pause is everything after the top until a close breaks above its own high
        var brk = -1
        for (j in top.i + 4 until n) {
            val pauseHigh = c.subList(top.i + 1, j).maxOf { it.high }
            if (c[j].close > pauseHigh + 0.1 * atr) { brk = j; break }
        }
        val flat = c.subList(top.i + 1, if (brk >= 0) brk else n)
        if (flat.size < 4 || flat.size > 30) return null
        val flagLow = flat.minOf { it.low }
        val flagHigh = flat.maxOf { it.high }
        if (top.price - flagLow > 0.5 * pole || flagHigh > top.price + 0.3 * atr) return null
        val half = flat.size / 2
        if (flat.drop(half).maxOf { it.high } >= flat.take(half).maxOf { it.high }) return null
        val status = if (brk >= 0) PStatus.CONFIRMED else PStatus.FORMING
        if (status == PStatus.CONFIRMED && n - 1 - brk > MAX_AGE) return null
        return ChartPattern(name, if (status == PStatus.CONFIRMED) 1 else 0, status, poleStart, n - 1, flagHigh, flagHigh + pole,
            "pole of at least 4 ATR, pause gives back at most 50% and drifts down, close above the pause high")
    }

    /** Least squares parabola on x in 0..1. Returns a, b, c and R squared. */
    fun quad(y: DoubleArray): DoubleArray {
        val n = y.size
        var s0 = n.toDouble(); var s1 = 0.0; var s2 = 0.0; var s3 = 0.0; var s4 = 0.0; var t0 = 0.0; var t1 = 0.0; var t2 = 0.0
        for (i in 0 until n) { val x = i / (n - 1.0); s1 += x; s2 += x * x; s3 += x * x * x; s4 += x * x * x * x; t0 += y[i]; t1 += y[i] * x; t2 += y[i] * x * x }
        val m = arrayOf(doubleArrayOf(s4, s3, s2, t2), doubleArrayOf(s3, s2, s1, t1), doubleArrayOf(s2, s1, s0, t0))
        for (col in 0 until 3) {
            var p = col
            for (r in col + 1 until 3) if (abs(m[r][col]) > abs(m[p][col])) p = r
            val tmp = m[col]; m[col] = m[p]; m[p] = tmp
            if (abs(m[col][col]) < 1e-12) return doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            for (r in 0 until 3) if (r != col) { val f = m[r][col] / m[col][col]; for (k in col until 4) m[r][k] -= f * m[col][k] }
        }
        val a = m[0][3] / m[0][0]; val b = m[1][3] / m[1][1]; val cc = m[2][3] / m[2][2]
        val mean = y.average()
        var ssTot = 0.0; var ssRes = 0.0
        for (i in 0 until n) { val x = i / (n - 1.0); val f = a * x * x + b * x + cc; ssRes += (y[i] - f) * (y[i] - f); ssTot += (y[i] - mean) * (y[i] - mean) }
        return doubleArrayOf(a, b, cc, if (ssTot > 0) 1 - ssRes / ssTot else 0.0)
    }

    private class Cup(val rimLeft: Double, val rimRight: Double, val depth: Double)

    private fun cup(c: List<Candle>, end: Int, len: Int, atr: Double): Cup? {
        if (end - len + 1 < 0) return null
        val y = DoubleArray(len) { c[end - len + 1 + it].close }
        val q = quad(y)
        if (q[0] <= 0 || q[3] < 0.85) return null
        val xv = -q[1] / (2 * q[0])
        if (xv < 0.3 || xv > 0.7) return null
        val low = y.min()
        val rimL = y.take(len / 6).average(); val rimR = y.takeLast(len / 6).average()
        val depth = (rimL + rimR) / 2 - low
        if (depth < 3 * atr || abs(rimL - rimR) > 0.4 * depth) return null
        return Cup(rimL, rimR, depth)
    }

    private fun roundingBottom(c: List<Candle>, atr: Double): ChartPattern? {
        val n = c.size
        val cp = cup(c, n - 1, 60, atr) ?: return null
        val confirmed = c.last().close >= cp.rimLeft
        return ChartPattern("Rounding Bottom", if (confirmed) 1 else 0, if (confirmed) PStatus.CONFIRMED else PStatus.FORMING, n - 60, n - 1, cp.rimLeft, cp.rimLeft + cp.depth,
            "60 closes fit a parabola with R squared 0.85+, low near the middle, rims level, depth at least 3 ATR")
    }

    private fun cupAndHandle(c: List<Candle>, atr: Double): ChartPattern? {
        val n = c.size
        for (h in 5..15) {
            val end = n - 1 - h
            val cp = cup(c, end, 60, atr) ?: continue
            val handle = c.subList(end + 1, n)
            val rim = max(cp.rimLeft, cp.rimRight)
            val hLow = handle.minOf { it.low }
            if ((rim - hLow) > 0.4 * cp.depth || handle.maxOf { it.high } > rim + 0.5 * atr + cp.depth * 0.1) continue
            val brk = handle.indexOfFirst { it.close > rim + 0.1 * atr }
            val status = if (brk >= 0) PStatus.CONFIRMED else PStatus.FORMING
            if (status == PStatus.CONFIRMED && handle.size - 1 - brk > MAX_AGE) continue
            return ChartPattern("Cup and Handle", if (status == PStatus.CONFIRMED) 1 else 0, status, end - 59, n - 1, rim, rim + cp.depth,
                "cup fits a parabola (R squared 0.85+), handle gives back at most 40% of the cup depth, close above the rim")
        }
        return null
    }
}
