package com.trademaster.app.engine

import kotlin.math.max

enum class InstrumentClass { CRYPTO, FOREX, OTHER }

data class FamilyEdge(
    val familyName: String,
    val resolved: Int,
    val wins: Int,
    val losses: Int,
    val expectancyR: Double,
    val reliability: Double,
    val multiplier: Double,
)

data class AdaptiveProfile(
    val instrumentClass: InstrumentClass,
    val families: Map<String, FamilyEdge>,
    val volumeAvailable: Boolean,
) {
    fun multiplier(familyName: String): Double =
        if (familyName == "Volume and money flow" && !volumeAvailable) 0.0
        else families[familyName]?.multiplier ?: 1.0

    val evidenceCount: Int get() = families.values.sumOf { it.resolved }
}

/**
 * Regime-aware adaptive weighting for the existing strategy families.
 *
 * It re-scores only completed historical signals. A signal is eligible only when its full
 * 120-candle outcome window is already present, preventing future leakage. The output is a
 * bounded ranking multiplier, NOT a win probability or a promise of future performance.
 */
object AdaptiveEngine {
    private const val OUTCOME_BARS = 120
    private const val PRIOR_WINS = 4.0
    private const val PRIOR_LOSSES = 8.0
    private const val MAX_SIGNALS_PER_STRATEGY = 80

    private val currencies = setOf(
        "USD", "EUR", "GBP", "JPY", "CHF", "AUD", "CAD", "NZD",
        "SEK", "NOK", "SGD", "HKD", "ZAR", "TRY", "MXN", "PLN", "THB", "INR",
    )

    fun instrumentClass(symbol: String): InstrumentClass {
        val code = symbol.uppercase().replace("/", "").replace("-", "").replace("_", "")
        if (code.length == 6 && code.substring(0, 3) in currencies && code.substring(3, 6) in currencies) {
            return InstrumentClass.FOREX
        }
        return if (code.endsWith("USDT") || code.endsWith("USD") || code.endsWith("BTC") ||
            code.endsWith("ETH") || code.endsWith("BNB")) InstrumentClass.CRYPTO else InstrumentClass.OTHER
    }

    fun evaluate(candles: List<Candle>, symbol: String): AdaptiveProfile {
        val instrument = instrumentClass(symbol)
        val volumeAvailable = candles.any { it.volume > 0.0 }
        val lastEligible = candles.size - OUTCOME_BARS - 1
        val firstEligible = max(0, lastEligible - 1_200)
        val edges = LinkedHashMap<String, FamilyEdge>()

        for (family in Families.all) {
            var wins = 0
            var losses = 0
            for (id in family.ids) {
                val strategy = Strategies.all.firstOrNull { it.id == id } ?: continue
                val signals = try {
                    strategy.run(candles).signals
                        .asSequence()
                        .filter { it.index in firstEligible..lastEligible }
                        .sortedByDescending { it.index }
                        .take(MAX_SIGNALS_PER_STRATEGY)
                        .toList()
                } catch (_: Exception) {
                    emptyList()
                }
                for (signal in signals) {
                    when (Signals.outcome(candles, signal, OUTCOME_BARS)) {
                        Outcome.TP -> wins++
                        Outcome.SL -> losses++
                        Outcome.OPEN -> Unit
                    }
                }
            }
            val resolved = wins + losses
            // A 4:8 beta prior is centred at the 1:2 reward/risk break-even hit rate (1/3).
            val posteriorWinRate = (wins + PRIOR_WINS) / (resolved + PRIOR_WINS + PRIOR_LOSSES)
            val expectancyR = 3.0 * posteriorWinRate - 1.0
            val reliability = resolved.toDouble() / (resolved + 12.0)
            val adjustedEdge = expectancyR * reliability
            val multiplier = (1.0 + adjustedEdge * 0.35).coerceIn(0.70, 1.30)
            edges[family.name] = FamilyEdge(
                family.name, resolved, wins, losses, expectancyR, reliability, multiplier,
            )
        }
        return AdaptiveProfile(instrument, edges, volumeAvailable)
    }
}
