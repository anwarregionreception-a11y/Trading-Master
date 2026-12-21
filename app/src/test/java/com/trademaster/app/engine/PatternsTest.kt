package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternsTest {
    private val t0 = 1_700_000_000_000L

    /** Flat start, then straight-line legs through the given (bars, price) points. */
    private fun path(vararg legs: Pair<Int, Double>, flat: Int = 130, base: Double = 100.0): List<Candle> {
        val closes = ArrayList<Double>()
        for (i in 0 until flat) closes.add(base + if (i % 2 == 0) 0.05 else -0.05)
        var p = base
        for ((bars, target) in legs) {
            for (b in 1..bars) closes.add(p + (target - p) * b / bars)
            p = target
        }
        var prev = closes[0]
        return closes.mapIndexed { i, c ->
            val k = Candle(t0 + i * 300_000L, prev, c + 0.05, c - 0.05, c, 1000.0)
            prev = c; k
        }
    }

    private fun mirrorOf(c: List<Candle>) = c.map { Candle(it.time, 200 - it.open, 200 - it.low, 200 - it.high, 200 - it.close, it.volume) }

    private val doubleTop = path(20 to 120.0, 15 to 105.0, 15 to 120.0, 20 to 100.0, 3 to 98.0)

    @Test fun findsDoubleTopAndItsMirror() {
        val a = ChartPatterns.detect(doubleTop).firstOrNull { it.name == "Double Top" }
        assertTrue("double top not found: ${ChartPatterns.detect(doubleTop).map { it.name }}", a != null)
        assertEquals(PStatus.CONFIRMED, a!!.status); assertEquals(-1, a.dir)
        assertTrue(a.target < a.level)
        val b = ChartPatterns.detect(mirrorOf(doubleTop)).firstOrNull { it.name == "Double Bottom" }
        assertTrue("double bottom not found", b != null)
        assertEquals(1, b!!.dir)
    }

    @Test fun doubleTopNotConfirmedBeforeTheNecklineBreaks() {
        val early = path(20 to 120.0, 15 to 105.0, 15 to 120.0, 6 to 114.0)
        val p = ChartPatterns.detect(early).firstOrNull { it.name == "Double Top" }
        assertTrue(p == null || p.status == PStatus.FORMING)
    }

    @Test fun findsHeadAndShoulders() {
        val c = path(12 to 112.0, 8 to 104.0, 16 to 120.0, 15 to 104.5, 8 to 112.5, 16 to 96.0, 3 to 95.0)
        val p = ChartPatterns.detect(c).firstOrNull { it.name == "Head and Shoulders" }
        assertTrue("H&S not found: ${ChartPatterns.detect(c).map { it.name }}", p != null)
        assertEquals(PStatus.CONFIRMED, p!!.status); assertEquals(-1, p.dir)
        val inv = ChartPatterns.detect(mirrorOf(c)).firstOrNull { it.name == "Inverse Head and Shoulders" }
        assertTrue(inv != null && inv.dir == 1)
    }

    @Test fun findsBullFlagAndBearFlag() {
        val c = path(8 to 125.0, 10 to 120.0, 3 to 127.5)
        val p = ChartPatterns.detect(c).firstOrNull { it.name == "Bull Flag" }
        assertTrue("bull flag not found: ${ChartPatterns.detect(c).map { it.name }}", p != null)
        assertEquals(1, p!!.dir)
        val bear = ChartPatterns.detect(mirrorOf(c)).firstOrNull { it.name == "Bear Flag" }
        assertTrue(bear != null && bear.dir == -1)
    }

    @Test fun parabolaFitIsExact() {
        val y = DoubleArray(60) { val x = it / 59.0; 3 * (x - 0.5) * (x - 0.5) + 1 }
        val q = ChartPatterns.quad(y)
        assertEquals(3.0, q[0], 1e-6)
        assertTrue(q[3] > 0.999)
    }

    @Test fun findsFairValueGapAndOrderBlock() {
        val c = ArrayList(path(flat = 130))
        var t = c.last().time
        fun add(o: Double, h: Double, l: Double, cl: Double) { t += 300_000L; c.add(Candle(t, o, h, l, cl, 1000.0)) }
        add(100.0, 100.3, 99.5, 99.6)     // last down candle: the order block
        add(99.6, 103.1, 99.5, 103.0)     // strong displacement
        add(103.0, 103.6, 102.9, 103.5)   // leaves a gap above the first candle's high
        repeat(6) { add(103.3, 103.6, 103.0, 103.4) }
        val pa = PriceAction.analyze(c)!!
        assertTrue("zones: ${pa.zones.map { it.kind }}", pa.zones.any { it.kind == "Fair value gap (bullish)" })
        assertTrue("zones: ${pa.zones.map { it.kind }}", pa.zones.any { it.kind == "Order block (bullish)" })
        assertTrue(pa.zones.all { it.hypothesis })
    }

    @Test fun filledGapIsNotReported() {
        val c = ArrayList(path(flat = 130))
        var t = c.last().time
        fun add(o: Double, h: Double, l: Double, cl: Double) { t += 300_000L; c.add(Candle(t, o, h, l, cl, 1000.0)) }
        add(100.0, 100.3, 99.9, 100.1); add(100.1, 103.1, 100.0, 103.0); add(103.0, 103.6, 102.9, 103.5)
        add(103.5, 103.6, 99.0, 100.0)    // falls back through the gap
        repeat(4) { add(100.0, 100.3, 99.8, 100.1) }
        val pa = PriceAction.analyze(c)!!
        assertTrue(pa.zones.none { it.kind == "Fair value gap (bullish)" })
    }

    @Test fun tooLittleDataGivesNothing() {
        assertTrue(ChartPatterns.detect(doubleTop.take(60)).isEmpty())
        assertEquals(null, PriceAction.analyze(doubleTop.take(60)))
    }
}

class QxSignalTest {
    private val t0 = 1_700_000_000_000L
    private fun series(n: Int, f: (Int) -> Double): List<Candle> {
        var prev = f(0)
        return List(n) { i -> val c = f(i); val k = Candle(t0 + i * 60_000L, prev, c + 0.05, c - 0.05, c, 0.0); prev = c; k }
    }

    @org.junit.Test fun oldDataGivesWaitNotASignal() {
        val c = series(300) { 100.0 + it * 0.1 }
        val r = QxSignal.read("1m", c, emptyList(), "5m", 5, t0 + 300 * 60_000L + 3_600_000L)
        org.junit.Assert.assertEquals(QxVerdict.WAIT, r.verdict)
    }

    @org.junit.Test fun tooFewCandlesGivesWait() {
        val c = series(100) { 100.0 + it * 0.1 }
        org.junit.Assert.assertEquals(QxVerdict.WAIT, QxSignal.read("1m", c, emptyList(), "5m", 5, t0 + 100 * 60_000L).verdict)
    }

    @org.junit.Test fun strongSteadyRiseIsNeverDown() {
        val c = series(320) { 100.0 + it * 0.1 }
        val r = QxSignal.read("1m", c, c, "5m", 5, t0 + 320 * 60_000L)
        org.junit.Assert.assertTrue(r.verdict != QxVerdict.DOWN)
    }
}
