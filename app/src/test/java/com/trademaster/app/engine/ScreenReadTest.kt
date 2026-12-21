package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReadTest {
    private val green = (255 shl 24) or (34 shl 16) or (197 shl 8) or 94
    private val red = (255 shl 24) or (217 shl 16) or (80 shl 8) or 58
    private val bg = (255 shl 24) or (11 shl 16) or (17 shl 8) or 24

    /** Draws candles: each is (open, close, high, low) in pixel rows, spaced 8 px apart with a 5 px body. */
    private fun render(cs: List<DoubleArray>, w: Int = 600, h: Int = 400): IntArray {
        val px = IntArray(w * h) { bg }
        for ((i, c) in cs.withIndex()) {
            val x = 10 + i * 8
            val col = if (c[1] < c[0]) green else red   // pixel rows grow downwards: close above open = up = green
            for (y in c[2].toInt()..c[3].toInt()) px[y * w + x + 2] = col
            val top = minOf(c[0], c[1]).toInt(); val bot = maxOf(c[0], c[1]).toInt()
            for (y in top..bot) for (xx in x..x + 4) px[y * w + xx] = col
        }
        return px
    }

    private fun rising(n: Int): List<DoubleArray> = List(n) { i -> val base = 350.0 - i * 4.0; doubleArrayOf(base, base - 3.0, base - 6.0, base + 3.0) }
    private fun falling(n: Int): List<DoubleArray> = List(n) { i -> val base = 100.0 + i * 4.0; doubleArrayOf(base, base + 3.0, base - 3.0, base + 6.0) }

    @Test fun findsEveryCandleAndTheirColour() {
        val cs = rising(40)
        val found = ScreenCandles.extract(render(cs), 600, 400, intArrayOf(0, 0, 600, 400))
        assertEquals(40, found.size)
        assertTrue(found.all { it.close > it.open })
        assertTrue(found.last().close > found.first().close)
    }

    @Test fun readsARisingChartAsNotDown() {
        val found = ScreenCandles.extract(render(rising(40)), 600, 400, intArrayOf(0, 0, 600, 400))
        val r = ScreenRead.analyze(found, "1m")
        assertTrue(r.verdict != QxVerdict.DOWN)
    }

    @Test fun readsAFallingChartAsNotUp() {
        val found = ScreenCandles.extract(render(falling(40)), 600, 400, intArrayOf(0, 0, 600, 400))
        assertEquals(40, found.size)
        val r = ScreenRead.analyze(found, "1m")
        assertTrue(r.verdict != QxVerdict.UP)
    }

    @Test fun tooFewCandlesGivesWait() {
        val found = ScreenCandles.extract(render(rising(10)), 600, 400, intArrayOf(0, 0, 600, 400))
        assertEquals(QxVerdict.WAIT, ScreenRead.analyze(found, "1m").verdict)
    }

    @Test fun emptyScreenFindsNothing() {
        assertTrue(ScreenCandles.extract(IntArray(600 * 400) { bg }, 600, 400, intArrayOf(0, 0, 600, 400)).isEmpty())
    }
}

class QuickScanTest {
    private fun cs(from: Double, to: Double, n: Int = 40) = List(n) { i -> val p = from + (to - from) * i / (n - 1); Candle(i * 60_000L, p, p, p, p, 0.0) }
    private fun res(v: QxVerdict, score: Double) = QxResult(v, 1.0, 1, "1m", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), 0, 4, "x", emptyList(), score)

    @org.junit.Test fun strengthMakesBaseStrongWhenPairRises() {
        val st = QuickScan.strength(mapOf("EURUSD" to cs(1.0, 1.01), "EURJPY" to cs(150.0, 151.5)))
        org.junit.Assert.assertTrue(st.getValue("EUR") > 0 && st.getValue("USD") < 0 && st.getValue("JPY") < 0)
    }

    @org.junit.Test fun waitAndWeakSignalsAreDropped() {
        val r = QuickScan.rank(mapOf("EURUSD" to res(QxVerdict.WAIT, 0.0), "GBPUSD" to res(QxVerdict.UP, 0.27), "AUDUSD" to res(QxVerdict.UP, 0.1)), emptyMap(), emptyMap(), 0L)
        org.junit.Assert.assertEquals(listOf("GBPUSD"), r.map { it.code })
    }

    @org.junit.Test fun strongerSignalComesFirstAndDirectionIsKept() {
        val r = QuickScan.rank(mapOf("EURUSD" to res(QxVerdict.DOWN, -0.6), "GBPUSD" to res(QxVerdict.UP, 0.4)), emptyMap(), emptyMap(), 0L)
        org.junit.Assert.assertEquals("EURUSD", r.first().code)
        org.junit.Assert.assertTrue(!r.first().up && r.last().up)
    }
}
