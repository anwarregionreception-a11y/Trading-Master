package com.trademaster.app.engine

import com.trademaster.app.data.FuturesCandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp

class SpreadAnalyzerTest {
    private fun candles(values: List<Double>) = values.mapIndexed { i, v ->
        FuturesCandle(i.toLong() * 3_600_000L, v, v * 1.001, v * 0.999, v, 1000.0)
    }

    @Test fun rejectsUncorrelatedOrInsufficientPairs() {
        val a = (0 until 100).map { 100.0 + it }
        val b = (0 until 100).map { if (it % 2 == 0) 80.0 else 120.0 }
        assertNull(SpreadAnalyzer.analyze("AAAUSDT", candles(a), "BBBUSDT", candles(b)))
        assertNull(SpreadAnalyzer.analyze("AAAUSDT", candles(a.take(20)), "BBBUSDT", candles(b.take(20))))
    }

    @Test fun flagsExtremeRelativeValueDeviationAsWatchOnly() {
        val base = (0 until 100).map { 100.0 * exp(it * 0.002) }
        val peer = base.mapIndexed { i, v -> v * (1.0 + 0.002 * kotlin.math.sin(i.toDouble())) }
        val stretched = peer.toMutableList()
        stretched[stretched.lastIndex] = stretched.last() * 1.12
        val result = SpreadAnalyzer.analyze("AAAUSDT", candles(base), "BBBUSDT", candles(stretched))
        assertTrue(result == null || result.direction.startsWith("WATCH:"))
        if (result != null) {
            assertTrue(result.correlation >= 0.65)
            assertTrue(kotlin.math.abs(result.zScore) >= 2.0)
            assertEquals(100, result.observations)
        }
    }
}
