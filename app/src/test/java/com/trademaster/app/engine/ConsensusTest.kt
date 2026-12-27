package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class ConsensusTest {
    private fun vote(buy: Int, sell: Int) = Vote(buy, sell, 70, 100.0, 1.0, 0L, emptyList(), emptyList())

    @Test fun eightOfTenBuyingGivesBuy() {
        assertEquals(Side.BUY, Consensus.decide(vote(8, 2), 70, 5))
        assertEquals(Side.SELL, Consensus.decide(vote(1, 9), 90, 5))
    }

    @Test fun weakOrSplitVotesGiveNothing() {
        assertNull(Consensus.decide(vote(6, 4), 70, 5))
        assertNull(Consensus.decide(vote(5, 5), 50, 5))
    }

    @Test fun tooFewVotersGiveNothing() {
        assertNull(Consensus.decide(vote(3, 0), 60, 5))
    }

    @Test fun votingOnRealisticCandlesIsConsistent() {
        var seed = 99L
        fun rnd(): Double { seed = (seed * 1103515245L + 12345L) and 0x7fffffff; return seed / 2147483647.0 - 0.5 }
        var price = 100.0
        val candles = List(400) { i ->
            val o = price
            price = o + sin(i / 9.0) * 1.1 + rnd() * 1.4
            Candle(i * 60_000L, o, maxOf(o, price) + 0.4, minOf(o, price) - 0.4, price, 1000.0 + i % 7)
        }
        val v = Consensus.vote(candles, Strategies.all)
        assertNotNull(v)
        assertEquals(70, v!!.panel)
        assertTrue(v.buy + v.sell <= 70)
        assertEquals(v.buy, v.buyNames.size)
        assertTrue(v.atr > 0.0)
        assertNull(Consensus.vote(candles.take(50), Strategies.all))
    }

    @Test fun staleSignalsDoNotVoteAsCurrentOpinions() {
        val candles = List(400) { i ->
            val p = 100.0 + i * 0.01
            Candle(i * 60_000L, p, p + 0.2, p - 0.2, p + 0.05, 1000.0)
        }
        fun strategy(signalAge: Int) = object : Strategy {
            override val id = signalAge + 1
            override val name = "age-$signalAge"
            override val about = "test"
            override fun run(candles: List<Candle>): StrategyResult {
                val index = candles.lastIndex - signalAge
                val signal = Signal(index, candles[index].time, Side.BUY, candles[index].close,
                    candles[index].close + 2.0, candles[index].close - 1.0)
                return StrategyResult(listOf(signal), emptyList())
            }
        }

        val fresh = Consensus.vote(candles, listOf(strategy(0), strategy(1)))
        val stale = Consensus.vote(candles, listOf(strategy(3)))
        assertNotNull(fresh)
        assertEquals(2, fresh!!.buy)
        assertEquals(0, fresh.sell)
        assertNotNull(stale)
        assertEquals(0, stale!!.voters)
    }

    @Test fun signalFromVoteHasSameRiskRules() {
        val v = Vote(8, 1, 70, 100.0, 2.0, 1_000_000L, listOf("A", "B", "C", "D", "E"), emptyList())
        val s = Scan.fromVote("BTCUSDT", "5m", Side.BUY, v, 1_100_000L)!!
        assertEquals(97.0, s.sl, 1e-9)
        assertEquals(106.0, s.tp, 1e-9)
        assertEquals(89, s.confirm)
        assertEquals(8, s.agree); assertEquals(9, s.voters)
        assertEquals("A, B, C, D", s.who)
        assertNull(Scan.fromVote("BTCUSDT", "5m", Side.BUY, v, 9_000_000L))
    }
}
