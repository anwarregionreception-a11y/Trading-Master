package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayTraderTest {
    private val d0 = DayTrader.DAY * 20_000
    private fun c(slot: Int, o: Double, h: Double, l: Double, cl: Double, day: Int = 0) =
        Candle(d0 + day * DayTrader.DAY + slot * DayTrader.BAR, o, h, l, cl, 1.0)

    private fun range(day: Int = 0) = (0..2).map { c(it, 100.0, 101.0, 99.0, 100.0, day) }

    @Test fun waitingThenTriggered() {
        assertEquals(DayTrader.State.WAITING, DayTrader.setup(range() + c(3, 100.0, 101.5, 99.5, 100.5), 2.0).state)
        val s = DayTrader.setup(range() + c(3, 100.0, 102.2, 100.0, 102.0), 2.0)
        assertEquals(DayTrader.State.TRIGGERED, s.state)
        assertEquals(102.0, s.plan!!.entry, 1e-9)
        assertEquals(100.0, s.plan!!.stop, 1e-9)
        assertEquals(106.0, s.plan!!.target, 1e-9)
    }

    @Test fun stoppedSetupIsFinished() {
        val bars = range() + c(3, 100.0, 102.2, 100.0, 102.0) + c(4, 102.0, 102.0, 99.0, 99.5)
        assertEquals(DayTrader.State.FINISHED, DayTrader.setup(bars, 2.0).state)
    }

    @Test fun formingRange() {
        assertEquals(DayTrader.State.FORMING, DayTrader.setup(range().take(2), 2.0).state)
    }

    @Test fun sizeKeepsLossInsideLimit() {
        val s = DayTrader.size(102.0, 100.0, 50.0, 10_000.0, 0.001)
        assertNull(s.error)
        assertTrue(s.lossAtStop <= 50.0)
        assertTrue(s.lossAtStop > 49.9)
        val poor = DayTrader.size(102.0, 100.0, 50.0, 200.0, 0.001)
        assertTrue(poor.cost * 1.001 <= 200.0)
        assertNotNull(DayTrader.size(102.0, 103.0, 50.0, 200.0, 0.001).error)
    }

    @Test fun riskBlocks() {
        assertNull(DayTrader.riskCheck(50.0, 0.0, 150.0, 0, 3))
        assertNotNull(DayTrader.riskCheck(50.0, 120.0, 150.0, 1, 3))
        assertNotNull(DayTrader.riskCheck(50.0, 0.0, 150.0, 3, 3))
    }

    @Test fun replayOddsAddUp() {
        val history = ArrayList<Candle>()
        for (day in 0 until 12) for (s in 0 until DayTrader.SLOTS) {
            val up = (s + day) % 2 == 0
            history.add(c(s, 100.0, 100.6, 99.4, if (up) 100.2 else 99.8, day))
        }
        val plan = DayTrader.Plan(100.0, 99.0, 102.0, 10)
        val r = DayTrader.replay(history, plan, 100.0, 11, 2.0, 0.001, runs = 500)!!
        assertEquals(100.0, r.targetPct + r.stopPct + r.openPct, 1e-6)
        assertEquals(12, r.pastDays)
        assertNull(DayTrader.replay(history.take(100), plan, 100.0, 11, 2.0, 0.001))
    }
}
