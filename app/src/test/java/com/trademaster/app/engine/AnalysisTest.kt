package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class AnalysisTest {
    private val step = 900_000L
    private fun candles(n: Int, drift: Double, endTime: Long): List<Candle> {
        var price = 100.0
        val start = endTime - (n - 1) * step
        return List(n) { i ->
            val open = price
            price = open + drift + sin(i / 7.0) * 0.3
            Candle(start + i * step, open, maxOf(open, price) + 0.2, minOf(open, price) - 0.2, price, 1000.0 + (i % 5) * 50)
        }
    }

    @Test fun tooFewCandlesGivesInsufficientData() {
        val now = 1_800_000_000_000L
        val a = Analyzer.analyze("15m", candles(80, 0.1, now), now)
        assertEquals(Bias.INSUFFICIENT, a.bias)
        assertFalse(a.dataOk)
    }

    @Test fun oldDataGivesInsufficientData() {
        val now = 1_800_000_000_000L
        val a = Analyzer.analyze("15m", candles(300, 0.1, now - 20 * step), now)
        assertEquals(Bias.INSUFFICIENT, a.bias)
    }

    @Test fun missingCandlesAreDetected() {
        val now = 1_800_000_000_000L
        val c = candles(300, 0.1, now).filterIndexed { i, _ -> i % 10 != 5 }
        assertEquals(Bias.INSUFFICIENT, Analyzer.analyze("15m", c, now).bias)
    }

    @Test fun steadyUptrendIsNeverBearish() {
        val now = 1_800_000_000_000L
        val a = Analyzer.analyze("15m", candles(320, 0.25, now + step), now)
        assertTrue(a.dataOk)
        assertTrue(a.bias == Bias.BULLISH || a.bias == Bias.NEUTRAL)
        assertEquals(1, a.trend)
        assertTrue(a.readings.isNotEmpty())
        assertTrue(a.score <= a.maxScore)
    }

    @Test fun steadyDowntrendIsNeverBullish() {
        val now = 1_800_000_000_000L
        val a = Analyzer.analyze("15m", candles(320, -0.1, now + step), now)
        assertTrue(a.bias == Bias.BEARISH || a.bias == Bias.NEUTRAL)
        assertEquals(-1, a.trend)
    }
}
