package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleValidationTest {
    private fun candle(i: Int, volume: Double = 0.0) =
        Candle(1_700_000_000_000L + i * 300_000L, 100.0, 102.0, 98.0, 101.0, volume)

    @Test fun acceptsValidForexCandlesWithoutVolume() {
        val result = CandleValidation.validate(List(10) { candle(it) }, "5m")
        assertTrue(result.valid)
        assertTrue(result.warnings.any { it.contains("Volume is unavailable") })
    }

    @Test fun rejectsDuplicateAndOutOfOrderTimestamps() {
        val result = CandleValidation.validate(listOf(candle(0), candle(1), candle(1)), "5m")
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("chronological order") })
    }

    @Test fun rejectsImpossibleOhlc() {
        val bad = candle(0).copy(high = 99.0)
        val result = CandleValidation.validate(listOf(bad), "5m")
        assertFalse(result.valid)
    }

    @Test fun warnsAboutGapsAndRejectsStaleData() {
        val gap = CandleValidation.validate(listOf(candle(0), candle(3)), "5m")
        assertTrue(gap.valid)
        assertEquals(2, gap.gaps)
        val stale = CandleValidation.validate(listOf(candle(0)), "5m", nowMs = 1_700_000_000_000L + 2_000_000L)
        assertFalse(stale.valid)
    }
}
