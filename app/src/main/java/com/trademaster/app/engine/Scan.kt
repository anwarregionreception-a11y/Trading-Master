package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.roundToInt

enum class ScanStatus { OPEN, TP, SL, EXPIRED }

/**
 * A signal found by the scanner. [time] is the open time of the closed candle it was found on; the entry is that candle's close.
 * Stop = 1.5 x ATR, target = 2 x the stop distance, the same rule the strategies use.
 */
data class ScanSignal(
    val id: String,
    val symbol: String,
    val interval: String,
    val side: Side,
    val entry: Double,
    val tp: Double,
    val sl: Double,
    /** Share of the indicator points that agree, 0..100. This is NOT a win probability. */
    val confirm: Int,
    val time: Long,
    val found: Long,
    val followed: Boolean = false,
    val status: ScanStatus = ScanStatus.OPEN,
    val closedAt: Long = 0L,
    /** How many of the strategies that voted agreed, how many voted, how many were asked. */
    val agree: Int = 0,
    val voters: Int = 0,
    val panel: Int = 0,
    val who: String = "",
)

class ScanStats(val total: Int, val tp: Int, val sl: Int, val open: Int, val expired: Int) {
    val finished get() = tp + sl
    /** Of the signals that reached a target or a stop. Null until at least one has finished. */
    val hitRate: Double? get() = if (finished == 0) null else tp * 100.0 / finished
}

object Scan {
    val intervalMs = mapOf("1m" to 60_000L, "5m" to 300_000L, "15m" to 900_000L)
    const val EXPIRE_BARS = 120

    fun make(a: TfAnalysis, symbol: String, now: Long): ScanSignal? {
        if (!a.dataOk || a.maxScore <= 0 || a.atr.isNaN() || a.atr <= 0.0) return null
        val buy = when (a.bias) { Bias.BULLISH -> true; Bias.BEARISH -> false; else -> return null }
        val step = intervalMs[a.interval] ?: return null
        if (now - a.candleTime > 3 * step) return null // too old to act on
        val risk = a.atr * Signals.SL_ATR
        val e = a.price
        return ScanSignal(
            id = "$symbol|${a.interval}|${a.candleTime}", symbol = symbol, interval = a.interval,
            side = if (buy) Side.BUY else Side.SELL, entry = e,
            tp = if (buy) e + risk * Signals.REWARD_RISK else e - risk * Signals.REWARD_RISK,
            sl = if (buy) e - risk else e + risk,
            confirm = (abs(a.score) * 100.0 / a.maxScore).roundToInt().coerceIn(0, 100),
            time = a.candleTime, found = now,
        )
    }

    /** A signal from the strategy vote. Same stop and target rule as everywhere else. */
    fun fromVote(symbol: String, interval: String, side: Side, v: Vote, now: Long): ScanSignal? {
        val step = intervalMs[interval] ?: return null
        if (v.atr.isNaN() || v.atr <= 0.0 || v.voters == 0) return null
        if (now - v.time > 3 * step) return null
        val buy = side == Side.BUY
        val agree = if (buy) v.buy else v.sell
        val risk = v.atr * Signals.SL_ATR
        val e = v.price
        return ScanSignal(
            id = "$symbol|$interval|${v.time}", symbol = symbol, interval = interval, side = side, entry = e,
            tp = if (buy) e + risk * Signals.REWARD_RISK else e - risk * Signals.REWARD_RISK,
            sl = if (buy) e - risk else e + risk,
            confirm = (agree * 100.0 / v.voters).roundToInt().coerceIn(0, 100),
            time = v.time, found = now, agree = agree, voters = v.voters, panel = v.panel,
            who = (if (buy) v.buyNames else v.sellNames).take(4).joinToString(", "),
        )
    }

    /** Feeds a price range to an open signal. If both levels are touched together the stop counts (we cannot know the order). */
    fun apply(s: ScanSignal, high: Double, low: Double, now: Long): ScanSignal {
        if (s.status != ScanStatus.OPEN) return s
        val buy = s.side == Side.BUY
        val hitSl = if (buy) low <= s.sl else high >= s.sl
        val hitTp = if (buy) high >= s.tp else low <= s.tp
        return when {
            hitSl -> s.copy(status = ScanStatus.SL, closedAt = now)
            hitTp -> s.copy(status = ScanStatus.TP, closedAt = now)
            now > s.time + (intervalMs[s.interval] ?: 60_000L) * (EXPIRE_BARS + 1) -> s.copy(status = ScanStatus.EXPIRED, closedAt = now)
            else -> s
        }
    }

    fun stats(list: List<ScanSignal>) = ScanStats(
        list.size, list.count { it.status == ScanStatus.TP }, list.count { it.status == ScanStatus.SL },
        list.count { it.status == ScanStatus.OPEN }, list.count { it.status == ScanStatus.EXPIRED },
    )
}
