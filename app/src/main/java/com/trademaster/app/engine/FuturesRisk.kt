package com.trademaster.app.engine

import kotlin.math.abs

/** Position sizing is based on stop distance and estimated round-trip costs, not leverage. */
data class FuturesRiskPlan(
    val equity: Double,
    val riskFraction: Double,
    val riskBudget: Double,
    val quantity: Double,
    val notional: Double,
    val estimatedRoundTripCost: Double,
    val marginAtThreeX: Double,
)

object FuturesRisk {
    const val DEFAULT_RISK_FRACTION = 0.005
    const val ESTIMATED_ROUND_TRIP_COST = 0.0016
    const val MAX_DEMO_LEVERAGE = 3

    fun calculate(
        equity: Double,
        entry: Double,
        stop: Double,
        riskFraction: Double = DEFAULT_RISK_FRACTION,
        costFraction: Double = ESTIMATED_ROUND_TRIP_COST,
    ): FuturesRiskPlan? {
        if (!equity.isFinite() || equity <= 0.0 || !entry.isFinite() || entry <= 0.0 ||
            !stop.isFinite() || stop <= 0.0 || !riskFraction.isFinite() ||
            riskFraction <= 0.0 || riskFraction > 0.02 ||
            !costFraction.isFinite() || costFraction < 0.0 || costFraction > 0.02) return null
        val distance = abs(entry - stop)
        if (distance <= 0.0 || distance >= entry) return null
        val riskBudget = equity * riskFraction
        val costPerUnit = entry * costFraction
        val quantity = riskBudget / (distance + costPerUnit)
        val notional = quantity * entry
        if (!quantity.isFinite() || !notional.isFinite() || quantity <= 0.0) return null
        return FuturesRiskPlan(
            equity, riskFraction, riskBudget, quantity, notional,
            quantity * costPerUnit, notional / MAX_DEMO_LEVERAGE,
        )
    }
}
