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

class Rank(val strategy: Strategy, val summary: Summary)

object Ranking {
    /** Best first: most take-profit hits, then best hit rate. Strategies with no finished trade are left out. */
    fun rank(candles: List<Candle>, strategies: List<Strategy>): List<Rank> =
        strategies.map { Rank(it, Signals.summarize(candles, it.run(candles).signals)) }
            .filter { it.summary.tp + it.summary.sl > 0 }
            .sortedWith(compareByDescending<Rank> { it.summary.tp }.thenByDescending { it.summary.winRate })
}
