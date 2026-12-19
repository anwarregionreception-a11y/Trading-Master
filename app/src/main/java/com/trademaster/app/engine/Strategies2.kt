package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private fun Ctx.xover(a: DoubleArray, b: DoubleArray, start: Int, ov: List<Overlay>): StrategyResult {
    val buy = flags(); val sell = flags()
    for (i in 1 until n) { buy[i] = crossUp(a, b, i); sell[i] = crossDown(a, b, i) }
    return result(buy, sell, start, ov)
}

/** Buy when [x] climbs through [lowLvl], sell when it falls through [highLvl]. */
private fun Ctx.levels(x: DoubleArray, lowLvl: Double, highLvl: Double, start: Int): StrategyResult {
    val buy = flags(); val sell = flags()
    for (i in 1 until n) { buy[i] = crossUpLevel(x, i, lowLvl); sell[i] = crossDownLevel(x, i, highLvl) }
    return result(buy, sell, start, emptyList())
}

private fun Ctx.zero(x: DoubleArray, start: Int) = levels(x, 0.0, 0.0, start)

private fun Ctx.supertrend(p: Int, m: Double): StrategyResult {
    val st = Ind.supertrend(h, l, c, p, m)
    val buy = flags(); val sell = flags()
    for (i in 1 until n) { buy[i] = st.up[i] && !st.up[i - 1]; sell[i] = !st.up[i] && st.up[i - 1] }
    return result(buy, sell, max(30, p * 2), listOf(Overlay("Supertrend", st.line, LIME)))
}

private fun Ctx.donchian(p: Int): StrategyResult {
    val hh = Ind.highest(h, p); val ll = Ind.lowest(l, p)
    val upper = DoubleArray(n) { if (it == 0) Double.NaN else hh[it - 1] }
    val lower = DoubleArray(n) { if (it == 0) Double.NaN else ll[it - 1] }
    val buy = flags(); val sell = flags()
    for (i in 2 until n) {
        buy[i] = c[i] > upper[i] && c[i - 1] <= upper[i - 1]
        sell[i] = c[i] < lower[i] && c[i - 1] >= lower[i - 1]
    }
    return result(buy, sell, p + 5, listOf(Overlay("Upper", upper, CYAN), Overlay("Lower", lower, AMBER)))
}

private fun Ctx.keltner(): Triple<DoubleArray, DoubleArray, DoubleArray> {
    val mid = Ind.ema(c, 20)
    val a = Ind.atr(h, l, c, 10)
    return Triple(DoubleArray(n) { mid[it] + 2 * a[it] }, mid, DoubleArray(n) { mid[it] - 2 * a[it] })
}

