package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveEngineTest {
    private fun candles(n: Int, volume: Double): List<Candle> {
        var previous = 1.0
        return List(n) { i ->
            val close = 1.0 + i * 0.0002
            val candle = Candle(
                time = 1_800_000_000_000L - (n - 1 - i) * 60_000L,
                open = previous,
                high = maxOf(previous, close) + 0.0001,
                low = minOf(previous, close) - 0.0001,
                close = close,
                volume = volume,
            )
            previous = close
            candle
        }
    }

    @Test fun identifiesCryptoAndForexSeparately() {
        assertEquals(InstrumentClass.CRYPTO, AdaptiveEngine.instrumentClass("BTCUSDT"))
        assertEquals(InstrumentClass.CRYPTO, AdaptiveEngine.instrumentClass("ETH-USD"))
        assertEquals(InstrumentClass.FOREX, AdaptiveEngine.instrumentClass("EUR/USD"))
        assertEquals(InstrumentClass.FOREX, AdaptiveEngine.instrumentClass("USDJPY"))
    }

    @Test fun insufficientHistoryKeepsNeutralWeightsAndDisablesMissingVolume() {
        val profile = AdaptiveEngine.evaluate(candles(120, 0.0), "EURUSD")
        assertEquals(InstrumentClass.FOREX, profile.instrumentClass)
        assertEquals(0, profile.evidenceCount)
        assertFalse(profile.volumeAvailable)
        for (family in Families.all) {
            val expected = if (family.name == "Volume and money flow") 0.0 else 1.0
            assertEquals(expected, profile.multiplier(family.name), 1e-9)
        }
    }

    @Test fun adaptiveMultipliersStayBounded() {
        val profile = AdaptiveEngine.evaluate(candles(420, 100.0), "BTCUSDT")
        assertEquals(InstrumentClass.CRYPTO, profile.instrumentClass)
        assertTrue(profile.families.values.all { it.multiplier in 0.70..1.30 })
        assertTrue(profile.families.values.all { it.expectancyR.isFinite() && it.reliability in 0.0..1.0 })
    }
}
