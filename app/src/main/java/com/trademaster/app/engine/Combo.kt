package com.trademaster.app.engine

/**
 * Several strategies voting together. A signal appears when at least [need] of the chosen strategies
 * gave the same direction within the last [window] candles.
 */
class Combo(
    override val id: Int,
    override val name: String,
    val ids: List<Int>,
    val need: Int,
    val window: Int = 3,
) : Strategy {
    override val about: String
        get() = ids.joinToString(" + ") { Strategies.byId(it).name } + ". Signal when $need agree within $window candles."

    override fun run(candles: List<Candle>): StrategyResult {
        val ctx = Ctx(candles)
        val n = candles.size
        if (n < 60 || ids.isEmpty()) return StrategyResult(emptyList(), emptyList())
        val results = ids.map { Strategies.byId(it).run(candles) }
        val buyVotes = Array(results.size) { BooleanArray(n) }
        val sellVotes = Array(results.size) { BooleanArray(n) }
        results.forEachIndexed { k, r ->
            for (s in r.signals) if (s.side == Side.BUY) buyVotes[k][s.index] = true else sellVotes[k][s.index] = true
        }
        fun votes(arr: Array<BooleanArray>, i: Int): Int {
            var count = 0
            for (k in arr.indices) {
                var hit = false
                for (j in maxOf(0, i - window + 1)..i) if (arr[k][j]) { hit = true; break }
                if (hit) count++
            }
            return count
        }
        val need = need.coerceIn(1, results.size)
        val buy = ctx.flags(); val sell = ctx.flags()
        var prevBuy = false
        var prevSell = false
        for (i in 0 until n) {
            val b = votes(buyVotes, i) >= need
            val s = votes(sellVotes, i) >= need
            buy[i] = b && !prevBuy && !s
            sell[i] = s && !prevSell && !b
            prevBuy = b
            prevSell = s
        }
        val overlays = results.flatMap { it.overlays }.take(4)
        return ctx.result(buy, sell, 30, overlays)
    }
}

class Rank(
    val strategy: Strategy,
    val summary: Summary,
    /** Mean realized reward in R per completed trade, before fees/spread/slippage. */
    val expectancyR: Double,
    val profitFactor: Double?,
    val maxDrawdownR: Double,
    /** Sample-size-adjusted expectancy penalized by drawdown; a ranking aid, not a forecast. */
    val qualityScore: Double,
)

object Ranking {
    const val MIN_COMPLETED_TRADES = 10

    /**
     * Ranks on realized expectancy, profit factor, drawdown and sample reliability.
     * Open/unresolved signals are excluded from the realized metrics. These are historical,
     * pre-cost signal statistics, not a live performance promise or a portfolio backtest.
     */
    fun rank(candles: List<Candle>, strategies: List<Strategy>): List<Rank> =
        strategies.mapNotNull { strategy ->
            val signals = try { strategy.run(candles).signals.sortedBy { it.index } } catch (_: Exception) { emptyList() }
            val summary = Signals.summarize(candles, signals)
            val completed = ArrayList<Double>()
            for (signal in signals) when (Signals.outcome(candles, signal)) {
                Outcome.TP -> completed.add(Signals.REWARD_RISK)
                Outcome.SL -> completed.add(-1.0)
                Outcome.OPEN -> Unit
            }
            if (completed.size < MIN_COMPLETED_TRADES) return@mapNotNull null
            var equity = 0.0
            var peak = 0.0
            var drawdown = 0.0
            for (r in completed) {
                equity += r
                peak = maxOf(peak, equity)
                drawdown = maxOf(drawdown, peak - equity)
            }
            val gains = completed.filter { it > 0.0 }.sum()
            val losses = completed.filter { it < 0.0 }.sumOf { -it }
            val expectancy = completed.average()
            val profitFactor = if (losses > 0.0) gains / losses else null
            val reliability = kotlin.math.sqrt(completed.size.toDouble() / (completed.size + 20.0))
            val quality = expectancy * reliability / (1.0 + drawdown / kotlin.math.sqrt(completed.size.toDouble()))
            Rank(strategy, summary, expectancy, profitFactor, drawdown, quality)
        }.sortedWith(
            compareByDescending<Rank> { it.qualityScore }
                .thenByDescending { it.expectancyR }
                .thenByDescending { it.profitFactor ?: Double.MAX_VALUE }
                .thenByDescending { it.summary.tp + it.summary.sl }
        )
}
