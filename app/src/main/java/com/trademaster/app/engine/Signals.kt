package com.trademaster.app.engine

enum class Side { BUY, SELL }

enum class Outcome { TP, SL, OPEN }

/** One trade idea: enter at [entry] (close of the signal candle), exit at [tp] or [sl]. */
data class Signal(
    val index: Int,
    val time: Long,
    val side: Side,
    val entry: Double,
    val tp: Double,
    val sl: Double,
)

/** A line drawn on the price chart. [values] has one value per candle, NaN where nothing is drawn. */
class Overlay(val label: String, val values: DoubleArray, val color: Long)

class StrategyResult(val signals: List<Signal>, val overlays: List<Overlay>)

interface Strategy {
    val id: Int
    val name: String
    val about: String
    fun run(candles: List<Candle>): StrategyResult
}

class Summary(val total: Int, val tp: Int, val sl: Int, val open: Int) {
    /** Share of finished trades that hit the take profit first. */
    val winRate: Double get() = if (tp + sl == 0) 0.0 else tp * 100.0 / (tp + sl)
}

object Signals {
    /** Risk:reward used for every strategy: stop = 1.5 x ATR, target = 2 x stop. */
    const val SL_ATR = 1.5
    const val REWARD_RISK = 2.0
    const val MIN_GAP = 5

    fun outcome(candles: List<Candle>, s: Signal, maxBars: Int = 120): Outcome {
        val end = minOf(candles.size, s.index + 1 + maxBars)
        for (j in s.index + 1 until end) {
            val k = candles[j]
            val slHit = if (s.side == Side.BUY) k.low <= s.sl else k.high >= s.sl
            val tpHit = if (s.side == Side.BUY) k.high >= s.tp else k.low <= s.tp
            // If both are touched in one candle we cannot know the order, so count the loss.
            if (slHit) return Outcome.SL
            if (tpHit) return Outcome.TP
        }
        return Outcome.OPEN
    }

    fun summarize(candles: List<Candle>, signals: List<Signal>): Summary {
        var tp = 0
        var sl = 0
        var open = 0
        for (s in signals) when (outcome(candles, s)) {
            Outcome.TP -> tp++
            Outcome.SL -> sl++
            Outcome.OPEN -> open++
        }
        return Summary(signals.size, tp, sl, open)
    }
}