/** Extra 50 strategies (ids 21 to 70). */
object MoreStrategies {
    val list: List<Strategy> = listOf(
        S(21, "EMA 20/50 Crossover", "Medium-term trend: EMA 20 crossing EMA 50.") { x ->
            val a = Ind.ema(x.c, 20); val b = Ind.ema(x.c, 50)
            x.xover(a, b, 55, listOf(Overlay("EMA 20", a, CYAN), Overlay("EMA 50", b, AMBER)))
        },
        S(22, "EMA 50/200 Crossover", "Long-term trend: EMA 50 crossing EMA 200.") { x ->
            val a = Ind.ema(x.c, 50); val b = Ind.ema(x.c, 200)
            x.xover(a, b, 205, listOf(Overlay("EMA 50", a, CYAN), Overlay("EMA 200", b, AMBER)))
        },
        S(23, "SMA 10/30 Crossover", "Simple moving averages 10 and 30 crossing.") { x ->
            val a = Ind.sma(x.c, 10); val b = Ind.sma(x.c, 30)
            x.xover(a, b, 35, listOf(Overlay("SMA 10", a, CYAN), Overlay("SMA 30", b, AMBER)))
        },
        S(24, "WMA 10/30 Crossover", "Weighted moving averages react faster to new prices.") { x ->
            val a = Ind2.wma(x.c, 10); val b = Ind2.wma(x.c, 30)
            x.xover(a, b, 35, listOf(Overlay("WMA 10", a, CYAN), Overlay("WMA 30", b, AMBER)))
        },
        S(25, "DEMA 10/30 Crossover", "Double EMA has less lag than a normal EMA.") { x ->
            val a = Ind2.dema(x.c, 10); val b = Ind2.dema(x.c, 30)
            x.xover(a, b, 70, listOf(Overlay("DEMA 10", a, CYAN), Overlay("DEMA 30", b, AMBER)))
        },
        S(26, "TEMA 9/21 Crossover", "Triple EMA, very fast trend follower.") { x ->
            val a = Ind2.tema(x.c, 9); val b = Ind2.tema(x.c, 21)
            x.xover(a, b, 70, listOf(Overlay("TEMA 9", a, CYAN), Overlay("TEMA 21", b, AMBER)))
        },
        S(27, "Hull MA (21) Turn", "Buy when the Hull moving average turns up, sell when it turns down.") { x ->
            val hm = Ind2.hma(x.c, 21)
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = hm[i] > hm[i - 1] && hm[i - 1] <= hm[i - 2]
                sell[i] = hm[i] < hm[i - 1] && hm[i - 1] >= hm[i - 2]
            }
            x.result(buy, sell, 45, listOf(Overlay("Hull 21", hm, LIME)))
        },
        S(28, "Price vs EMA 200", "Price closing above the EMA 200 is bullish, below is bearish.") { x ->
            val e = Ind.ema(x.c, 200)
            x.xover(x.c, e, 205, listOf(Overlay("EMA 200", e, AMBER)))
        },
        S(29, "MACD Zero Line Cross", "MACD line crossing the zero line.") { x ->
            val macd = Ind.sub(Ind.ema(x.c, 12), Ind.ema(x.c, 26))
            x.zero(macd, 40)
        },
        S(30, "MACD Histogram Turn", "Histogram stops falling below zero (buy) or stops rising above zero (sell).") { x ->
            val macd = Ind.sub(Ind.ema(x.c, 12), Ind.ema(x.c, 26))
            val hist = Ind.sub(macd, Ind.ema(macd, 9))
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = hist[i] > hist[i - 1] && hist[i - 1] <= hist[i - 2] && hist[i] < 0
                sell[i] = hist[i] < hist[i - 1] && hist[i - 1] >= hist[i - 2] && hist[i] > 0
            }
            x.result(buy, sell, 45, emptyList())
        },
        S(31, "RSI (7) 20/80", "Fast RSI with stricter 20 and 80 levels.") { x -> x.levels(Ind.rsi(x.c, 7), 20.0, 80.0, 15) },
        S(32, "RSI 50 Cross", "RSI crossing the 50 midline shows momentum changing side.") { x -> x.levels(Ind.rsi(x.c, 14), 50.0, 50.0, 20) },
        S(33, "RSI Trend Pullback", "In an uptrend (above EMA 100) buy when RSI bounces from 40; in a downtrend sell at 60.") { x ->
            val e = Ind.ema(x.c, 100); val r = Ind.rsi(x.c, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = x.c[i] > e[i] && crossUpLevel(r, i, 40.0)
                sell[i] = x.c[i] < e[i] && crossDownLevel(r, i, 60.0)
            }
            x.result(buy, sell, 110, listOf(Overlay("EMA 100", e, AMBER)))
        },
        S(34, "Bollinger Breakout", "Trend following: buy a close above the upper band, sell a close below the lower band.") { x ->
            val mid = Ind.sma(x.c, 20); val sd = Ind.stdev(x.c, 20)
            val up = DoubleArray(x.n) { mid[it] + 2 * sd[it] }; val lo = DoubleArray(x.n) { mid[it] - 2 * sd[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = x.c[i] > up[i] && x.c[i - 1] <= up[i - 1]; sell[i] = x.c[i] < lo[i] && x.c[i - 1] >= lo[i - 1] }
            x.result(buy, sell, 25, listOf(Overlay("Upper", up, CYAN), Overlay("Lower", lo, CYAN)))
        },
        S(35, "Bollinger Squeeze Breakout", "Bands are very tight (quiet market), then price breaks out.") { x ->
            val mid = Ind.sma(x.c, 20); val sd = Ind.stdev(x.c, 20); val bw = Ind2.bandwidth(x.c)
            val up = DoubleArray(x.n) { mid[it] + 2 * sd[it] }; val lo = DoubleArray(x.n) { mid[it] - 2 * sd[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 125 until x.n) {
                var mn = Double.POSITIVE_INFINITY
                for (j in i - 100 until i) if (!bw[j].isNaN()) mn = min(mn, bw[j])
                val squeeze = !bw[i - 1].isNaN() && bw[i - 1] <= mn * 1.15
                buy[i] = squeeze && x.c[i] > up[i]
                sell[i] = squeeze && x.c[i] < lo[i]
            }
            x.result(buy, sell, 125, listOf(Overlay("Upper", up, CYAN), Overlay("Lower", lo, CYAN)))
        },
        S(36, "Keltner Channel Breakout", "Buy a close above the ATR channel, sell a close below it.") { x ->
            val (up, mid, lo) = x.keltner()
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = x.c[i] > up[i] && x.c[i - 1] <= up[i - 1]; sell[i] = x.c[i] < lo[i] && x.c[i - 1] >= lo[i - 1] }
            x.result(buy, sell, 30, listOf(Overlay("Upper", up, CYAN), Overlay("Mid", mid, WHITE), Overlay("Lower", lo, CYAN)))
        },
        S(37, "Keltner Channel Reversion", "Price closes back inside the channel after leaving it: bounce trade.") { x ->
            val (up, mid, lo) = x.keltner()
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = x.c[i - 1] < lo[i - 1] && x.c[i] >= lo[i]; sell[i] = x.c[i - 1] > up[i - 1] && x.c[i] <= up[i] }
            x.result(buy, sell, 30, listOf(Overlay("Upper", up, CYAN), Overlay("Mid", mid, WHITE), Overlay("Lower", lo, CYAN)))
        },
        S(38, "TTM Squeeze Release", "Bollinger bands were inside the Keltner channel and just left it. Direction from price vs average.") { x ->
            val (kUp, _, kLo) = x.keltner()
            val mid = Ind.sma(x.c, 20); val sd = Ind.stdev(x.c, 20)
            val on = BooleanArray(x.n) { !mid[it].isNaN() && !kUp[it].isNaN() && mid[it] + 2 * sd[it] < kUp[it] && mid[it] - 2 * sd[it] > kLo[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                val release = on[i - 1] && !on[i]
                buy[i] = release && x.c[i] > mid[i]
                sell[i] = release && x.c[i] < mid[i]
            }
            x.result(buy, sell, 30, emptyList())
        },
        S(39, "Fast Stochastic (5,3,3)", "A quicker stochastic for short timeframes.") { x ->
            val k = Ind.sma(Ind.stochK(x.c, x.h, x.l, 5), 3); val d = Ind.sma(k, 3)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = crossUp(k, d, i) && k[i] < 40; sell[i] = crossDown(k, d, i) && k[i] > 60 }
            x.result(buy, sell, 15, emptyList())
        },
        S(40, "Stochastic + EMA 50 Trend", "Stochastic cross, but only in the direction of the EMA 50 trend.") { x ->
            val k = Ind.sma(Ind.stochK(x.c, x.h, x.l, 14), 3); val d = Ind.sma(k, 3); val e = Ind.ema(x.c, 50)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = crossUp(k, d, i) && k[i] < 50 && x.c[i] > e[i]
                sell[i] = crossDown(k, d, i) && k[i] > 50 && x.c[i] < e[i]
            }
            x.result(buy, sell, 55, listOf(Overlay("EMA 50", e, AMBER)))
        },
        S(41, "CCI (14) Zero Cross", "CCI crossing zero shows the trend changing side.") { x -> x.zero(Ind.cci(x.h, x.l, x.c, 14), 20) },
        S(42, "Williams %R + EMA 50", "Williams %R bounce, only in the direction of the EMA 50.") { x ->
            val w = Ind.williamsR(x.h, x.l, x.c, 14); val e = Ind.ema(x.c, 50)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = crossUpLevel(w, i, -80.0) && x.c[i] > e[i]
                sell[i] = crossDownLevel(w, i, -20.0) && x.c[i] < e[i]
            }
            x.result(buy, sell, 55, listOf(Overlay("EMA 50", e, AMBER)))
        },
        S(43, "MFI (10) 15/85", "Money Flow Index with stricter levels.") { x -> x.levels(Ind.mfi(x.h, x.l, x.c, x.v, 10), 15.0, 85.0, 15) },
        S(44, "OBV Trend", "On-balance volume crossing its 20 average: volume confirms the move.") { x ->
            val o = Ind2.obv(x.c, x.v)
            x.xover(o, Ind.sma(o, 20), 30, emptyList())
        },
        S(45, "Chaikin Money Flow", "CMF (20) crossing zero: money is flowing in or out.") { x -> x.zero(Ind2.cmf(x.h, x.l, x.c, x.v, 20), 25) },
        S(46, "Force Index (13)", "Price change times volume, smoothed. Zero cross.") { x -> x.zero(Ind2.forceIndex(x.c, x.v, 13), 20) },
        S(47, "ROC (12) Zero Cross", "Rate of change crossing zero.") { x -> x.zero(Ind2.roc(x.c, 12), 20) },
        S(48, "Momentum (10) Zero Cross", "Price minus the price 10 candles ago crossing zero.") { x -> x.zero(Ind2.momentum(x.c, 10), 15) },
        S(49, "TRIX (15) Signal Cross", "Triple smoothed momentum crossing its signal line.") { x ->
            val t = Ind2.trix(x.c, 15)
            x.xover(t, Ind.ema(t, 9), 70, emptyList())
        },
        S(50, "Aroon (25) Cross", "Aroon Up crossing Aroon Down shows a new trend starting.") { x ->
            val a = Ind2.aroon(x.h, x.l, 25)
            x.xover(a.up, a.down, 30, emptyList())
        },
        S(51, "Vortex (14) Cross", "Positive vortex crossing the negative vortex.") { x ->
            val v = Ind2.vortex(x.h, x.l, x.c, 14)
            x.xover(v.plus, v.minus, 20, emptyList())
        },
        S(52, "ADX Breakout (25)", "ADX rising above 25 means a strong trend is starting. Direction from the DI lines.") { x ->
            val a = Ind.adx(x.h, x.l, x.c, 14)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                val strong = crossUpLevel(a.adx, i, 25.0)
                buy[i] = strong && a.plusDi[i] > a.minusDi[i]
                sell[i] = strong && a.minusDi[i] > a.plusDi[i]
            }
            x.result(buy, sell, 40, emptyList())
        },
        S(53, "Supertrend Fast (7, 2)", "A quicker Supertrend for short timeframes.") { x -> x.supertrend(7, 2.0) },
        S(54, "Supertrend Slow (14, 3)", "A slower Supertrend with fewer false flips.") { x -> x.supertrend(14, 3.0) },
        S(55, "Parabolic SAR + EMA 50", "SAR flip, only in the direction of the EMA 50.") { x ->
            val p = Ind.psar(x.h, x.l); val e = Ind.ema(x.c, 50)
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = p.up[i] && !p.up[i - 1] && x.c[i] > e[i]
                sell[i] = !p.up[i] && p.up[i - 1] && x.c[i] < e[i]
            }
            x.result(buy, sell, 55, listOf(Overlay("SAR", p.sar, PINK), Overlay("EMA 50", e, AMBER)))
        },
        S(56, "Donchian Slow (55)", "The classic slow turtle: new 55 candle high or low.") { x -> x.donchian(55) },
        S(57, "Donchian Fast (10)", "Quick breakout of the last 10 candles.") { x -> x.donchian(10) },
        S(58, "Ichimoku Kumo Breakout", "Price breaking out of the Ichimoku cloud.") { x ->
            val h9 = Ind.highest(x.h, 9); val l9 = Ind.lowest(x.l, 9)
            val h26 = Ind.highest(x.h, 26); val l26 = Ind.lowest(x.l, 26)
            val h52 = Ind.highest(x.h, 52); val l52 = Ind.lowest(x.l, 52)
            fun top(i: Int): Double { val j = i - 26; return max((h9[j] + l9[j] + h26[j] + l26[j]) / 4.0, (h52[j] + l52[j]) / 2.0) }
            fun bottom(i: Int): Double { val j = i - 26; return min((h9[j] + l9[j] + h26[j] + l26[j]) / 4.0, (h52[j] + l52[j]) / 2.0) }
            val buy = x.flags(); val sell = x.flags()
            for (i in 80 until x.n) {
                buy[i] = x.c[i] > top(i) && x.c[i - 1] <= top(i - 1)
                sell[i] = x.c[i] < bottom(i) && x.c[i - 1] >= bottom(i - 1)
            }
            x.result(buy, sell, 80, emptyList())
        },
        S(59, "Chandelier Exit Flip", "ATR trailing stop (22, x3) flipping side.") { x ->
            val ch = Ind2.chandelier(x.h, x.l, x.c)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) { buy[i] = ch.up[i] && !ch.up[i - 1]; sell[i] = !ch.up[i] && ch.up[i - 1] }
            x.result(buy, sell, 40, emptyList())
        },
        S(60, "Z-Score Mean Reversion", "Price 2 standard deviations away from its 20 average tends to come back.") { x -> x.levels(Ind2.zscore(x.c, 20), -2.0, 2.0, 25) },
        S(61, "Elder Ray", "Bear power turning up in an uptrend (buy), bull power turning down in a downtrend (sell).") { x ->
            val e = Ind.ema(x.c, 13)
            val bull = DoubleArray(x.n) { x.h[it] - e[it] }; val bear = DoubleArray(x.n) { x.l[it] - e[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = e[i] > e[i - 1] && bear[i] < 0 && bear[i] > bear[i - 1] && bear[i - 1] <= bear[i - 2]
                sell[i] = e[i] < e[i - 1] && bull[i] > 0 && bull[i] < bull[i - 1] && bull[i - 1] >= bull[i - 2]
            }
            x.result(buy, sell, 30, listOf(Overlay("EMA 13", e, AMBER)))
        },
        S(62, "Coppock Curve", "Long-term momentum curve crossing zero.") { x ->
            val a = Ind2.roc(x.c, 14); val b = Ind2.roc(x.c, 11)
            x.zero(Ind2.wma(DoubleArray(x.n) { a[it] + b[it] }, 10), 40)
        },
        S(63, "Ultimate Oscillator", "Three timeframes in one oscillator. Buy leaving 30, sell leaving 70.") { x -> x.levels(Ind2.ultimate(x.h, x.l, x.c), 30.0, 70.0, 35) },
        S(64, "Engulfing Candle", "A candle that fully covers the previous one, against the short trend.") { x ->
            val e = Ind.ema(x.c, 20)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                buy[i] = x.c[i - 1] < x.o[i - 1] && x.c[i] > x.o[i] && x.o[i] <= x.c[i - 1] && x.c[i] >= x.o[i - 1] && x.c[i] < e[i]
                sell[i] = x.c[i - 1] > x.o[i - 1] && x.c[i] < x.o[i] && x.o[i] >= x.c[i - 1] && x.c[i] <= x.o[i - 1] && x.c[i] > e[i]
            }
            x.result(buy, sell, 25, emptyList())
        },
        S(65, "Hammer / Shooting Star", "Long wick candle showing a rejection after a move.") { x ->
            val e = Ind.ema(x.c, 20)
            val buy = x.flags(); val sell = x.flags()
            for (i in 1 until x.n) {
                val body = abs(x.c[i] - x.o[i]); val range = x.h[i] - x.l[i]
                if (range <= 0.0) continue
                val lowW = min(x.o[i], x.c[i]) - x.l[i]; val upW = x.h[i] - max(x.o[i], x.c[i])
                val b = max(body, range * 0.05)
                buy[i] = lowW >= 2 * b && upW <= range * 0.15 && x.c[i] < e[i]
                sell[i] = upW >= 2 * b && lowW <= range * 0.15 && x.c[i] > e[i]
            }
            x.result(buy, sell, 25, emptyList())
        },
        S(66, "Morning / Evening Star", "Three candle reversal pattern.") { x ->
            val e = Ind.ema(x.c, 20)
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                val b2 = abs(x.c[i - 2] - x.o[i - 2]); val r2 = x.h[i - 2] - x.l[i - 2]
                val small = abs(x.c[i - 1] - x.o[i - 1]) < 0.35 * b2
                val mid = (x.o[i - 2] + x.c[i - 2]) / 2
                buy[i] = x.c[i - 2] < x.o[i - 2] && b2 > 0.5 * r2 && small && x.c[i] > x.o[i] && x.c[i] > mid && x.c[i - 2] < e[i - 2]
                sell[i] = x.c[i - 2] > x.o[i - 2] && b2 > 0.5 * r2 && small && x.c[i] < x.o[i] && x.c[i] < mid && x.c[i - 2] > e[i - 2]
            }
            x.result(buy, sell, 25, emptyList())
        },
        S(67, "Three Soldiers / Three Crows", "Three strong candles in a row in one direction.") { x ->
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                buy[i] = (i - 2..i).all { x.c[it] > x.o[it] } && x.c[i] > x.c[i - 1] && x.c[i - 1] > x.c[i - 2] &&
                    x.o[i] < x.c[i - 1] && x.o[i - 1] < x.c[i - 2] && x.o[i] > x.o[i - 1] && x.o[i - 1] > x.o[i - 2]
                sell[i] = (i - 2..i).all { x.c[it] < x.o[it] } && x.c[i] < x.c[i - 1] && x.c[i - 1] < x.c[i - 2] &&
                    x.o[i] > x.c[i - 1] && x.o[i - 1] > x.c[i - 2] && x.o[i] < x.o[i - 1] && x.o[i - 1] < x.o[i - 2]
            }
            x.result(buy, sell, 20, emptyList())
        },
        S(68, "Inside Bar Breakout", "A small candle inside the previous one, then a breakout.") { x ->
            val buy = x.flags(); val sell = x.flags()
            for (i in 2 until x.n) {
                val inside = x.h[i - 1] < x.h[i - 2] && x.l[i - 1] > x.l[i - 2]
                buy[i] = inside && x.c[i] > x.h[i - 1]
                sell[i] = inside && x.c[i] < x.l[i - 1]
            }
            x.result(buy, sell, 20, emptyList())
        },
        S(69, "Volume Spike Breakout", "Volume above 3x the average with a strong candle: big money moving.") { x ->
            val va = Ind.sma(x.v, 20)
            val buy = x.flags(); val sell = x.flags()
            for (i in 21 until x.n) {
                val spike = x.v[i] > 3 * va[i - 1]
                val body = abs(x.c[i] - x.o[i]); val range = x.h[i] - x.l[i]
                val strong = range > 0 && body > 0.5 * range
                buy[i] = spike && strong && x.c[i] > x.o[i]
                sell[i] = spike && strong && x.c[i] < x.o[i]
            }
            x.result(buy, sell, 25, emptyList())
        },
        S(70, "NR7 Breakout", "The narrowest candle of the last 7, then a breakout of its range.") { x ->
            val rng = DoubleArray(x.n) { x.h[it] - x.l[it] }
            val buy = x.flags(); val sell = x.flags()
            for (i in 8 until x.n) {
                var narrowest = true
                for (j in i - 7..i - 2) if (rng[j] < rng[i - 1]) { narrowest = false; break }
                buy[i] = narrowest && x.c[i] > x.h[i - 1]
                sell[i] = narrowest && x.c[i] < x.l[i - 1]
            }
            x.result(buy, sell, 20, emptyList())
        },
    )
}
