package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Bias(val label: String) {
    BULLISH("BULLISH BIAS"), BEARISH("BEARISH BIAS"), NEUTRAL("NEUTRAL"), INSUFFICIENT("INSUFFICIENT DATA")
}

/** One line of the indicator panel. [state]: +1 bullish, -1 bearish, 0 neutral/none. */
class Reading(val name: String, val value: String, val state: Int, val note: String)

class Pattern(val name: String, val dir: Int, val confirmed: Boolean, val barsAgo: Int)

class TfAnalysis(
    val interval: String,
    val bias: Bias,
    val score: Int,
    val maxScore: Int,
    /** "LOW", "MEDIUM" or "HIGH". This is how many independent signs agree. It is NOT a probability. */
    val evidence: String,
    val price: Double,
    val candleTime: Long,
    val readings: List<Reading>,
    val patterns: List<Pattern>,
    val conflicts: List<String>,
    val reasons: List<String>,
    val support: Double,
    val resistance: Double,
    val highVolatility: Boolean,
    val quality: String,
    val dataOk: Boolean,
    /** +1 / -1 / 0: price against EMA50 and SMA200. Used to compare short charts with the 1h trend. */
    val trend: Int,
    val atr: Double = Double.NaN,
)

/**
 * Rule-based reading of the market from REAL closed candles only.
 * It never produces a probability: no accuracy has been measured, so none is shown.
 */
object Analyzer {
    const val MIN_CANDLES = 210
    private val intervalMs = mapOf("1m" to 60_000L, "5m" to 300_000L, "15m" to 900_000L, "1h" to 3_600_000L)

    private fun f(v: Double) = if (v.isNaN()) "-" else com.trademaster.app.data.fmtPrice(v)
    private fun p1(v: Double) = if (v.isNaN()) "-" else String.format(java.util.Locale.US, "%.1f", v)

