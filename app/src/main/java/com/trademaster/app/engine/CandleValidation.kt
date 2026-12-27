package com.trademaster.app.engine

/**
 * Structural and freshness checks shared by Crypto and Forex data adapters.
 * Zero volume is permitted because many Forex quote feeds do not publish real traded volume.
 */
data class CandleValidationReport(
    val valid: Boolean,
    val checked: Int,
    val errors: List<String>,
    val warnings: List<String>,
    val gaps: Int,
)

object CandleValidation {
    private val intervalMs = mapOf(
        "1m" to 60_000L,
        "3m" to 180_000L,
        "5m" to 300_000L,
        "15m" to 900_000L,
        "30m" to 1_800_000L,
        "1h" to 3_600_000L,
        "2h" to 7_200_000L,
        "4h" to 14_400_000L,
        "6h" to 21_600_000L,
        "8h" to 28_800_000L,
        "12h" to 43_200_000L,
        "1d" to 86_400_000L,
        "3d" to 259_200_000L,
        "1w" to 604_800_000L,
    )

    fun validate(
        candles: List<Candle>,
        interval: String,
        nowMs: Long? = null,
        maxStaleIntervals: Int = 3,
    ): CandleValidationReport {
        val errors = ArrayList<String>()
        val warnings = ArrayList<String>()
        val step = intervalMs[interval]
        if (step == null) {
            errors.add("Unsupported candle interval: $interval")
            return CandleValidationReport(false, candles.size, errors, warnings, 0)
        }
        if (maxStaleIntervals < 1) errors.add("maxStaleIntervals must be at least 1")
        if (candles.isEmpty()) {
            errors.add("No candles received")
            return CandleValidationReport(false, 0, errors, warnings, 0)
        }

        var gaps = 0
        for (i in candles.indices) {
            val c = candles[i]
            if (c.time <= 0L) errors.add("Candle $i has an invalid timestamp")
            if (!c.open.isFinite() || !c.high.isFinite() || !c.low.isFinite() || !c.close.isFinite()) {
                errors.add("Candle $i contains a non-finite OHLC value")
            } else {
                if (c.open <= 0.0 || c.high <= 0.0 || c.low <= 0.0 || c.close <= 0.0) {
                    errors.add("Candle $i contains a non-positive OHLC price")
                }
                if (c.high < maxOf(c.open, c.close, c.low) || c.low > minOf(c.open, c.close, c.high)) {
                    errors.add("Candle $i has inconsistent high/low bounds")
                }
            }
            if (!c.volume.isFinite() || c.volume < 0.0) errors.add("Candle $i has invalid volume")
            if (i > 0) {
                val delta = c.time - candles[i - 1].time
                if (delta <= 0L) errors.add("Candles are duplicated or not in chronological order at index $i")
                else if (delta > step) gaps += ((delta - 1L) / step).toInt()
            }
        }
        if (gaps > 0) warnings.add("$gaps missing candle interval(s) detected")
        if (candles.all { it.volume == 0.0 }) {
            warnings.add("Volume is unavailable or zero; volume-dependent strategies must be disabled for this feed.")
        }
        if (nowMs != null && nowMs - candles.last().time > step * maxStaleIntervals) {
            errors.add("Latest candle is stale for interval $interval")
        }
        return CandleValidationReport(errors.isEmpty(), candles.size, errors.distinct(), warnings, gaps)
    }
}
