package com.trademaster.app.engine

import com.trademaster.app.data.FuturesCandle
import com.trademaster.app.data.FuturesContract
import com.trademaster.app.data.FuturesMarketFacts
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class FuturesSide { LONG, SHORT }
enum class FuturesState { SIGNAL, WAIT, ERROR }

data class FuturesSignal(
    val symbol: String, val side: FuturesSide, val entry: Double, val stop: Double, val target: Double,
    val rr: Double, val leverage: Int, val confirmations: List<String>, val reasons: List<String>,
    val strategyStates: Map<String, String>, val price: Double, val quoteVolume: Double, val candleTime: Long,
    val fundingRate: Double? = null, val openInterest: Double? = null, val spreadPct: Double? = null,
)
data class FuturesScanRow(val contract: FuturesContract, val state: FuturesState, val signal: FuturesSignal? = null, val note: String = "")
data class FuturesScanResult(val rows: List<FuturesScanRow>, val scanned: Int, val total: Int, val errors: Int, val finishedAt: Long)

object FuturesAnalyzer {
    private fun ema(values: List<Double>, period: Int): Double {
        if (values.size < period) return Double.NaN
        val alpha = 2.0 / (period + 1.0)
        var value = values.take(period).average()
        for (v in values.drop(period)) value = alpha * v + (1.0 - alpha) * value
        return value
    }
    private fun atr(c: List<FuturesCandle>, period: Int = 14): Double {
        if (c.size < period + 1) return Double.NaN
        val tr = c.drop(1).mapIndexed { i, x ->
            val prev = c[i].close
            max(x.high - x.low, max(abs(x.high - prev), abs(x.low - prev)))
        }
        return tr.takeLast(period).average()
    }
    private fun averageVolume(c: List<FuturesCandle>, period: Int = 20): Double =
        c.takeLast(period + 1).dropLast(1).map { it.volume }.average()

    private fun pivots(c: List<FuturesCandle>, high: Boolean): List<Double> {
        if (c.size < 9) return emptyList()
        val out = ArrayList<Double>()
        for (i in max(3, c.size - 100) until c.size - 3) {
            val v = if (high) c[i].high else c[i].low
            val neighbours = (i - 3..i + 3).filter { it != i }.map { if (high) c[it].high else c[it].low }
            if (if (high) neighbours.all { v >= it } else neighbours.all { v <= it }) out.add(v)
        }
        return out
    }

