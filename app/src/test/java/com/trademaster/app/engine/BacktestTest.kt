package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class BacktestTest {
    private fun market(n: Int): List<Candle> {
        var seed = 4242L
        fun rnd(): Double { seed = (seed * 1103515245L + 12345L) and 0x7fffffff; return seed / 2147483647.0 - 0.5 }
        var price = 100.0
        return List(n) { i ->
            val o = price
            price = o + sin(i / 11.0) * 0.9 + sin(i / 53.0) * 1.2 + rnd() * 1.2
            Candle(1_700_000_000_000L + i * 300_000L, o, maxOf(o, price) + Math.abs(rnd()) * 0.8, minOf(o, price) - Math.abs(rnd()) * 0.8, price, 1000.0 + Math.abs(rnd()) * 400)
        }
    }

    private val run by lazy { Backtest.run("TEST", "5m", market(1800), 0.001, 0.0003, 0.0002) }

    @Test fun producesTradesForManyStrategies() {
        assertTrue(run.totalTrades > 100)
        assertEquals(70, run.strategies.size)
        assertTrue(run.strategies.count { it.inSample.n + it.outOfSample.n > 0 } > 30)
    }

    @Test fun statsAreConsistent() {
        for (s in run.strategies) for (st in listOf(s.inSample, s.outOfSample)) {
            assertEquals(st.n, st.wins + st.losses + st.expired)
            assertTrue(st.maxDrawdownR >= 0.0)
        }
    }

    @Test fun costsReduceResults() {
        val free = Backtest.run("TEST", "5m", market(1800), 0.0, 0.0, 0.0)
        val costly = run
        val a = free.strategies.sumOf { it.outOfSample.avgR * it.outOfSample.n }
        val b = costly.strategies.sumOf { it.outOfSample.avgR * it.outOfSample.n }
        assertTrue("costs must lower total R ($a vs $b)", b < a)
    }

    @Test fun sameDataGivesSameResult() {
        val again = Backtest.run("TEST", "5m", market(1800), 0.001, 0.0003, 0.0002)
        assertEquals(run.totalTrades, again.totalTrades)
        for (i in run.strategies.indices) assertEquals(run.strategies[i].outOfSample.avgR, again.strategies[i].outOfSample.avgR, 1e-12)
    }

    @Test fun statsMathIsRight() {
        fun t(i: Int, r: Double, o: Outcome) = BtTrade(1, i, 0L, Side.BUY, r, o, 5, null)
        val st = Backtest.stats(listOf(t(1, 2.0, Outcome.TP), t(2, -1.0, Outcome.SL), t(3, -1.0, Outcome.SL), t(4, 2.0, Outcome.TP)))
        assertEquals(4, st.n); assertEquals(2, st.wins); assertEquals(2, st.losses)
        assertEquals(0.5, st.avgR, 1e-9)
        assertEquals(2.0, st.profitFactor!!, 1e-9)
        assertEquals(2.0, st.maxDrawdownR, 1e-9)
        assertEquals(50.0, st.winRate!!, 1e-9)
    }

    @Test fun expiredTradesAreExcludedFromCompletedTradeWinRate() {
        fun t(i: Int, r: Double, o: Outcome) = BtTrade(1, i, 0L, Side.BUY, r, o, 120, null)
        val st = Backtest.stats(listOf(
            t(1, 2.0, Outcome.TP),
            t(2, -1.0, Outcome.SL),
            t(3, -0.5, Outcome.OPEN),
        ))
        assertEquals(3, st.n)
        assertEquals(1, st.expired)
        assertEquals(50.0, st.winRate!!, 1e-9)
    }
}
