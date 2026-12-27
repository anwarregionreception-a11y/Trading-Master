package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class WalkForwardTest {
    private fun candles(n: Int): List<Candle> {
        var price = 100.0
        return List(n) { i ->
            val open = price
            price += sin(i / 9.0) * 0.6 + sin(i / 37.0) * 0.8
            Candle(1_700_000_000_000L + i * 300_000L, open, maxOf(open, price) + 0.5, minOf(open, price) - 0.5, price, 100.0)
        }
    }

    @Test fun insufficientHistoryReturnsEmptyReport() {
        val result = WalkForward.run(candles(300), Strategies.all, trainBars = 200, testBars = 150)
        assertTrue(result.folds.isEmpty())
        assertEquals(0, result.aggregateOutOfSample.n)
    }

    @Test fun foldsAreStrictlyChronologicalAndNonOverlapping() {
        val result = WalkForward.run(candles(1800), Strategies.all, trainBars = 600, testBars = 200)
        for (fold in result.folds) {
            assertTrue(fold.trainStart < fold.trainEndExclusive)
            assertEquals(fold.trainEndExclusive, fold.testStart)
            assertTrue(fold.testStart < fold.testEndExclusive)
            assertTrue(fold.selectedStrategyIds.size <= WalkForward.DEFAULT_TOP_STRATEGIES)
        }
        for (i in 1 until result.folds.size) {
            assertEquals(result.folds[i - 1].testEndExclusive, result.folds[i].trainEndExclusive)
        }
    }

    @Test fun reportsInsufficientEvidenceRatherThanClaimingRobustness() {
        val result = WalkForward.run(candles(1800), Strategies.all, trainBars = 600, testBars = 200)
        if (result.aggregateOutOfSample.n < 30 || result.folds.size < 3) assertFalse(result.hasEnoughEvidence)
    }
}