    fun analyze(contract: FuturesContract, fourHour: List<FuturesCandle>, oneHour: List<FuturesCandle>,
                fifteenMin: List<FuturesCandle>, facts: FuturesMarketFacts? = null): FuturesScanRow {
        if (fourHour.size < 205 || oneHour.size < 60 || fifteenMin.size < 60)
            return FuturesScanRow(contract, FuturesState.WAIT, note = "Not enough closed-candle history")
        val closes4 = fourHour.map { it.close }
        val last4 = fourHour.last()
        val e20 = ema(closes4, 20); val e50 = ema(closes4, 50); val e200 = ema(closes4, 200)
        val bullish = last4.close > e20 && e20 > e50 && e50 > e200
        val bearish = last4.close < e20 && e20 < e50 && e50 < e200
        val trend = when { bullish -> "BULLISH"; bearish -> "BEARISH"; else -> "MIXED" }
        if (!bullish && !bearish) return FuturesScanRow(contract, FuturesState.WAIT, note = "4H trend / EMA 20-50-200 alignment is mixed")

        val supportPivots = pivots(oneHour, false); val resistancePivots = pivots(oneHour, true)
        if (supportPivots.isEmpty() || resistancePivots.isEmpty())
            return FuturesScanRow(contract, FuturesState.WAIT, note = "1H support/resistance not established")
        val oneAtr = atr(oneHour)
        val support = supportPivots.lastOrNull { it < oneHour.last().close } ?: supportPivots.minOrNull()!!
        val resistance = resistancePivots.lastOrNull { it > oneHour.last().close } ?: resistancePivots.maxOrNull()!!
        val zone = max(oneAtr * 0.25, oneHour.last().close * 0.001)
        val c15 = fifteenMin; val last = c15.last(); val previous = c15[c15.lastIndex - 1]
        val atr15 = atr(c15)
        if (atr15.isNaN() || atr15 <= 0.0 || oneAtr.isNaN())
            return FuturesScanRow(contract, FuturesState.WAIT, note = "ATR unavailable")
        val volAvg = averageVolume(c15)
        val volumeConfirmed = volAvg > 0 && last.volume >= volAvg * 1.3
        val bullCandle = last.close > last.open && last.close > previous.high
        val bearCandle = last.close < last.open && last.close < previous.low
        val breakoutLong = last.close > resistance + zone * 0.15 && previous.close <= resistance + zone * 0.15
        val breakoutShort = last.close < support - zone * 0.15 && previous.close >= support - zone * 0.15
        val ema15 = ema(c15.map { it.close }, 20)
        val pullbackLong = bullish && last.low <= max(support + zone, ema15 + atr15 * 0.2) &&
            last.close > last.open && last.close > previous.close
        val pullbackShort = bearish && last.high >= min(resistance - zone, ema15 - atr15 * 0.2) &&
            last.close < last.open && last.close < previous.close
        val doubleBottom = supportPivots.size >= 2 && abs(supportPivots.takeLast(2).last() - supportPivots.takeLast(2).first()) <= oneAtr * 0.6
        val doubleTop = resistancePivots.size >= 2 && abs(resistancePivots.takeLast(2).last() - resistancePivots.takeLast(2).first()) <= oneAtr * 0.6
        val isLong = bullish && (breakoutLong || pullbackLong) && volumeConfirmed
        val isShort = bearish && (breakoutShort || pullbackShort) && volumeConfirmed
        if (!isLong && !isShort) {
            val why = when {
                !volumeConfirmed -> "Waiting for 15m volume confirmation"
                bullish && !breakoutLong && !pullbackLong -> "Bullish trend; waiting for breakout or pullback"
                bearish && !breakoutShort && !pullbackShort -> "Bearish trend; waiting for breakout or pullback"
                else -> "Entry conditions not aligned"
            }
            return FuturesScanRow(contract, FuturesState.WAIT, note = why)
        }
        val side = if (isLong) FuturesSide.LONG else FuturesSide.SHORT
        val entry = last.close
        val structural = if (isLong) min(last.low, support) else max(last.high, resistance)
        val stop = if (isLong) structural - atr15 * 0.2 else structural + atr15 * 0.2
        val risk = abs(entry - stop)
        if (risk <= 0.0 || risk / entry > 0.04)
            return FuturesScanRow(contract, FuturesState.WAIT, note = "Structural stop is too wide or invalid")
        // Conservative planning allowance: 0.16% round-trip fees + slippage estimate.
        // Actual costs vary by VIP tier, maker/taker execution and market conditions.
        val estimatedRoundTripCost = entry * 0.0016
        val targetDistance = 2.0 * (risk + estimatedRoundTripCost) + estimatedRoundTripCost
        val target = if (isLong) entry + targetDistance else entry - targetDistance
        val netRr = (targetDistance - estimatedRoundTripCost) / (risk + estimatedRoundTripCost)
        if (netRr < 2.0) return FuturesScanRow(contract, FuturesState.WAIT, note = "Net reward/risk after estimated costs is below 1:2")
        val strategy = linkedMapOf(
            "Trend following" to "CONFIRMED", "Moving averages" to "CONFIRMED",
            "Support / resistance" to "CONFIRMED",
            "Breakout" to (if (if (isLong) breakoutLong else breakoutShort) "CONFIRMED" else "NOT CONFIRMED"),
            "Pullback" to (if (if (isLong) pullbackLong else pullbackShort) "CONFIRMED" else "NOT CONFIRMED"),
            "Volume" to "CONFIRMED",
            "Chart pattern" to (if (if (isLong) doubleBottom else doubleTop) "WATCH" else "NOT CONFIRMED"),
            "Spread trading" to "WATCHLIST ONLY",
        )
        val reasons = listOf(
            "4H regime is " + trend + ": EMA 20, 50 and 200 are aligned.",
            "1H structure levels: support " + support.fmt() + ", resistance " + resistance.fmt() + ".",
            if (isLong) (if (breakoutLong) "15m closed above 1H resistance (breakout confirmation)." else "15m pullback held the trend area and closed bullish.")
            else (if (breakoutShort) "15m closed below 1H support (breakdown confirmation)." else "15m pullback rejected the trend area and closed bearish."),
            "15m volume is " + (last.volume / volAvg).fmt() + "x its prior 20-candle average.",
            "Stop is beyond structural invalidation with an ATR buffer; target is at least 1:2 after an estimated 0.16% round-trip cost allowance.",
        )
        val spreadPct = facts?.let { if (it.bid > 0 && it.ask > 0) (it.ask - it.bid) / ((it.ask + it.bid) / 2.0) * 100.0 else null }
        val signal = FuturesSignal(contract.symbol, side, entry, stop, target, netRr, 1,
            listOf("4H trend", "1H structure", "15m trigger", "Volume"), reasons, strategy,
            contract.lastPrice, contract.quoteVolume, last.openTime, facts?.fundingRate, facts?.openInterest, spreadPct)
        return FuturesScanRow(contract, FuturesState.SIGNAL, signal, "Closed candles only")
    }

    private fun Double.fmt(): String = String.format(java.util.Locale.US, "%.6f", this).trimEnd('0').trimEnd('.')
}