    /** [raw] includes the candle that is still forming; it is dropped here. */
    fun analyze(interval: String, raw: List<Candle>, now: Long = System.currentTimeMillis()): TfAnalysis {
        val c = if (raw.size > 1) raw.dropLast(1) else raw
        val step = intervalMs[interval] ?: 60_000L
        // data checks
        var gaps = 0
        for (i in max(1, c.size - 200) until c.size) if (c[i].time - c[i - 1].time != step) gaps++
        val stale = c.isNotEmpty() && now - c.last().time > step * 3
        val quality = when {
            c.size < MIN_CANDLES -> "Not enough candles (${c.size} of $MIN_CANDLES needed)"
            gaps > 3 -> "$gaps missing candles in the last 200"
            stale -> "Data looks old (last candle is more than 3 candles behind)"
            gaps > 0 -> "OK, $gaps small gap(s)"
            else -> "Good: complete, up to date"
        }
        val ok = c.size >= MIN_CANDLES && gaps <= 3 && !stale
        if (!ok) {
            return TfAnalysis(interval, Bias.INSUFFICIENT, 0, 0, "LOW", c.lastOrNull()?.close ?: Double.NaN, c.lastOrNull()?.time ?: 0L,
                emptyList(), emptyList(), listOf("No assessment is made when data is incomplete or old."), emptyList(), Double.NaN, Double.NaN, false, quality, false, 0)
        }

        val n = c.size
        val o = DoubleArray(n) { c[it].open }
        val h = DoubleArray(n) { c[it].high }
        val l = DoubleArray(n) { c[it].low }
        val cl = DoubleArray(n) { c[it].close }
        val v = DoubleArray(n) { c[it].volume }
        val last = n - 1
        val price = cl[last]

        val e9 = Ind.ema(cl, 9); val e20 = Ind.ema(cl, 20); val e50 = Ind.ema(cl, 50); val s200 = Ind.sma(cl, 200)
        val rsi = Ind.rsi(cl, 14)
        val macd = DoubleArray(n) { Double.NaN }
        val ema12 = Ind.ema(cl, 12); val ema26 = Ind.ema(cl, 26)
        for (i in 25 until n) macd[i] = ema12[i] - ema26[i]
        val sig = Ind.ema(macd, 9)
        val hist = DoubleArray(n) { if (sig[it].isNaN()) Double.NaN else macd[it] - sig[it] }
        val mid = Ind.sma(cl, 20); val sd = Ind.stdev(cl, 20)
        val up = mid[last] + 2 * sd[last]; val lo = mid[last] - 2 * sd[last]
        val width = (up - lo) / mid[last] * 100
        val widthPrev = (mid[last - 5] + 2 * sd[last - 5] - (mid[last - 5] - 2 * sd[last - 5])) / mid[last - 5] * 100
        val atr = Ind.atr(h, l, cl, 14)
        val vwap = Ind.rollingVwap(h, l, cl, v, 50)
        val stochRsi = stochRsi(rsi)
        val ma20vol = v.slice(n - 21 until n - 1).average()
        val vol5 = v.slice(n - 5 until n).average()

        val readings = ArrayList<Reading>()
        val reasons = ArrayList<String>()
        val conflicts = ArrayList<String>()
        var score = 0
        var maxScore = 0
        fun add(weight: Int, state: Int, r: Reading, reason: String? = null) {
            maxScore += weight
            score += weight * state
            readings.add(r)
            if (reason != null && state != 0) reasons.add(reason)
        }

        // trend
        val aboveSlow = price > e50[last] && price > s200[last]
        val belowSlow = price < e50[last] && price < s200[last]
        val trend = if (aboveSlow) 1 else if (belowSlow) -1 else 0
        add(2, trend, Reading("Trend", when (trend) { 1 -> "UP"; -1 -> "DOWN"; else -> "MIXED" }, trend,
            "Price ${f(price)} vs EMA50 ${f(e50[last])} and SMA200 ${f(s200[last])}"),
            if (trend == 1) "Price is above both EMA50 and SMA200 (uptrend)." else "Price is below both EMA50 and SMA200 (downtrend).")
        // EMA alignment and crossing
        val align = if (e9[last] > e20[last] && e20[last] > e50[last]) 1 else if (e9[last] < e20[last] && e20[last] < e50[last]) -1 else 0
        add(1, align, Reading("EMA 9/20/50", when (align) { 1 -> "BULL ORDER"; -1 -> "BEAR ORDER"; else -> "TANGLED" }, align,
            "EMA9 ${f(e9[last])}  EMA20 ${f(e20[last])}  EMA50 ${f(e50[last])}"),
            if (align == 1) "EMA 9 > 20 > 50: moving averages are lined up upward." else "EMA 9 < 20 < 50: moving averages are lined up downward.")
        var cross = 0
        for (i in last - 4..last) {
            if (e9[i - 1] <= e20[i - 1] && e9[i] > e20[i]) cross = 1
            if (e9[i - 1] >= e20[i - 1] && e9[i] < e20[i]) cross = -1
        }
        add(1, cross, Reading("EMA 9/20 cross", when (cross) { 1 -> "BULL CROSS"; -1 -> "BEAR CROSS"; else -> "none (5 bars)" }, cross, "Crossing in the last 5 candles"),
            if (cross == 1) "EMA 9 crossed above EMA 20 within 5 candles." else "EMA 9 crossed below EMA 20 within 5 candles.")
        // RSI
        val r = rsi[last]
        val rState = when { r in 55.0..70.0 -> 1; r in 30.0..45.0 -> -1; else -> 0 }
        val rNote = when { r > 70 -> "Overbought: a pullback is more likely, so no bullish point"; r < 30 -> "Oversold: a bounce is more likely, so no bearish point"
            r > 55 -> "Bullish momentum"; r < 45 -> "Bearish momentum"; else -> "Neutral momentum" }
        val div = rsiDivergence(l, h, rsi)
        add(1, rState, Reading("RSI 14", p1(r), rState, rNote), if (rState == 1) "RSI ${p1(r)} shows bullish momentum." else "RSI ${p1(r)} shows bearish momentum.")
        add(1, div, Reading("RSI divergence", when (div) { 1 -> "BULLISH"; -1 -> "BEARISH"; else -> "none" }, div, "Compares the last two swing points"),
            if (div == 1) "Bullish RSI divergence: price made a lower low but RSI did not." else "Bearish RSI divergence: price made a higher high but RSI did not.")
        // MACD
        val mState = if (macd[last] > sig[last] && hist[last] > hist[last - 1]) 1 else if (macd[last] < sig[last] && hist[last] < hist[last - 1]) -1 else 0
        add(1, mState, Reading("MACD 12/26/9", String.format(java.util.Locale.US, "%.4g", hist[last]), mState,
            if (macd[last] > sig[last]) "MACD above signal" + (if (hist[last] > hist[last - 1]) ", histogram growing" else ", histogram shrinking")
            else "MACD below signal" + (if (hist[last] < hist[last - 1]) ", histogram falling" else ", histogram recovering")),
            if (mState == 1) "MACD is above its signal line and the histogram is growing." else "MACD is below its signal line and the histogram is falling.")
        // VWAP
        val vState = if (vwap[last].isNaN()) 0 else if (price > vwap[last]) 1 else -1
        add(1, vState, Reading("VWAP (50)", f(vwap[last]), vState, if (vState == 1) "Price above VWAP" else "Price below VWAP"),
            if (vState == 1) "Price is above the 50-candle VWAP." else "Price is below the 50-candle VWAP.")
        // Bollinger (information)
        val pctB = (price - lo) / (up - lo)
        val bbNote = when {
            pctB > 1 -> "Price above the upper band"; pctB < 0 -> "Price below the lower band"
            pctB > 0.85 -> "Near the upper band"; pctB < 0.15 -> "Near the lower band"; else -> "Inside the bands"
        } + if (width > widthPrev * 1.1) ", bands expanding" else if (width < widthPrev * 0.9) ", bands contracting" else ""
        add(0, 0, Reading("Bollinger 20/2", "${p1(pctB * 100)}% B", 0, bbNote))
        if (pctB > 1 && rsi[last] > 70) conflicts.add("Price is outside the upper Bollinger band and RSI is overbought: a bullish move may be stretched.")
        if (pctB < 0 && rsi[last] < 30) conflicts.add("Price is outside the lower Bollinger band and RSI is oversold: a bearish move may be stretched.")
        // Stochastic RSI (information)
        val sk = stochRsi[last]
        add(0, 0, Reading("Stochastic RSI", p1(sk), 0, if (sk > 80) "Overbought zone" else if (sk < 20) "Oversold zone" else "Middle zone"))
        // ATR
        val atrPct = atr[last] / price * 100
        val atrs = (n - 100 until n).map { atr[it] / cl[it] * 100 }.filter { !it.isNaN() }.sorted()
        val medianAtr = atrs[atrs.size / 2]
        val hiVol = atrPct > medianAtr * 2
        add(0, 0, Reading("ATR 14", "${f(atr[last])} (${String.format(java.util.Locale.US, "%.2f", atrPct)}%)", 0,
            if (hiVol) "Volatility is unusually high compared with the last 100 candles" else "Volatility is normal"))
        // Volume
        val volUp = vol5 > ma20vol * 1.2
        val dir5 = Integer.signum((cl[last] - cl[last - 4]).compareTo(0.0))
        val volState = if (volUp) dir5 else 0
        add(1, volState, Reading("Volume", "${String.format(java.util.Locale.US, "%.1f", vol5 / ma20vol)}x avg", volState,
            if (volUp) "Last 5 candles trade more than the 20-candle average" else "Volume is average or below: moves have less backing"),
            if (volState == 1) "Rising volume supports the recent upward move." else "Rising volume supports the recent downward move.")
        if (!volUp && abs(score) >= 3) conflicts.add("Volume does not confirm the move.")

        // support / resistance from swing points
        var support = Double.NaN; var resistance = Double.NaN
        for (i in last - 6 downTo max(6, last - 150)) {
            if (resistance.isNaN() && Ind.isSwingHigh(h, i, 5) && h[i] > price) resistance = h[i]
            if (support.isNaN() && Ind.isSwingLow(l, i, 5) && l[i] < price) support = l[i]
            if (!resistance.isNaN() && !support.isNaN()) break
        }
        val srNote = when {
            !resistance.isNaN() && resistance - price < atr[last] -> "Price is close to resistance"
            !support.isNaN() && price - support < atr[last] -> "Price is close to support"
            else -> "Between support and resistance"
        }
        readings.add(Reading("Support / resistance", "${f(support)} / ${f(resistance)}", 0, srNote))
        if (srNote == "Price is close to resistance" && score > 0) conflicts.add("Price is close to resistance (${f(resistance)}), which can stop a rise.")
        if (srNote == "Price is close to support" && score < 0) conflicts.add("Price is close to support (${f(support)}), which can stop a fall.")

        // candlestick patterns, with confirmation
        val patterns = Patterns.find(c, atr)
        var pState = 0
        for (p in patterns) if (p.confirmed && p.dir != 0 && p.barsAgo <= 3) pState = p.dir
        add(1, pState, Reading("Candle patterns", if (patterns.isEmpty()) "none" else patterns.joinToString { it.name }, pState,
            if (patterns.any { !it.confirmed && it.dir != 0 }) "A pattern on the latest candle is not confirmed yet, so it is not counted" else "Only patterns confirmed by the next candle are counted"),
            if (pState == 1) "A bullish candle pattern was confirmed by the next candle." else "A bearish candle pattern was confirmed by the next candle.")

        // conflicts between indicators
        val bulls = readings.filter { it.state == 1 }.map { it.name }
        val bears = readings.filter { it.state == -1 }.map { it.name }
        if (bulls.isNotEmpty() && bears.isNotEmpty()) conflicts.add("Mixed signals: bullish = ${bulls.joinToString()}; bearish = ${bears.joinToString()}.")
        if (hiVol) conflicts.add("Volatility is unusually high. Very short moves are hard to predict.")

        val bias = when {
            score >= 4 -> Bias.BULLISH
            score <= -4 -> Bias.BEARISH
            else -> Bias.NEUTRAL
        }
        var evidence = when { abs(score) >= 6 -> "HIGH"; abs(score) >= 4 -> "MEDIUM"; else -> "LOW" }
        if (conflicts.size >= 2 && evidence == "HIGH") evidence = "MEDIUM"
        if (bias == Bias.NEUTRAL) reasons.add(0, "Evidence is too weak or mixed for a direction (score $score of ${maxScore}).")
        return TfAnalysis(interval, bias, score, maxScore, evidence, price, c[last].time, readings, patterns, conflicts, reasons, support, resistance, hiVol, quality, true, trend, atr[last])
    }

