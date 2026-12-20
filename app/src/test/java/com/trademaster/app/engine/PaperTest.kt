package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTest {
    private fun open(acc: PaperAccount = PaperAccount(), m: Market = Market.FUTURES, d: Dir = Dir.LONG, lev: Int = 10, margin: Double = 1000.0,
                     price: Double = 100.0, tp: Double? = null, sl: Double? = null) =
        Paper.open(acc, "BTCUSDT", m, d, lev, margin, price, tp, sl, 1L, 1L)

    @Test fun openTakesMarginAndFee() {
        val r = open()
        val a = r.account!!
        // notional 10000, fee 0.04% = 4
        assertEquals(10_000.0 - 1000.0 - 4.0, a.balance, 1e-9)
        assertEquals(100.0, a.positions[0].qty, 1e-9)
    }

    @Test fun takeProfitPaysOutNetOfFees() {
        val a = open(tp = 110.0).account!!
        val b = Paper.tick(a, "BTCUSDT", 111.0, 100.0, 2L)
        assertTrue(b.positions.isEmpty())
        val t = b.history[0]
        assertEquals("TAKE PROFIT", t.reason)
        // gross 1000, fees 4 + 4.4
        assertEquals(1000.0 - 4.0 - 4.4, t.pnl, 1e-9)
        assertEquals(10_000.0 + t.pnl, b.balance, 1e-9)
    }

    @Test fun shortProfitsWhenPriceFalls() {
        val a = open(d = Dir.SHORT, tp = 90.0).account!!
        val b = Paper.tick(a, "BTCUSDT", 100.0, 89.0, 2L)
        assertTrue(b.history[0].pnl > 0)
    }

    @Test fun liquidationLosesTheWholeMargin() {
        val a = open(lev = 20).account!!
        val liq = a.positions[0].liq!!
        assertTrue(liq < 100.0 && liq > 94.0)
        val b = Paper.tick(a, "BTCUSDT", 100.0, liq - 0.01, 2L)
        assertEquals("LIQUIDATED", b.history[0].reason)
        assertEquals(10_000.0 - 1000.0 - 8.0, b.balance, 1e-9)
    }

    @Test fun stopLossIsCountedBeforeTargetInTheSameBar() {
        val a = open(tp = 105.0, sl = 98.0).account!!
        val b = Paper.tick(a, "BTCUSDT", 106.0, 97.0, 2L)
        assertEquals("STOP LOSS", b.history[0].reason)
    }

    @Test fun spotCannotShortOrUseLeverage() {
        assertNotNull(open(m = Market.SPOT, d = Dir.SHORT).error)
        val a = open(m = Market.SPOT, lev = 50, margin = 500.0).account!!
        assertEquals(1, a.positions[0].leverage)
        assertNull(a.positions[0].liq)
    }

    @Test fun badOrdersAreRefused() {
        assertNotNull(open(margin = 20_000.0).error)
        assertNotNull(open(tp = 90.0).error)
        assertNotNull(open(sl = 101.0).error)
        assertNotNull(open(lev = 10, sl = 80.0).error) // below liquidation
        assertNotNull(open(margin = 0.1, lev = 1).error)
    }

    @Test fun equityMatchesUnrealizedProfit() {
        val a = open().account!!
        val eq = a.equity(mapOf("BTCUSDT" to 101.0))
        assertEquals(10_000.0 - 4.0 + 100.0, eq, 1e-9)
    }
}
