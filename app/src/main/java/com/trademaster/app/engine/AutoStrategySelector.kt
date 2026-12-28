package com.trademaster.app.engine

/**
 * Selects one of the existing strategies for the currently opened instrument.
 * Only completed candles are used for selection and historical outcome scoring.
 * Scores are comparative ranking values, not win probabilities.
 */
data class AutoStrategyPick(
    val strategyId: Int,
    val strategyName: String,
    val score: Double,
    val signal: Signal?,
    val reason: String,
    val alternatives: List<String>,
)

object AutoStrategySelector {
    private const val MIN_CANDLES = 210
    private const val OUTCOME_BARS = 120
    private const val HISTORY_BARS = 500

    fun select(raw: List<Candle>, symbol: String, strategies: List<Strategy>): AutoStrategyPick? {
        val closed = if (raw.size > 1) raw.dropLast(1) else raw
        if (closed.size < MIN_CANDLES || strategies.isEmpty()) return null

        val regime = try { RegimeDetector.detect(closed) } catch (_: Exception) { return null }
        val adaptive = try { AdaptiveEngine.evaluate(closed, symbol) } catch (_: Exception) { null }
        val n = closed.size
        val historyStart = (n - HISTORY_BARS).coerceAtLeast(0)
        val eligibleEnd = n - OUTCOME_BARS - 1
        val familyById = Families.all.flatMap { family -> family.ids.map { it to family } }.toMap()

        data class Candidate(
            val strategy: Strategy,
            val score: Double,
            val signal: Signal?,
            val reason: String,
        )

        val candidates = strategies.mapNotNull { strategy ->
            val result = try { strategy.run(closed) } catch (_: Exception) { return@mapNotNull null }
            val recent = result.signals.lastOrNull { it.index >= n - 2 }
            var wins = 0
            var losses = 0
            if (eligibleEnd >= historyStart) {
                result.signals.asSequence()
                    .filter { it.index in historyStart..eligibleEnd }
                    .sortedByDescending { it.index }
                    .take(60)
                    .forEach { signal ->
                        when (Signals.outcome(closed, signal, OUTCOME_BARS)) {
                            Outcome.TP -> wins++
                            Outcome.SL -> losses++
                            Outcome.OPEN -> Unit
                        }
                    }
            }
            val resolved = wins + losses
            val posteriorWinRate = (wins + 4.0) / (resolved + 12.0)
            val expectancyR = 3.0 * posteriorWinRate - 1.0
            val reliability = resolved.toDouble() / (resolved + 12.0)
            val historyEdge = (expectancyR * reliability).coerceIn(-1.0, 1.0)
            val family = familyById[strategy.id]
            val regimeFit = family?.let { Families.fit(it.kind, regime.regime) } ?: 0.5
            val adaptiveWeight = family?.let { adaptive?.multiplier(it.name) ?: 1.0 } ?: 1.0
            val sideFit = when {
                recent == null -> 0.0
                regime.regime == Regime.STRONG_UP || regime.regime == Regime.WEAK_UP ->
                    if (recent.side == Side.BUY) 0.12 else -0.12
                regime.regime == Regime.STRONG_DOWN || regime.regime == Regime.WEAK_DOWN ->
                    if (recent.side == Side.SELL) 0.12 else -0.12
                else -> 0.0
            }
            val freshness = if (recent != null) 0.35 else 0.0
            val score = (0.50 + historyEdge * 0.25 + regimeFit * 0.20 +
                (adaptiveWeight - 1.0) * 0.10 + sideFit + freshness).coerceIn(0.0, 1.0)
            val reason = if (recent != null) {
                "Fresh ${recent.side.name} setup; regime: ${regime.regime.label}; ${resolved} completed historical outcomes."
            } else {
                "No fresh setup; best historical/regime fit only. Waiting for a new signal."
            }
            Candidate(strategy, score, recent, reason)
        }.sortedByDescending { it.score }

        val best = candidates.firstOrNull() ?: return null
        return AutoStrategyPick(
            best.strategy.id, best.strategy.name, best.score, best.signal, best.reason,
            candidates.drop(1).take(3).map { it.strategy.name },
        )
    }
}