    private fun stochRsi(rsi: DoubleArray, p: Int = 14): DoubleArray {
        val r = DoubleArray(rsi.size) { Double.NaN }
        for (i in rsi.indices) {
            if (i < p * 2) continue
            var hi = Double.NEGATIVE_INFINITY; var lo = Double.POSITIVE_INFINITY
            var bad = false
            for (j in i - p + 1..i) { if (rsi[j].isNaN()) { bad = true; break }; hi = max(hi, rsi[j]); lo = min(lo, rsi[j]) }
            if (!bad) r[i] = if (hi == lo) 50.0 else (rsi[i] - lo) / (hi - lo) * 100
        }
        return r
    }

    /** +1 bullish / -1 bearish divergence using the last two swing points (5 candles each side). */
    private fun rsiDivergence(l: DoubleArray, h: DoubleArray, rsi: DoubleArray): Int {
        val n = l.size
        val lows = ArrayList<Int>(); val highs = ArrayList<Int>()
        for (i in n - 80 until n - 5) {
            if (Ind.isSwingLow(l, i, 5)) lows.add(i)
            if (Ind.isSwingHigh(h, i, 5)) highs.add(i)
        }
        if (lows.size >= 2) {
            val a = lows[lows.size - 2]; val b = lows.last()
            if (n - b <= 30 && l[b] < l[a] && rsi[b] > rsi[a] + 2) return 1
        }
        if (highs.size >= 2) {
            val a = highs[highs.size - 2]; val b = highs.last()
            if (n - b <= 30 && h[b] > h[a] && rsi[b] < rsi[a] - 2) return -1
        }
        return 0
    }
}

