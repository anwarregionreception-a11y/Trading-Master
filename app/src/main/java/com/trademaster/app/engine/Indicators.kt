package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
)

/** All indicators work on plain arrays. NaN means "not available yet". */
object Ind {
    fun nan(n: Int) = DoubleArray(n) { Double.NaN }

    fun sma(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        for (i in p - 1 until x.size) {
            var s = 0.0
            var ok = true
            for (j in i - p + 1..i) {
                if (x[j].isNaN()) { ok = false; break }
                s += x[j]
            }
            if (ok) r[i] = s / p
        }
        return r
    }

    fun ema(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        val k = 2.0 / (p + 1)
        var prev = Double.NaN
        for (i in x.indices) {
            if (x[i].isNaN()) continue
            prev = if (prev.isNaN()) x[i] else x[i] * k + prev * (1 - k)
            r[i] = prev
        }
        return r
    }

    fun sub(a: DoubleArray, b: DoubleArray) = DoubleArray(a.size) { a[it] - b[it] }

    fun highest(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        for (i in p - 1 until x.size) {
            var m = Double.NEGATIVE_INFINITY
            for (j in i - p + 1..i) m = max(m, x[j])
            r[i] = m
        }
        return r
    }

    fun lowest(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        for (i in p - 1 until x.size) {
            var m = Double.POSITIVE_INFINITY
            for (j in i - p + 1..i) m = min(m, x[j])
            r[i] = m
        }
        return r
    }

    fun rsi(c: DoubleArray, p: Int): DoubleArray {
        val r = nan(c.size)
        if (c.size <= p) return r
        var g = 0.0
        var l = 0.0
        for (i in 1..p) {
            val d = c[i] - c[i - 1]
            if (d >= 0) g += d else l -= d
        }
        var ag = g / p
        var al = l / p
        r[p] = if (al == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + ag / al)
        for (i in p + 1 until c.size) {
            val d = c[i] - c[i - 1]
            ag = (ag * (p - 1) + max(d, 0.0)) / p
            al = (al * (p - 1) + max(-d, 0.0)) / p
            r[i] = if (al == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + ag / al)
        }
        return r
    }

    fun trueRange(h: DoubleArray, l: DoubleArray, c: DoubleArray): DoubleArray {
        val r = DoubleArray(c.size)
        for (i in c.indices) {
            r[i] = if (i == 0) h[i] - l[i]
            else max(h[i] - l[i], max(abs(h[i] - c[i - 1]), abs(l[i] - c[i - 1])))
        }
        return r
    }

    /** Wilder smoothing (RMA). */
    fun rma(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        if (x.size < p) return r
        var s = 0.0
        for (i in 0 until p) s += x[i]
        var prev = s / p
        r[p - 1] = prev
        for (i in p until x.size) {
            prev = (prev * (p - 1) + x[i]) / p
            r[i] = prev
        }
        return r
    }

    fun atr(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 14) = rma(trueRange(h, l, c), p)

    fun stdev(x: DoubleArray, p: Int): DoubleArray {
        val m = sma(x, p)
        val r = nan(x.size)
        for (i in p - 1 until x.size) {
            if (m[i].isNaN()) continue
            var s = 0.0
            for (j in i - p + 1..i) s += (x[j] - m[i]) * (x[j] - m[i])
            r[i] = sqrt(s / p)
        }
        return r
    }

    /** Raw stochastic %K of a series (close, high, low). */
    fun stochK(c: DoubleArray, h: DoubleArray, l: DoubleArray, p: Int): DoubleArray {
        val hh = highest(h, p)
        val ll = lowest(l, p)
        val r = nan(c.size)
        for (i in c.indices) {
            if (hh[i].isNaN()) continue
            val range = hh[i] - ll[i]
            r[i] = if (range == 0.0) 50.0 else (c[i] - ll[i]) / range * 100.0
        }
        return r
    }

    class Adx(val plusDi: DoubleArray, val minusDi: DoubleArray, val adx: DoubleArray)

    fun adx(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 14): Adx {
        val n = c.size
        val plusDm = DoubleArray(n)
        val minusDm = DoubleArray(n)
        for (i in 1 until n) {
            val up = h[i] - h[i - 1]
            val down = l[i - 1] - l[i]
            plusDm[i] = if (up > down && up > 0) up else 0.0
            minusDm[i] = if (down > up && down > 0) down else 0.0
        }
        val tr = rma(trueRange(h, l, c), p)
        val pdm = rma(plusDm, p)
        val mdm = rma(minusDm, p)
        val pdi = nan(n)
        val mdi = nan(n)
        val dx = nan(n)
        for (i in 0 until n) {
            if (tr[i].isNaN() || tr[i] == 0.0) continue
            pdi[i] = 100.0 * pdm[i] / tr[i]
            mdi[i] = 100.0 * mdm[i] / tr[i]
            val s = pdi[i] + mdi[i]
            dx[i] = if (s == 0.0) 0.0 else 100.0 * abs(pdi[i] - mdi[i]) / s
        }
        // smooth DX where it exists
        val adx = nan(n)
        var first = -1
        for (i in 0 until n) if (!dx[i].isNaN()) { first = i; break }
        if (first >= 0 && first + p <= n) {
            var s = 0.0
            for (i in first until first + p) s += dx[i]
            var prev = s / p
            adx[first + p - 1] = prev
            for (i in first + p until n) {
                prev = (prev * (p - 1) + dx[i]) / p
                adx[i] = prev
            }
        }
        return Adx(pdi, mdi, adx)
    }

