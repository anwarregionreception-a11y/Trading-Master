package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** More indicators for the extra strategies. NaN means "not available yet". */
object Ind2 {
    private fun nan(n: Int) = Ind.nan(n)

    fun wma(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        val den = p * (p + 1) / 2.0
        for (i in p - 1 until x.size) {
            var s = 0.0
            var ok = true
            for (j in 0 until p) {
                val v = x[i - p + 1 + j]
                if (v.isNaN()) { ok = false; break }
                s += v * (j + 1)
            }
            if (ok) r[i] = s / den
        }
        return r
    }

    fun hma(x: DoubleArray, p: Int): DoubleArray {
        val a = wma(x, max(1, p / 2))
        val b = wma(x, p)
        val d = DoubleArray(x.size) { 2 * a[it] - b[it] }
        return wma(d, max(1, sqrt(p.toDouble()).toInt()))
    }

    fun dema(x: DoubleArray, p: Int): DoubleArray {
        val e1 = Ind.ema(x, p)
        val e2 = Ind.ema(e1, p)
        return DoubleArray(x.size) { 2 * e1[it] - e2[it] }
    }

    fun tema(x: DoubleArray, p: Int): DoubleArray {
        val e1 = Ind.ema(x, p)
        val e2 = Ind.ema(e1, p)
        val e3 = Ind.ema(e2, p)
        return DoubleArray(x.size) { 3 * e1[it] - 3 * e2[it] + e3[it] }
    }

    fun roc(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        for (i in p until x.size) if (x[i - p] != 0.0) r[i] = (x[i] - x[i - p]) / x[i - p] * 100.0
        return r
    }

    fun momentum(x: DoubleArray, p: Int): DoubleArray {
        val r = nan(x.size)
        for (i in p until x.size) r[i] = x[i] - x[i - p]
        return r
    }

    fun trix(x: DoubleArray, p: Int): DoubleArray {
        val e3 = Ind.ema(Ind.ema(Ind.ema(x, p), p), p)
        val r = nan(x.size)
        for (i in 1 until x.size) if (e3[i - 1] != 0.0) r[i] = (e3[i] - e3[i - 1]) / e3[i - 1] * 100.0
        return r
    }

    class Aroon(val up: DoubleArray, val down: DoubleArray)

    fun aroon(h: DoubleArray, l: DoubleArray, p: Int): Aroon {
        val n = h.size
        val up = nan(n)
        val dn = nan(n)
        for (i in p until n) {
            var hiIdx = i - p
            var loIdx = i - p
            for (j in i - p..i) {
                if (h[j] >= h[hiIdx]) hiIdx = j
                if (l[j] <= l[loIdx]) loIdx = j
            }
            up[i] = 100.0 * (p - (i - hiIdx)) / p
            dn[i] = 100.0 * (p - (i - loIdx)) / p
        }
        return Aroon(up, dn)
    }

    class Vortex(val plus: DoubleArray, val minus: DoubleArray)

    fun vortex(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int): Vortex {
        val n = c.size
        val plus = nan(n)
        val minus = nan(n)
        val tr = Ind.trueRange(h, l, c)
        for (i in p until n) {
            var vp = 0.0
            var vm = 0.0
            var t = 0.0
            for (j in i - p + 1..i) {
                vp += abs(h[j] - l[j - 1])
                vm += abs(l[j] - h[j - 1])
                t += tr[j]
            }
            if (t > 0) { plus[i] = vp / t; minus[i] = vm / t }
        }
        return Vortex(plus, minus)
    }

    fun obv(c: DoubleArray, v: DoubleArray): DoubleArray {
        val r = DoubleArray(c.size)
        for (i in 1 until c.size) r[i] = r[i - 1] + if (c[i] > c[i - 1]) v[i] else if (c[i] < c[i - 1]) -v[i] else 0.0
        return r
    }

    fun cmf(h: DoubleArray, l: DoubleArray, c: DoubleArray, v: DoubleArray, p: Int): DoubleArray {
        val n = c.size
        val mfv = DoubleArray(n) { if (h[it] == l[it]) 0.0 else ((c[it] - l[it]) - (h[it] - c[it])) / (h[it] - l[it]) * v[it] }
        val r = nan(n)
        for (i in p - 1 until n) {
            var a = 0.0
            var b = 0.0
            for (j in i - p + 1..i) { a += mfv[j]; b += v[j] }
            if (b > 0) r[i] = a / b
        }
        return r
    }

    fun forceIndex(c: DoubleArray, v: DoubleArray, p: Int): DoubleArray {
        val raw = DoubleArray(c.size) { if (it == 0) 0.0 else (c[it] - c[it - 1]) * v[it] }
        return Ind.ema(raw, p)
    }

    fun ultimate(h: DoubleArray, l: DoubleArray, c: DoubleArray): DoubleArray {
        val n = c.size
        val bp = DoubleArray(n)
        val tr = DoubleArray(n)
        for (i in 1 until n) {
            val lo = min(l[i], c[i - 1])
            val hi = max(h[i], c[i - 1])
            bp[i] = c[i] - lo
            tr[i] = hi - lo
        }
        fun avg(i: Int, p: Int): Double {
            var a = 0.0
            var b = 0.0
            for (j in i - p + 1..i) { a += bp[j]; b += tr[j] }
            return if (b == 0.0) 0.0 else a / b
        }
        val r = nan(n)
        for (i in 28 until n) r[i] = 100.0 * (4 * avg(i, 7) + 2 * avg(i, 14) + avg(i, 28)) / 7.0
        return r
    }

    fun zscore(x: DoubleArray, p: Int): DoubleArray {
        val m = Ind.sma(x, p)
        val sd = Ind.stdev(x, p)
        return DoubleArray(x.size) { if (m[it].isNaN() || sd[it] == 0.0) Double.NaN else (x[it] - m[it]) / sd[it] }
    }

    class Chandelier(val longStop: DoubleArray, val shortStop: DoubleArray, val up: BooleanArray)

    fun chandelier(h: DoubleArray, l: DoubleArray, c: DoubleArray, p: Int = 22, mult: Double = 3.0): Chandelier {
        val n = c.size
        val atr = Ind.atr(h, l, c, p)
        val hh = Ind.highest(h, p)
        val ll = Ind.lowest(l, p)
        val ls = nan(n)
        val ss = nan(n)
        val up = BooleanArray(n)
        var dir = true
        for (i in 0 until n) {
            if (atr[i].isNaN()) continue
            ls[i] = hh[i] - mult * atr[i]
            ss[i] = ll[i] + mult * atr[i]
            if (i > 0 && !ss[i - 1].isNaN()) {
                if (c[i] > ss[i - 1]) dir = true else if (c[i] < ls[i - 1]) dir = false
            }
            up[i] = dir
        }
        return Chandelier(ls, ss, up)
    }

    fun bandwidth(c: DoubleArray, p: Int = 20, mult: Double = 2.0): DoubleArray {
        val m = Ind.sma(c, p)
        val sd = Ind.stdev(c, p)
        return DoubleArray(c.size) { if (m[it].isNaN() || m[it] == 0.0) Double.NaN else 2 * mult * sd[it] / m[it] }
    }
}