object Patterns {
    private fun body(k: Candle) = abs(k.close - k.open)
    private fun range(k: Candle) = k.high - k.low
    private fun upper(k: Candle) = k.high - max(k.open, k.close)
    private fun lower(k: Candle) = min(k.open, k.close) - k.low
    private fun bull(k: Candle) = k.close > k.open
    private fun bear(k: Candle) = k.close < k.open

    /**
     * Looks at the last few closed candles. A pattern found on the very last candle is "unconfirmed"; a pattern
     * one or more candles back is confirmed only if the candle after it closed in the pattern's direction.
     */
    fun find(c: List<Candle>, atr: DoubleArray): List<Pattern> {
        val out = ArrayList<Pattern>()
        val n = c.size
        for (ago in 0..3) {
            val i = n - 1 - ago
            if (i < 12) continue
            val k = c[i]
            if (range(k) <= 0.0) continue
            fun confirm(dir: Int): Boolean {
                if (ago == 0) return false
                val nx = c[i + 1]
                return if (dir == 1) nx.close > k.close else nx.close < k.close
            }
            fun add(name: String, dir: Int) { out.add(Pattern(name, dir, dir != 0 && confirm(dir), ago)) }
            val down = c[i - 1].close < c[i - 4].close && c[i - 4].close < c[i - 8].close
            val upT = c[i - 1].close > c[i - 4].close && c[i - 4].close > c[i - 8].close
            val b = body(k); val r = range(k)
            if (b <= r * 0.1) add("Doji", 0)
            if (b > 0 && lower(k) >= 2 * b && upper(k) <= b * 0.5 && down) add("Hammer", 1)
            if (b > 0 && upper(k) >= 2 * b && lower(k) <= b * 0.5 && down) add("Inverted Hammer", 1)
            if (b > 0 && upper(k) >= 2 * b && lower(k) <= b * 0.5 && upT) add("Shooting Star", -1)
            if (lower(k) >= r * 0.66 && b <= r * 0.25 && down) add("Pin Bar (bullish)", 1)
            if (upper(k) >= r * 0.66 && b <= r * 0.25 && upT) add("Pin Bar (bearish)", -1)
            val p = c[i - 1]
            if (bear(p) && bull(k) && k.open <= p.close && k.close >= p.open && body(k) > body(p)) add("Bullish Engulfing", 1)
            if (bull(p) && bear(k) && k.open >= p.close && k.close <= p.open && body(k) > body(p)) add("Bearish Engulfing", -1)
            val p2 = c[i - 2]
            if (bear(p2) && body(p2) > range(p2) * 0.5 && body(p) <= range(p) * 0.3 && bull(k) && k.close > (p2.open + p2.close) / 2) add("Morning Star", 1)
            if (bull(p2) && body(p2) > range(p2) * 0.5 && body(p) <= range(p) * 0.3 && bear(k) && k.close < (p2.open + p2.close) / 2) add("Evening Star", -1)
            if (bull(p2) && bull(p) && bull(k) && p.close > p2.close && k.close > p.close && body(p2) > r * 0.0 && body(k) > range(k) * 0.5 && body(p) > range(p) * 0.5 && body(p2) > range(p2) * 0.5) add("Three White Soldiers", 1)
            if (bear(p2) && bear(p) && bear(k) && p.close < p2.close && k.close < p.close && body(k) > range(k) * 0.5 && body(p) > range(p) * 0.5 && body(p2) > range(p2) * 0.5) add("Three Black Crows", -1)
        }
        return out
    }
}
