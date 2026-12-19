package com.trademaster.app.engine

import kotlin.math.max

internal const val CYAN = 0xFF00E5FFL
internal const val AMBER = 0xFFFFC400L
internal const val PINK = 0xFFFF5CF1L
internal const val LIME = 0xFFB6FF3BL
internal const val WHITE = 0xFFE6F1EDL
internal const val BLUE = 0xFF5C8DFFL

internal fun crossUp(a: DoubleArray, b: DoubleArray, i: Int) = i > 0 && a[i - 1] <= b[i - 1] && a[i] > b[i]
internal fun crossDown(a: DoubleArray, b: DoubleArray, i: Int) = i > 0 && a[i - 1] >= b[i - 1] && a[i] < b[i]
internal fun crossUpLevel(x: DoubleArray, i: Int, lvl: Double) = i > 0 && x[i - 1] < lvl && x[i] >= lvl
internal fun crossDownLevel(x: DoubleArray, i: Int, lvl: Double) = i > 0 && x[i - 1] > lvl && x[i] <= lvl

/** Candle data as arrays, plus the helper that turns buy/sell flags into signals with TP and SL. */
class Ctx(val candles: List<Candle>) {
    val n = candles.size
    val o = DoubleArray(n) { candles[it].open }
    val h = DoubleArray(n) { candles[it].high }
    val l = DoubleArray(n) { candles[it].low }
    val c = DoubleArray(n) { candles[it].close }
    val v = DoubleArray(n) { candles[it].volume }
    val atr = Ind.atr(h, l, c, 14)

    fun flags() = BooleanArray(n)

    fun result(buy: BooleanArray, sell: BooleanArray, start: Int, overlays: List<Overlay>): StrategyResult {
        val out = ArrayList<Signal>()
        var last = -1000
        for (i in max(start, 1) until n) {
            if (i - last < Signals.MIN_GAP) continue
            val side = when {
                buy[i] -> Side.BUY
                sell[i] -> Side.SELL
                else -> continue
            }
            val a = atr[i]
            if (a.isNaN() || a <= 0.0) continue
            val risk = Signals.SL_ATR * a
            val entry = c[i]
            val sl = if (side == Side.BUY) entry - risk else entry + risk
            val tp = if (side == Side.BUY) entry + risk * Signals.REWARD_RISK else entry - risk * Signals.REWARD_RISK
            out.add(Signal(i, candles[i].time, side, entry, tp, sl))
            last = i
        }
        return StrategyResult(out, overlays)
    }
}

internal class S(
    override val id: Int,
    override val name: String,
    override val about: String,
    private val body: (Ctx) -> StrategyResult,
) : Strategy {
    override fun run(candles: List<Candle>): StrategyResult =
        if (candles.size < 60) StrategyResult(emptyList(), emptyList()) else body(Ctx(candles))
}

/**
 * 20 well known technical-analysis strategies. The list is our own selection of the most widely used
 * ones; there is no official ranking. Every strategy uses the same exit rule (ATR stop, 1:2 target),
 * so their hit rates can be compared fairly.
 */
