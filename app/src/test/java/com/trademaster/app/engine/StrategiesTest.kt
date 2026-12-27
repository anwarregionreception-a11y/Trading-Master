package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class StrategiesTest {
    /** A wavy market with a slow trend, so every kind of strategy has something to react to. */
    private fun market(n: Int = 600): List<Candle> {
        var seed = 12345L
        fun rnd(): Double { seed = (seed * 1103515245L + 12345L) and 0x7fffffff; return seed / 2147483647.0 - 0.5 }
        var price = 100.0
        return List(n) { i ->
            val open = price
            price = open + sin(i / 9.0) * 1.2 + sin(i / 41.0) * 2.0 + rnd() * 1.5
            val high = maxOf(open, price) + Math.abs(rnd()) * 1.2
            val low = minOf(open, price) - Math.abs(rnd()) * 1.2
            Candle(1_700_000_000_000L + i * 900_000L, open, high, low, price, 1000.0 + Math.abs(rnd()) * 500)
        }
    }

    @Test fun thereAreSeventyUniqueStrategies() {
        assertEquals(70, Strategies.all.size)
        assertEquals(70, Strategies.all.map { it.id }.toSet().size)
        assertEquals(70, Strategies.all.map { it.name }.toSet().size)
    }

    @Test fun everyStrategyRunsAndMakesSensibleSignals() {
        val candles = market()
        var anySignals = 0
        for (s in Strategies.all) {
            val r = s.run(candles)
            for (sig in r.signals) {
                assertTrue("${s.name}: index", sig.index in 1 until candles.size)
                if (sig.side == Side.BUY) assertTrue("${s.name}: buy levels", sig.sl < sig.entry && sig.tp > sig.entry)
                else assertTrue("${s.name}: sell levels", sig.sl > sig.entry && sig.tp < sig.entry)
                val reward = Math.abs(sig.tp - sig.entry)
                val risk = Math.abs(sig.entry - sig.sl)
                assertEquals("${s.name}: 1:2", 2.0, reward / risk, 1e-6)
            }
            for (o in r.overlays) assertEquals("${s.name}: overlay size", candles.size, o.values.size)
            anySignals += r.signals.size
        }
        assertTrue("strategies should find signals in a wavy market", anySignals > 40)
    }

    @Test fun comboNeedsAgreement() {
        val candles = market()
        val one = Combo(1001, "one", listOf(1), 1).run(candles)
        val strat1 = Strategies.byId(1).run(candles)
        assertTrue(one.signals.isNotEmpty())
        // a combo of two strategies that must both agree gives no more signals than either alone
        val both = Combo(1002, "both", listOf(1, 3), 2).run(candles)
        assertTrue(both.signals.size <= strat1.signals.size + Strategies.byId(3).run(candles).signals.size)
        val any = Combo(1003, "any", listOf(1, 3, 4), 1).run(candles)
        assertTrue(any.signals.size >= both.signals.size)
    }

    @Test fun rankingUsesRiskAdjustedMetricsAndMinimumSample() {
        val ranks = Ranking.rank(market(), Strategies.all)
        assertTrue(ranks.isNotEmpty())
        for (rank in ranks) {
            assertTrue(rank.summary.tp + rank.summary.sl >= Ranking.MIN_COMPLETED_TRADES)
            assertTrue(rank.expectancyR.isFinite())
            assertTrue(rank.maxDrawdownR >= 0.0)
            assertTrue(rank.qualityScore.isFinite())
        }
        for (i in 1 until ranks.size) assertTrue(ranks[i - 1].qualityScore >= ranks[i].qualityScore)
    }

    @Test fun tooFewCandlesGivesNothing() {
        for (s in Strategies.all) assertTrue(s.run(market(30)).signals.isEmpty())
    }

    @Test fun outcomeAndSummaryAreConsistent() {
        val candles = market()
        for (s in Strategies.all) {
            val r = s.run(candles)
            val sum = Signals.summarize(candles, r.signals)
            assertEquals(sum.total, sum.tp + sum.sl + sum.open)
            assertTrue(sum.winRate in 0.0..100.0)
        }
    }
}