    class Supertrend(val line: DoubleArray, val up: BooleanArray)

    fun supertrend(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 10, mult: Double = 3.0): Supertrend {
        val n = c.size
        val atr = atr(h, l, c, p)
        val line = nan(n)
        val up = BooleanArray(n)
        var finalUpper = Double.NaN
        var finalLower = Double.NaN
        var trendUp = true
        for (i in 0 until n) {
            if (atr[i].isNaN()) continue
            val mid = (h[i] + l[i]) / 2.0
            val basicUpper = mid + mult * atr[i]
            val basicLower = mid - mult * atr[i]
            if (finalUpper.isNaN()) {
                finalUpper = basicUpper
                finalLower = basicLower
            } else {
                finalUpper = if (basicUpper < finalUpper || c[i - 1] > finalUpper) basicUpper else finalUpper
                finalLower = if (basicLower > finalLower || c[i - 1] < finalLower) basicLower else finalLower
                if (trendUp && c[i] < finalLower) trendUp = false
                else if (!trendUp && c[i] > finalUpper) trendUp = true
            }
            up[i] = trendUp
            line[i] = if (trendUp) finalLower else finalUpper
        }
        return Supertrend(line, up)
    }

    class Psar(val sar: DoubleArray, val up: BooleanArray)

    fun psar(h: DoubleArray, l: DoubleArray, step: Double = 0.02, maxStep: Double = 0.2): Psar {
        val n = h.size
        val sar = nan(n)
        val up = BooleanArray(n)
        if (n < 3) return Psar(sar, up)
        var uptrend = h[1] + l[1] >= h[0] + l[0]
        var ep = if (uptrend) h[0] else l[0]
        var s = if (uptrend) l[0] else h[0]
        var af = step
        for (i in 1 until n) {
            s += af * (ep - s)
            if (uptrend) {
                s = min(s, min(l[i - 1], if (i >= 2) l[i - 2] else l[i - 1]))
                if (l[i] < s) {
                    uptrend = false
                    s = ep
                    ep = l[i]
                    af = step
                } else if (h[i] > ep) {
                    ep = h[i]
                    af = min(af + step, maxStep)
                }
            } else {
                s = max(s, max(h[i - 1], if (i >= 2) h[i - 2] else h[i - 1]))
                if (h[i] > s) {
                    uptrend = true
                    s = ep
                    ep = h[i]
                    af = step
                } else if (l[i] < ep) {
                    ep = l[i]
                    af = min(af + step, maxStep)
                }
            }
            sar[i] = s
            up[i] = uptrend
        }
        return Psar(sar, up)
    }

    fun cci(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 20): DoubleArray {
        val tp = DoubleArray(c.size) { (h[it] + l[it] + c[it]) / 3.0 }
        val m = sma(tp, p)
        val r = nan(c.size)
        for (i in p - 1 until c.size) {
            if (m[i].isNaN()) continue
            var dev = 0.0
            for (j in i - p + 1..i) dev += abs(tp[j] - m[i])
            dev /= p
            r[i] = if (dev == 0.0) 0.0 else (tp[i] - m[i]) / (0.015 * dev)
        }
        return r
    }

    fun williamsR(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 14): DoubleArray {
        val k = stochK(c, h, l, p)
        return DoubleArray(c.size) { if (k[it].isNaN()) Double.NaN else k[it] - 100.0 }
    }

    fun mfi(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray, p: Int = 14): DoubleArray {
        val n = c.size
        val tp = DoubleArray(n) { (h[it] + l[it] + c[it]) / 3.0 }
        val r = nan(n)
        for (i in p until n) {
            var pos = 0.0
            var neg = 0.0
            for (j in i - p + 1..i) {
                val flow = tp[j] * v[j]
                if (tp[j] > tp[j - 1]) pos += flow else if (tp[j] < tp[j - 1]) neg += flow
            }
            r[i] = if (neg == 0.0) 100.0 else 100.0 - 100.0 / (1.0 + pos / neg)
        }
        return r
    }

    fun rollingVwap(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray, p: Int): DoubleArray {
        val n = c.size
        val r = nan(n)
        for (i in p - 1 until n) {
            var pv = 0.0
            var vv = 0.0
            for (j in i - p + 1..i) {
                pv += (h[j] + l[j] + c[j]) / 3.0 * v[j]
                vv += v[j]
            }
            if (vv > 0) r[i] = pv / vv
        }
        return r
    }

    /** Is there a swing high at index i (higher than `lb` candles on both sides)? */
    fun isSwingHigh(h: DoubleArray, i: Int, lb: Int): Boolean {
        if (i - lb < 0 || i + lb >= h.size) return false
        for (j in i - lb..i + lb) if (j != i && h[j] >= h[i]) return false
        return true
    }

    fun isSwingLow(l: DoubleArray, i: Int, lb: Int): Boolean {
        if (i - lb < 0 || i + lb >= l.size) return false
        for (j in i - lb..i + lb) if (j != i && l[j] <= l[i]) return false
        return true
    }
}
