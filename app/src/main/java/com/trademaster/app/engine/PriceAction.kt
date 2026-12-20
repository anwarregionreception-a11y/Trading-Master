package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Price zones and events. These ideas are popular but not proven, so every zone is labelled a hypothesis. */
class Zone(val kind: String, val low: Double, val high: Double, val index: Int, val touched: Boolean, val bullish: Boolean) {
    val hypothesis get() = true
}

class Level(val price: Double, val touches: Int, val support: Boolean)

class PriceActionReport(
    val structure: String,
    val events: List<String>,
    val levels: List<Level>,
    val zones: List<Zone>,
    val position: String,
    /** 0 (bottom of the recent range) to 100 (top). */
    val rangePct: Double,
)

object PriceAction {
    fun analyze(c: List<Candle>): PriceActionReport? {
        val n = c.size
        if (n < 120) return null
        val atr = ChartPatterns.atr(c)
        if (atr.isNaN() || atr <= 0) return null
        val pv = ChartPatterns.pivots(c, atr)
        val events = ArrayList<String>()
        val price = c.last().close

        // market structure from the last 4 swing points
        val highs = pv.filter { it.high }.takeLast(2)
        val lows = pv.filter { !it.high }.takeLast(2)
        var structure = "Not clear"
        if (highs.size == 2 && lows.size == 2) {
            val hh = highs[1].price > highs[0].price + 0.1 * atr; val lh = highs[1].price < highs[0].price - 0.1 * atr
            val hl = lows[1].price > lows[0].price + 0.1 * atr; val ll = lows[1].price < lows[0].price - 0.1 * atr
            structure = when {
                hh && hl -> "Uptrend: higher highs and higher lows"
                lh && ll -> "Downtrend: lower highs and lower lows"
                hh && ll -> "Expanding range: higher highs and lower lows"
                lh && hl -> "Contracting range: lower highs and higher lows"
                else -> "Sideways: swing points about level"
            }
            // break of structure / change of character on the last close
            val lastHigh = highs[1].price; val lastLow = lows[1].price
            if (price > lastHigh + 0.1 * atr) events.add(if (hh || hl) "Break of structure (up): close above the last swing high ${com.trademaster.app.data.fmtPrice(lastHigh)}" else "Change of character (up): close above the last lower high ${com.trademaster.app.data.fmtPrice(lastHigh)}")
            if (price < lastLow - 0.1 * atr) events.add(if (lh || ll) "Break of structure (down): close below the last swing low ${com.trademaster.app.data.fmtPrice(lastLow)}" else "Change of character (down): close below the last higher low ${com.trademaster.app.data.fmtPrice(lastLow)}")
        }

        // support and resistance: swing points that cluster within 0.5 ATR
        val levels = ArrayList<Level>()
        val sorted = pv.filter { it.i >= n - 200 }.sortedBy { it.price }
        var i = 0
        while (i < sorted.size) {
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1].price - sorted[i].price <= 0.5 * atr) j++
            val group = sorted.subList(i, j + 1)
            if (group.size >= 2) { val p = group.map { it.price }.average(); levels.add(Level(p, group.size, p < price)) }
            i = j + 1
        }
        val near = levels.filter { it.support }.sortedByDescending { it.price }.take(2) + levels.filter { !it.support }.sortedBy { it.price }.take(2)

        // zones
        val zones = ArrayList<Zone>()
        val from = n - 60
        // fair value gaps: a gap between candle i-2 and candle i that candle i-1 did not fill
        for (k in max(2, from) until n) {
            val a = c[k - 2]; val b = c[k]
            if (b.low > a.high && b.low - a.high >= 0.3 * atr) {
                val filled = (k + 1 until n).any { c[it].low <= a.high }
                if (!filled) zones.add(Zone("Fair value gap (bullish)", a.high, b.low, k - 1, (k + 1 until n).any { c[it].low < b.low }, true))
            }
            if (b.high < a.low && a.low - b.high >= 0.3 * atr) {
                val filled = (k + 1 until n).any { c[it].high >= a.low }
                if (!filled) zones.add(Zone("Fair value gap (bearish)", b.high, a.low, k - 1, (k + 1 until n).any { c[it].high > b.high }, false))
            }
        }
        // order blocks: the last opposite candle before a displacement of at least 1.5 ATR within 3 candles
        for (k in max(4, from) until n - 2) {
            val up = c[min(n - 1, k + 2)].close - c[k].open
            if (c[k].close < c[k].open && up >= 1.5 * atr && c[k + 1].close > c[k].high) {
                val mitigated = (k + 3 until n).any { c[it].close < c[k].low }
                if (!mitigated) zones.add(Zone("Order block (bullish)", c[k].low, c[k].high, k, (k + 3 until n).any { c[it].low <= c[k].high }, true))
            }
            val down = c[k].open - c[min(n - 1, k + 2)].close
            if (c[k].close > c[k].open && down >= 1.5 * atr && c[k + 1].close < c[k].low) {
                val mitigated = (k + 3 until n).any { c[it].close > c[k].high }
                if (!mitigated) zones.add(Zone("Order block (bearish)", c[k].low, c[k].high, k, (k + 3 until n).any { c[it].high >= c[k].low }, false))
            }
        }
        // supply and demand: a tight base followed by a strong move away
        for (k in max(3, from) until n - 1) {
            val base = c[k]
            val small = abs(base.close - base.open) <= 0.4 * (base.high - base.low).coerceAtLeast(1e-12) || base.high - base.low <= 0.6 * atr
            if (!small) continue
            val imp = c[k + 1]
            if (imp.close - imp.open >= 1.5 * atr && imp.close > base.high) {
                if ((k + 2 until n).none { c[it].close < base.low }) zones.add(Zone("Demand zone", base.low, base.high, k, (k + 2 until n).any { c[it].low <= base.high }, true))
            }
            if (imp.open - imp.close >= 1.5 * atr && imp.close < base.low) {
                if ((k + 2 until n).none { c[it].close > base.high }) zones.add(Zone("Supply zone", base.low, base.high, k, (k + 2 until n).any { c[it].high >= base.low }, false))
            }
        }

        // liquidity sweep: a wick past a recent swing point, then a close back inside, within the last 5 candles
        for (k in n - 5 until n) {
            val priorHigh = pv.lastOrNull { it.high && it.i < k - 3 }
            val priorLow = pv.lastOrNull { !it.high && it.i < k - 3 }
            if (priorHigh != null && c[k].high > priorHigh.price + 0.05 * atr && c[k].close < priorHigh.price) { events.add("Liquidity sweep (bearish): wick above ${com.trademaster.app.data.fmtPrice(priorHigh.price)}, closed back below"); break }
            if (priorLow != null && c[k].low < priorLow.price - 0.05 * atr && c[k].close > priorLow.price) { events.add("Liquidity sweep (bullish): wick below ${com.trademaster.app.data.fmtPrice(priorLow.price)}, closed back above"); break }
        }
        // false breakout and breakout retest around the nearest levels
        for (lv in levels) {
            val p = lv.price
            val last20 = c.subList(n - 20, n)
            val brokeUpAt = last20.indexOfFirst { it.close > p + 0.2 * atr }
            val brokeDownAt = last20.indexOfFirst { it.close < p - 0.2 * atr }
            if (brokeUpAt in 0..16 && price < p - 0.1 * atr) events.add("False breakout (up): closed above ${com.trademaster.app.data.fmtPrice(p)} then back below")
            if (brokeDownAt in 0..16 && price > p + 0.1 * atr) events.add("False breakout (down): closed below ${com.trademaster.app.data.fmtPrice(p)} then back above")
            if (brokeUpAt in 0..14 && price > p && last20.drop(brokeUpAt + 1).any { it.low <= p + 0.3 * atr } && price > p + 0.1 * atr) events.add("Breakout retest (bullish): price came back to ${com.trademaster.app.data.fmtPrice(p)} and held above")
            if (brokeDownAt in 0..14 && price < p && last20.drop(brokeDownAt + 1).any { it.high >= p - 0.3 * atr } && price < p - 0.1 * atr) events.add("Breakout retest (bearish): price came back to ${com.trademaster.app.data.fmtPrice(p)} and held below")
        }

        // premium / discount of the last 100 candles
        val hi = c.takeLast(100).maxOf { it.high }; val lo = c.takeLast(100).minOf { it.low }
        val pct = if (hi > lo) (price - lo) / (hi - lo) * 100 else 50.0
        val position = when { pct > 60 -> "Premium zone (upper part of the range)"; pct < 40 -> "Discount zone (lower part of the range)"; else -> "Near the middle of the range" }
        return PriceActionReport(structure, events.distinct(), near, zones.sortedByDescending { it.index }.take(8), position, pct)
    }
}
