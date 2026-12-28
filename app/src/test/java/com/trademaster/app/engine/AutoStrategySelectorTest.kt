package com.trademaster.app.engine

import org.junit.Assert.assertNull
import org.junit.Test

class AutoStrategySelectorTest {
    @Test
    fun insufficientHistoryDoesNotInventSelection() {
        val candles = List(100) { i ->
            Candle(i * 60_000L, 100.0, 101.0, 99.0, 100.0, 10.0)
        }
        assertNull(AutoStrategySelector.select(candles, "BTCUSDT", Strategies.all))
    }

    @Test
    fun emptyStrategySetDoesNotSelectAnything() {
        val candles = List(250) { i ->
            val close = 100.0 + i * 0.01
            Candle(i * 60_000L, close, close + 1.0, close - 1.0, close, 10.0)
        }
        assertNull(AutoStrategySelector.select(candles, "BTCUSDT", emptyList()))
    }
}
