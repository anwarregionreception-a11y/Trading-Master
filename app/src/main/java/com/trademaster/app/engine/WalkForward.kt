package com.trademaster.app.engine

/**
 * Rolling walk-forward evaluation. Every training and test run receives only the candles available
 * at that point in time; no strategy is selected using a later fold's data.
 */
data class WalkForwardFold(
    val trainStart: Int,
    val trainEndExclusive: Int,
    val testStart: Int,
    val testEndExclusive: Int,
    val selectedStrategyIds: List<Int>,
    val trainingExpectancyR: Double?,
    val outOfSample: BtStats,
)

data class WalkForwardReport(
    val folds: List<WalkForwardFold>,
    val aggregateOutOfSample: BtStats,
    val selectedStrategyIds: List<Int>,
    val baselineOutOfSample: BtStats,
) {
    val hasEnoughEvidence: Boolean
        get() = folds.size >= 3 && aggregateOutOfSample.n >= 30
}

object WalkForward {
    const val DEFAULT_TRAIN_BARS = 1000
    const val DEFAULT_TEST_BARS = 250
    const val DEFAULT_TOP_STRATEGIES = 5
    const val MIN_TRAIN_TRADES = 10

    private data class Evaluated(val strategy: Strategy, val trades: List<BtTrade>, val score: Double)

    private fun evaluate(
        strategy: Strategy,
        candles: List<Candle>,
        from: Int,
        until: Int,
    ): Evaluated? {
        if (until - from <= Signals.MIN_GAP + 120) return null
        val signals = try { strategy.run(candles).signals } catch (_: Exception) { return null }
        val trades = ArrayList<BtTrade>()
        for (signal in signals) {
            if (signal.index < from || signal.index + 120 >= until) continue
            val outcome = Signals.outcome(candles, signal)
            val r = when (outcome) {
                Outcome.TP -> Signals.REWARD_RISK
                Outcome.SL -> -1.0
                Outcome.OPEN -> continue
            }
            trades.add(BtTrade(strategy.id, signal.index, signal.time, signal.side, r, outcome, 0, null))
        }
        if (trades.size < MIN_TRAIN_TRADES) return null
        val stats = Backtest.stats(trades)
        return Evaluated(strategy, trades, stats.qualityScore ?: Double.NEGATIVE_INFINITY)
    }

    /**
     * Uses a rolling training window followed by a strictly later test window.
     * Trades without a TP/SL resolution before the relevant window ends are excluded.
     */
    fun run(
        candles: List<Candle>,
        strategies: List<Strategy> = Strategies.all,
        trainBars: Int = DEFAULT_TRAIN_BARS,
        testBars: Int = DEFAULT_TEST_BARS,
        topStrategies: Int = DEFAULT_TOP_STRATEGIES,
    ): WalkForwardReport {
        require(trainBars > 120) { "Training window must be longer than the 120-bar outcome horizon." }
        require(testBars > 120) { "Test window must be longer than the 120-bar outcome horizon." }
        require(topStrategies > 0) { "At least one strategy must be selected." }
        require(strategies.isNotEmpty()) { "No strategies supplied." }
        if (candles.size < trainBars + testBars) {
            return WalkForwardReport(emptyList(), BtStats.EMPTY, emptyList(), BtStats.EMPTY)
        }

        val folds = ArrayList<WalkForwardFold>()
        val allOos = ArrayList<BtTrade>()
        val allBaseline = ArrayList<BtTrade>()
        val selectedIds = LinkedHashSet<Int>()
        var testStart = trainBars

        while (testStart + testBars <= candles.size) {
            val trainStart = (testStart - trainBars).coerceAtLeast(0)
            val testEnd = testStart + testBars

            // Prefix-only data ensures strategies cannot see future candles when generating signals.
            val trainingPrefix = candles.subList(0, testStart)
            val ranked = strategies.mapNotNull { evaluate(it, trainingPrefix, trainStart, testStart) }
                .sortedByDescending { it.score }
            val selected = ranked.take(topStrategies)
            val testPrefix = candles.subList(0, testEnd)
            val selectedTrades = selected.flatMap { item ->
                evaluate(item.strategy, testPrefix, testStart, testEnd)?.trades.orEmpty()
            }
            val baselineTrades = strategies.flatMap { strategy ->
                evaluate(strategy, testPrefix, testStart, testEnd)?.trades.orEmpty()
            }
            allOos.addAll(selectedTrades)
            allBaseline.addAll(baselineTrades)
            selected.forEach { selectedIds.add(it.strategy.id) }
            folds.add(
                WalkForwardFold(
                    trainStart, testStart, testStart, testEnd,
                    selected.map { it.strategy.id },
                    selected.map { it.trades.map { trade -> trade.r }.average() }.takeIf { it.isNotEmpty() }?.average(),
                    Backtest.stats(selectedTrades),
                )
            )
            testStart += testBars
        }

        return WalkForwardReport(
            folds,
            Backtest.stats(allOos),
            selectedIds.toList(),
            Backtest.stats(allBaseline),
        )
    }
}
