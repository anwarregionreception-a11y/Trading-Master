package com.trademaster.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuturesRiskTest {
    @Test fun sizesPositionFromHalfPercentEquityRiskIncludingCosts() {
        val p = FuturesRisk.calculate(1000.0, 100.0, 95.0)!!
        assertEquals(5.0, p.riskBudget, 1e-9)
        assertTrue(p.quantity > 0.0)
        assertTrue(p.notional > 0.0)
        assertEquals(p.notional / 3.0, p.marginAtThreeX, 1e-9)
        assertEquals(0.16, p.estimatedRoundTripCost / p.notional * 100.0, 1e-9)
    }

    @Test fun rejectsInvalidInputsAndExcessiveRisk() {
        assertNull(FuturesRisk.calculate(0.0, 100.0, 95.0))
        assertNull(FuturesRisk.calculate(1000.0, 100.0, 100.0))
        assertNull(FuturesRisk.calculate(1000.0, 100.0, 95.0, 0.05))
        assertNull(FuturesRisk.calculate(1000.0, 100.0, 0.0))
    }
}
