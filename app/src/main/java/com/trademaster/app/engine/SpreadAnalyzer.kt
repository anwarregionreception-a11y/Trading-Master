package com.trademaster.app.engine

import com.trademaster.app.data.FuturesCandle
import kotlin.math.ln
import kotlin.math.sqrt

/** Relative-value futures pair diagnostics. A WATCH is not an instruction to place either leg. */
data class SpreadWatch(
    val symbolA: String,
    val symbolB: String,
    val correlation: Double,
    val hedgeRatio: Double,
    val zScore: Double,
    val spreadNow: Double,
    val direction: String,
    val observations: Int,
)

object SpreadAnalyzer {
    fun analyze(
        symbolA: String, a: List<FuturesCandle>,
        symbolB: String, b: List<FuturesCandle>,
        window: Int = 100,
    ): SpreadWatch? {
        if (window < 30 || a.size < window || b.size < window) return null
        val aa = a.takeLast(window); val bb = b.takeLast(window)
        val aligned = aa.zip(bb).filter { (x, y) -> x.close > 0.0 && y.close > 0.0 }
        if (aligned.size < window * 0.9) return null
        val x = aligned.map { ln(it.first.close) }
        val y = aligned.map { ln(it.second.close) }
        val mx = x.average(); val my = y.average()
        val vx = x.sumOf { (it - mx) * (it - mx) }
        val vy = y.sumOf { (it - my) * (it - my) }
        if (vx <= 1e-12 || vy <= 1e-12) return null
        val covariance = x.indices.sumOf { (x[it] - mx) * (y[it] - my) }
        val correlation = covariance / sqrt(vx * vy)
        if (!correlation.isFinite() || correlation < 0.65) return null
        // Regress log(A) on log(B): residual is the normalized relative-value spread.
        val beta = covariance / vy
        if (!beta.isFinite() || beta <= 0.0) return null
        val residuals = x.indices.map { x[it] - (mx + beta * (y[it] - my)) }
        val mean = residuals.average()
        val variance = residuals.sumOf { (it - mean) * (it - mean) } / residuals.size
        val sd = sqrt(variance)
        if (sd <= 1e-8) return null
        val z = (residuals.last() - mean) / sd
        if (!z.isFinite() || kotlin.math.abs(z) < 2.0) return null
        return SpreadWatch(
            symbolA, symbolB, correlation, beta, z, residuals.last(),
            if (z < 0) "WATCH: LONG $symbolA / SHORT $symbolB" else "WATCH: SHORT $symbolA / LONG $symbolB",
            aligned.size,
        )
    }
}