object Strategies {
    val base: List<Strategy> = listOf(
        S(1, "EMA 9/21 Crossover", "Buy when the fast EMA 9 crosses above EMA 21, sell when it crosses below.") { x ->
            val a = Ind.ema(x.c, 9); val b = Ind.ema(x.c, 21)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(a, b, i); sell[i] = crossDown(a, b, i) }
            x.result(buy, sell, 30, listOf(Overlay("EMA 9", a, CYAN), Overlay("EMA 21", b, AMBER)))
        },
        S(2, "Golden / Death Cross", "SMA 50 crossing SMA 200. A slow trend signal used by big traders.") { x ->
            val a = Ind.sma(x.c, 50); val b = Ind.sma(x.c, 200)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(a, b, i); sell[i] = crossDown(a, b, i) }
            x.result(buy, sell, 200, listOf(Overlay("SMA 50", a, CYAN), Overlay("SMA 200", b, AMBER)))
        },
        S(3, "MACD Crossover", "MACD line (12,26) crossing its signal line (9).") { x ->
            val macd = Ind.sub(Ind.ema(x.c, 12), Ind.ema(x.c, 26))
            val sig = Ind.ema(macd, 9)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(macd, sig, i); sell[i] = crossDown(macd, sig, i) }
            x.result(buy, sell, 40, emptyList())
        },
        S(4, "RSI Reversal (14)", "Buy when RSI comes back above 30 (oversold), sell when it falls below 70 (overbought).") { x ->
            val r = Ind.rsi(x.c, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUpLevel(r, i, 30.0); sell[i] = crossDownLevel(r, i, 70.0) }
            x.result(buy, sell, 20, emptyList())
        },
        S(5, "Bollinger Bands Bounce", "Buy when price closes back inside the lower band, sell when it closes back inside the upper band.") { x ->
            val mid = Ind.sma(x.c, 20); val sd = Ind.stdev(x.c, 20)
            val up = DoubleArray(x.n) { mid[it] + 2 * sd[it] }
            val lo = DoubleArray(x.n) { mid[it] - 2 * sd[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = x.c[i - 1] < lo[i - 1] && x.c[i] >= lo[i]
                sell[i] = x.c[i - 1] > up[i - 1] && x.c[i] <= up[i]
            }
            x.result(buy, sell, 25, listOf(Overlay("Upper", up, CYAN), Overlay("Middle", mid, WHITE), Overlay("Lower", lo, CYAN)))
        },
        S(6, "Supertrend (10, 3)", "ATR based trend line. A signal appears when the line flips under or over the price.") { x ->
            val st = Ind.supertrend(x.h, x.l, x.c, 10, 3.0)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = st.up[i] && !st.up[i - 1]; sell[i] = !st.up[i] && st.up[i - 1] }
            x.result(buy, sell, 20, listOf(Overlay("Supertrend", st.line, LIME)))
        },
        S(7, "Ichimoku Cloud", "Tenkan crossing Kijun while price is above (buy) or below (sell) the cloud.") { x ->
            val tenkan = DoubleArray(x.n) { Double.NaN }
            val kijun = DoubleArray(x.n) { Double.NaN }
            val h9 = Ind.highest(x.h, 9); val l9 = Ind.lowest(x.l, 9)
            val h26 = Ind.highest(x.h, 26); val l26 = Ind.lowest(x.l, 26)
            val h52 = Ind.highest(x.h, 52); val l52 = Ind.lowest(x.l, 52)
            for (i in 0 until x.n) {
                if (!h9[i].isNaN()) tenkan[i] = (h9[i] + l9[i]) / 2
                if (!h26[i].isNaN()) kijun[i] = (h26[i] + l26[i]) / 2
            }
            val buy = x.flags(); val sell = x.flags()
            for (i in 80 until x.n) {
                val j = i - 26
                val senA = (tenkan[j] + kijun[j]) / 2
                val senB = (h52[j] + l52[j]) / 2
                val top = max(senA, senB)
                val bottom = minOf(senA, senB)
                buy[i] = crossUp(tenkan, kijun, i) && x.c[i] > top
                sell[i] = crossDown(tenkan, kijun, i) && x.c[i] < bottom
            }
            x.result(buy, sell, 80, listOf(Overlay("Tenkan", tenkan, CYAN), Overlay("Kijun", kijun, AMBER)))
        },
        S(8, "Stochastic (14,3,3)", "%K crossing %D inside the oversold (below 30) or overbought (above 70) zone.") { x ->
            val k = Ind.sma(Ind.stochK(x.c, x.h, x.l, 14), 3); val d = Ind.sma(k, 3)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(k, d, i) && k[i] < 30; sell[i] = crossDown(k, d, i) && k[i] > 70 }
            x.result(buy, sell, 30, emptyList())
        },
        S(9, "ADX + DI Trend", "+DI crossing -DI while ADX is above 20, meaning the trend has real strength.") { x ->
            val a = Ind.adx(x.h, x.l, x.c, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = crossUp(a.plusDi, a.minusDi, i) && a.adx[i] > 20
                sell[i] = crossDown(a.plusDi, a.minusDi, i) && a.adx[i] > 20
            }
            x.result(buy, sell, 40, emptyList())
        },
        S(10, "Parabolic SAR", "Dots flip from above to below the price (buy) or the other way (sell).") { x ->
            val p = Ind.psar(x.h, x.l)
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) { buy[i] = p.up[i] && !p.up[i - 1]; sell[i] = !p.up[i] && p.up[i - 1] }
            x.result(buy, sell, 15, listOf(Overlay("SAR", p.sar, PINK)))
        },
        S(11, "Donchian Breakout (20)", "Turtle trading rule: buy a new 20 candle high, sell a new 20 candle low.") { x ->
            val hh = Ind.highest(x.h, 20); val ll = Ind.lowest(x.l, 20)
            val upper = DoubleArray(x.n) { if (it == 0) Double.NaN else hh[it - 1] }
            val lower = DoubleArray(x.n) { if (it == 0) Double.NaN else ll[it - 1] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = x.c[i] > upper[i] && x.c[i - 1] <= upper[i - 1]
                sell[i] = x.c[i] < lower[i] && x.c[i - 1] >= lower[i - 1]
            }
            x.result(buy, sell, 25, listOf(Overlay("Upper", upper, CYAN), Overlay("Lower", lower, AMBER)))
        },
        S(12, "Triple EMA (8/21/55)", "Buy when EMA 8 > 21 > 55 lines up, sell when they line up downward.") { x ->
            val a = Ind.ema(x.c, 8); val b = Ind.ema(x.c, 21); val c = Ind.ema(x.c, 55)
            val upT = BooleanArray(x.n) { a[it] > b[it] && b[it] > c[it] }
            val dnT = BooleanArray(x.n) { a[it] < b[it] && b[it] < c[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = upT[i] && !upT[i - 1]; sell[i] = dnT[i] && !dnT[i - 1] }
            x.result(buy, sell, 60, listOf(Overlay("EMA 8", a, CYAN), Overlay("EMA 21", b, AMBER), Overlay("EMA 55", c, PINK)))
        },
        S(13, "Stochastic RSI", "A faster RSI. %K crossing %D from the oversold or overbought area.") { x ->
            val r = Ind.rsi(x.c, 14)
            val hh = Ind.highest(r, 14); val ll = Ind.lowest(r, 14)
            val raw = DoubleArray(x.n) { i ->
                if (hh[i].isNaN() || ll[i].isNaN()) Double.NaN
                else if (hh[i] == ll[i]) 50.0 else (r[i] - ll[i]) / (hh[i] - ll[i]) * 100
            }
            val k = Ind.sma(raw, 3); val d = Ind.sma(k, 3)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(k, d, i) && k[i] < 30; sell[i] = crossDown(k, d, i) && k[i] > 70 }
            x.result(buy, sell, 45, emptyList())
        },
        S(14, "CCI (20) Reversal", "Buy when CCI climbs back above -100, sell when it drops back below +100.") { x ->
            val cci = Ind.cci(x.h, x.l, x.c, 20)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUpLevel(cci, i, -100.0); sell[i] = crossDownLevel(cci, i, 100.0) }
            x.result(buy, sell, 30, emptyList())
        },
        S(15, "Williams %R (14)", "Buy when %R leaves the -80 oversold area, sell when it leaves the -20 overbought area.") { x ->
            val w = Ind.williamsR(x.h, x.l, x.c, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUpLevel(w, i, -80.0); sell[i] = crossDownLevel(w, i, -20.0) }
            x.result(buy, sell, 20, emptyList())
        },
        S(16, "Money Flow Index (14)", "Volume weighted RSI. Buy leaving 20, sell leaving 80.") { x ->
            val m = Ind.mfi(x.h, x.l, x.c, x.v, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUpLevel(m, i, 20.0); sell[i] = crossDownLevel(m, i, 80.0) }
            x.result(buy, sell, 20, emptyList())
        },
        S(17, "VWAP Cross", "Price crossing the rolling volume weighted average price (96 candles).") { x ->
            val vw = Ind.rollingVwap(x.h, x.l, x.c, x.v, 96)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(x.c, vw, i); sell[i] = crossDown(x.c, vw, i) }
            x.result(buy, sell, 100, listOf(Overlay("VWAP", vw, BLUE)))
        },
        S(18, "Heikin Ashi Reversal", "Smoothed candles. Buy when they turn green after two red, sell on the opposite.") { x ->
            val haC = DoubleArray(x.n) { (x.o[it] + x.h[it] + x.l[it] + x.c[it]) / 4 }
            val haO = DoubleArray(x.n)
            haO[0] = (x.o[0] + x.c[0]) / 2
            for (i in 1 until x.n) haO[i] = (haO[i - 1] + haC[i - 1]) / 2
            val green = BooleanArray(x.n) { haC[it] > haO[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = green[i] && !green[i - 1] && !green[i - 2]
                sell[i] = !green[i] && green[i - 1] && green[i - 2]
            }
            x.result(buy, sell, 20, emptyList())
        },
        S(19, "Awesome Oscillator", "Momentum zero-line cross: SMA 5 minus SMA 34 of the candle midpoints.") { x ->
            val mid = DoubleArray(x.n) { (x.h[it] + x.l[it]) / 2 }
            val ao = Ind.sub(Ind.sma(mid, 5), Ind.sma(mid, 34))
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUpLevel(ao, i, 0.0); sell[i] = crossDownLevel(ao, i, 0.0) }
            x.result(buy, sell, 40, emptyList())
        },
        S(20, "Fibonacci 61.8% Pullback", "After a swing, buy (or sell) when price bounces from the 61.8% retracement.") { x ->
            val lb = 8
            var hiIdx = -1; var hiVal = 0.0
            var loIdx = -1; var loVal = 0.0
            val buy = x.flags(); val sell = x.flags()
            for (i in 0 until x.n) {
                val p = i - lb
                if (p >= lb) {
                    if (Ind.isSwingHigh(x.h, p, lb)) { hiIdx = p; hiVal = x.h[p] }
                    if (Ind.isSwingLow(x.l, p, lb)) { loIdx = p; loVal = x.l[p] }
                }
                if (hiIdx < 0 || loIdx < 0 || i < 30) continue
                val range = hiVal - loVal
                if (range <= 0) continue
                if (loIdx < hiIdx && i - hiIdx < 60) {
                    val level = hiVal - range * 0.618
                    buy[i] = x.l[i] <= level && x.c[i] > level && x.c[i] > loVal
                } else if (hiIdx < loIdx && i - loIdx < 60) {
                    val level = loVal + range * 0.618
                    sell[i] = x.h[i] >= level && x.c[i] < level && x.c[i] < hiVal
                }
            }
            x.result(buy, sell, 30, emptyList())
        },
    )

    /** The first 20 plus 50 more: 70 strategies in all. */
    val all: List<Strategy> by lazy { base + MoreStrategies.list }

    private val byIdMap: Map<Int, Strategy> by lazy { all.associateBy { it.id } }

    fun byId(id: Int): Strategy = byIdMap.getValue(id)
}
