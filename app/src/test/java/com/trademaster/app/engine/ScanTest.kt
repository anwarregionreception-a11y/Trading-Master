package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScanTest {
    private fun sig(side: Side = Side.BUY) = ScanSignal("id", "BTCUSDT", "5m", side, 100.0, if (side == Side.BUY) 106.0 else 94.0, if (side == Side.BUY) 97.0 else 103.0, 70, 1_000_000L, 1_000_000L)

    @Test fun buyHitsTarget() {
        assertEquals(ScanStatus.TP, Scan.apply(sig(), 106.5, 99.0, 2_000_000L).status)
    }

    @Test fun sellHitsStop() {
        assertEquals(ScanStatus.SL, Scan.apply(sig(Side.SELL), 103.5, 99.0, 2_000_000L).status)
    }

    @Test fun stopWinsWhenBothTouched() {
        assertEquals(ScanStatus.SL, Scan.apply(sig(), 107.0, 96.0, 2_000_000L).status)
    }

    @Test fun staysOpenInsideRangeAndExpiresLater() {
        assertEquals(ScanStatus.OPEN, Scan.apply(sig(), 101.0, 99.0, 1_100_000L).status)
        val late = 1_000_000L + 300_000L * 125
        assertEquals(ScanStatus.EXPIRED, Scan.apply(sig(), 101.0, 99.0, late).status)
    }

    @Test fun finishedSignalsDoNotChange() {
        val done = Scan.apply(sig(), 110.0, 100.0, 2_000_000L)
        assertEquals(ScanStatus.TP, Scan.apply(done, 120.0, 50.0, 3_000_000L).status)
    }

    @Test fun statsCountEverything() {
        val l = listOf(sig().copy(status = ScanStatus.TP), sig().copy(status = ScanStatus.TP), sig().copy(status = ScanStatus.SL), sig(), sig().copy(status = ScanStatus.EXPIRED))
        val st = Scan.stats(l)
        assertEquals(5, st.total); assertEquals(2, st.tp); assertEquals(1, st.sl); assertEquals(1, st.open); assertEquals(1, st.expired)
        assertEquals(66.666, st.hitRate!!, 0.01)
        assertNull(Scan.stats(listOf(sig())).hitRate)
    }

    @Test fun nothingMadeWhenDataBad() {
        val a = Analyzer.analyze("5m", emptyList(), 1L)
        assertNull(Scan.make(a, "BTCUSDT", 1L))
        assertNotNull(a)
    }
}
