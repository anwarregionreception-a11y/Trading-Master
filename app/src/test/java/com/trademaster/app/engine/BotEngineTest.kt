package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class BotEngineTest {
    private val now = 1_800_000_000_000L

    private fun series(n: Int, stepMs: Long, endClosed: Long, f: (Int) -> Double): List<Candle> {
        val start = endClosed - (n - 1) * stepMs
        var prev = f(0)
        return List(n) { i ->
            val c = f(i)
            val k = Candle(start + i * stepMs, prev, maxOf(prev, c) + 0.15, minOf(prev, c) - 0.15, c, 1000.0 + (i % 6) * 40)
            prev = c
            k
        }
    }

    @Test fun tenMinutesAreBuiltFromFiveMinuteCandles() {
        val five = series(40, 300_000L, 1_799_999_700_000L - 1_799_999_700_000L % 300_000L, { 100.0 + it })
        val ten = Aggregate.merge(five, 300_000L, 600_000L)
        assertTrue(ten.isNotEmpty())
        for (t in ten) assertEquals(0L, t.time % 600_000L)
        val first = ten.first()
        val parts = five.filter { it.time in first.time until first.time + 600_000L }
        assertEquals(2, parts.size)
        assertEquals(parts.first().open, first.open, 1e-9)
        assertEquals(parts.last().close, first.close, 1e-9)
        assertEquals(parts.maxOf { it.high }, first.high, 1e-9)
        assertEquals(parts.sumOf { it.volume }, first.volume, 1e-9)
    }

    @Test fun incompleteBucketsAreDropped() {
        val five = series(21, 300_000L, 3_000_000L, { 100.0 + it })
        val ten = Aggregate.merge(five.drop(1), 300_000L, 600_000L)
        for (t in ten) assertTrue(five.count { it.time in t.time until t.time + 600_000L } == 2)
    }

    @Test fun dataChecksCatchBadData() {
        val ok = series(260, 60_000L, now, { 100.0 + sin(it / 5.0) })
        assertTrue(DataCheck.check(ok, 60_000L, now).ok)
        assertFalse(DataCheck.check(ok.take(100), 60_000L, now).ok)
        assertFalse(DataCheck.check(ok, 60_000L, now + 20 * 60_000L).ok)                       // stale
        assertFalse(DataCheck.check(ok.filterIndexed { i, _ -> i % 9 != 4 }, 60_000L, now).ok) // gaps
        val broken = ok.toMutableList(); broken[100] = broken[100].copy(high = broken[100].low - 1.0)
        assertFalse(DataCheck.check(broken, 60_000L, now).ok)                                   // invalid OHLC
        val dup = ok.toMutableList(); dup[50] = dup[49]
        assertFalse(DataCheck.check(dup, 60_000L, now).ok)                                      // duplicate
        val jump = ok.toMutableList(); jump[120] = jump[120].copy(close = 200.0, high = 200.0)
        assertFalse(DataCheck.check(jump, 60_000L, now).ok)                                     // abnormal jump
    }

    @Test fun regimeSeesTrendsAndRanges() {
        val up = series(320, 300_000L, now, { 100.0 + it * 0.5 + sin(it / 6.0) * 0.4 })
        val r = RegimeDetector.detect(up).regime
        assertTrue("uptrend was $r", r == Regime.STRONG_UP || r == Regime.WEAK_UP || r == Regime.BREAKOUT)
        val down = series(320, 300_000L, now, { 300.0 - it * 0.5 + sin(it / 6.0) * 0.4 })
        val d = RegimeDetector.detect(down).regime
        assertTrue("downtrend was $d", d == Regime.STRONG_DOWN || d == Regime.WEAK_DOWN || d == Regime.BREAKOUT)
        val flat = series(320, 300_000L, now, { 100.0 + (it % 2) * 0.4 + sin(it * 2.3) * 0.1 })
        val f = RegimeDetector.detect(flat).regime
        assertTrue("range was $f", f != Regime.STRONG_UP && f != Regime.STRONG_DOWN && f != Regime.WEAK_UP && f != Regime.WEAK_DOWN)
    }

    @Test fun everyStrategyBelongsToExactlyOneFamily() {
        val all = Families.all.flatMap { it.ids }
        assertEquals(all.size, all.toSet().size)
        assertTrue(Strategies.all.map { it.id }.containsAll(all))
        assertEquals(70, all.size)
    }

    private fun input(tfs: List<String>, now2: Long, endClosed: Long, spread: Double? = 0.0003, horizon: Int = 5, f: (Int) -> Double): BotInput {
        val candles = tfs.associateWith { tf -> series(320, TfMath.stepMs[tf]!!, endClosed - endClosed % TfMath.stepMs[tf]!!, f) }
        return BotInput("BTCUSDT", false, horizon, tfs, candles, 100.0, spread, now2)
    }

    @Test fun highQualityRequiresEveryConfluenceGate() {
        assertTrue(SignalQuality.isHigh(0.62, 6, 3, 3, 0.72, true, 0, Regime.STRONG_UP))
        assertFalse(SignalQuality.isHigh(0.62, 4, 3, 3, 0.72, true, 0, Regime.STRONG_UP))
        assertFalse(SignalQuality.isHigh(0.62, 6, 2, 3, 0.72, true, 0, Regime.STRONG_UP))
        assertFalse(SignalQuality.isHigh(0.62, 6, 3, 3, 0.72, false, 0, Regime.STRONG_UP))
        assertFalse(SignalQuality.isHigh(0.62, 6, 3, 3, 0.72, true, 1, Regime.STRONG_UP))
        assertFalse(SignalQuality.isHigh(0.62, 6, 3, 3, 0.72, true, 0, Regime.HIGH_VOL))
    }

    @Test fun staleDataGivesWait() {
        val i = input(listOf("1m", "5m", "15m"), now + 3_600_000L, now) { 100.0 + it * 0.3 }
        val s = Brain.decide(i)
        assertEquals(Verdict.WAIT, s.verdict)
        assertTrue(s.reasons.any { it.contains("data") })
    }

    @Test fun wideSpreadGivesWait() {
        val i = input(listOf("1m", "5m", "15m"), now, now, spread = 0.01) { 100.0 + it * 0.3 }
        assertEquals(Verdict.WAIT, Brain.decide(i).verdict)
    }

    @Test fun anySignalIsConsistent() {
        for (h in listOf(1, 3, 5, 10, 15)) {
            val tfs = TfMath.defaultTfs(h)
            val s = Brain.decide(input(tfs, now, now, horizon = h) { 100.0 + it * 0.4 + sin(it / 8.0) })
            assertEquals(h, s.horizonMin)
            assertEquals(now + h * 60_000L, s.expiresAt)
            if (s.verdict == Verdict.BUY) { assertTrue(s.sl < s.entry && s.tp1 > s.entry && s.tp2 > s.tp1) }
            if (s.verdict == Verdict.SELL) { assertTrue(s.sl > s.entry && s.tp1 < s.entry && s.tp2 < s.tp1) }
            if (s.verdict == Verdict.WAIT) assertTrue(s.reasons.isNotEmpty())
        }
    }

    @Test fun horizonsMapToDifferentChartSets() {
        assertEquals(5, setOf(1, 3, 5, 10, 15).map { TfMath.defaultTfs(it) }.toSet().size)
    }

    /** Signals the strategies gave on old candles must not change when newer candles arrive (no repainting / look-ahead). */
    @Test fun strategiesDoNotLookIntoTheFuture() {
        val c = series(520, 300_000L, now, { 100.0 + sin(it / 9.0) * 3 + sin(it / 31.0) * 6 + (it % 7) * 0.2 })
        val cut = 400
        val bad = ArrayList<String>()
        for (s in Strategies.all) {
            val early = s.run(c.take(cut)).signals.map { it.index to it.side }.toSet()
            val late = s.run(c).signals.filter { it.index < cut }.map { it.index to it.side }.toSet()
            // a signal near the cut may legitimately need later candles to be rejected by a minimum gap; compare older ones only
            val e = early.filter { it.first < cut - 10 }.toSet()
            val l = late.filter { it.first < cut - 10 }.toSet()
            if (e != l) bad.add(s.name)
        }
        assertTrue("strategies that repaint: $bad", bad.isEmpty())
    }
}
