package com.trademaster.app.engine

import kotlin.math.abs

/** Results of a set of trades measured in R (1R = the distance to the stop). All numbers are AFTER costs. */
class BtStats(
    val n: Int, val wins: Int, val losses: Int, val expired: Int,
    val avgR: Double, val profitFactor: Double?, val maxDrawdownR: Double, val avgHoldBars: Double,
) {
    /** TP rate among trades that reached a TP or SL; time-expired trades are reported separately. */
    val winRate: Double? get() = if (wins + losses == 0) null else wins * 100.0 / (wins + losses)
    /** Sample-adjusted expectancy penalized by drawdown; null when no completed trades exist. */
    val qualityScore: Double? get() {
        val completed = wins + losses
        if (completed == 0) return null
        val reliability = kotlin.math.sqrt(completed.toDouble() / (completed + 20.0))
        return avgR * reliability / (1.0 + maxDrawdownR / kotlin.math.sqrt(completed.toDouble()))
    }
    companion object { val EMPTY = BtStats(0, 0, 0, 0, 0.0, null, 0.0, 0.0) }
}

class BtTrade(val strategyId: Int, val index: Int, val time: Long, val side: Side, val r: Double, val outcome: Outcome, val hold: Int, val regime: Regime?)

class StratResult(val id: Int, val name: String, val family: String, val inSample: BtStats, val outOfSample: BtStats)

class BtResult(
    val symbol: String, val interval: String, val candles: Int, val fromTime: Long, val toTime: Long, val splitTime: Long,
    val costPct: Double, val strategies: List<StratResult>,
    val byRegime: Map<String, BtStats>, val byFamily: Map<String, BtStats>,
    /** Average out-of-sample result of the 10 highest-quality in-sample strategies, against the average of all. */
    val topPicksOos: Double?, val allOos: Double?, val totalTrades: Int,
    /** Chart pattern name to (in-sample, out-of-sample). Filled by [Backtest.runPatterns]. */
    val patterns: Map<String, Pair<BtStats, BtStats>> = emptyMap(),
)

object Backtest {
    const val EMBARGO = 120   // an in-sample trade must be finished before out-of-sample starts

    fun stats(trades: List<BtTrade>): BtStats {
        if (trades.isEmpty()) return BtStats.EMPTY
        val ordered = trades.sortedBy { it.index }
        var cum = 0.0; var peak = 0.0; var dd = 0.0
        for (t in ordered) { cum += t.r; peak = maxOf(peak, cum); dd = maxOf(dd, peak - cum) }
        val gain = trades.filter { it.r > 0 }.sumOf { it.r }
        val loss = trades.filter { it.r < 0 }.sumOf { -it.r }
        return BtStats(
            trades.size, trades.count { it.outcome == Outcome.TP }, trades.count { it.outcome == Outcome.SL }, trades.count { it.outcome == Outcome.OPEN },
            trades.sumOf { it.r } / trades.size, if (loss > 0) gain / loss else null, dd, trades.map { it.hold }.average(),
        )
    }

    private fun familyOf(id: Int) = Families.all.firstOrNull { id in it.ids }?.name ?: "Other"

    /**
     * Replays every strategy over the history. Signals are made from candles up to the signal candle only (checked by a test).
     * The first [split] share is "in-sample" (used to pick strategies); the rest is "out-of-sample" (only used to judge them).
     */
    fun run(
        symbol: String, interval: String, candles: List<Candle>, feeRate: Double, spread: Double, slippage: Double,
        split: Double = 0.6, progress: (Int, Int) -> Unit = { _, _ -> },
    ): BtResult {
        val n = candles.size
        val splitIdx = (n * split).toInt()
        val costFrac = 2 * feeRate + spread + 2 * slippage
        val regimeCache = HashMap<Int, Regime?>()
        fun regimeAt(i: Int): Regime? = regimeCache.getOrPut(i) {
            if (i < 220) null else try { RegimeDetector.detect(candles.subList(i - 219, i + 1)).regime } catch (e: Exception) { null }
        }
        val all = ArrayList<BtTrade>()
        val perStrat = ArrayList<Pair<Strategy, List<BtTrade>>>()
        for ((k, s) in Strategies.all.withIndex()) {
            progress(k + 1, Strategies.all.size)
            val trades = ArrayList<BtTrade>()
            for (sg in s.run(candles).signals) {
                if (sg.index + Signals.MIN_GAP >= n || sg.index < 60) continue
                val oc = Signals.outcome(candles, sg)
                val risk = abs(sg.entry - sg.sl)
                if (risk <= 0.0) continue
                val dir = if (sg.side == Side.BUY) 1.0 else -1.0
                val costR = costFrac * sg.entry / risk
                val gross: Double; val hold: Int
                when (oc) {
                    Outcome.TP -> { gross = Signals.REWARD_RISK; hold = holdBars(candles, sg, true) }
                    Outcome.SL -> { gross = -1.0; hold = holdBars(candles, sg, false) }
                    Outcome.OPEN -> {
                        val end = sg.index + 120
                        if (end >= n) continue                   // not finished yet: leave it out instead of guessing
                        gross = (candles[end].close - sg.entry) * dir / risk; hold = 120
                    }
                }
                trades.add(BtTrade(s.id, sg.index, sg.time, sg.side, gross - costR, oc, hold, null))
            }
            perStrat.add(s to trades)
            all.addAll(trades)
        }
        val results = perStrat.map { (s, tr) ->
            StratResult(s.id, s.name, familyOf(s.id), stats(tr.filter { it.index < splitIdx - EMBARGO }), stats(tr.filter { it.index >= splitIdx }))
        }
        val byRegime = all.groupBy { regimeAt(it.index)?.label ?: "Not enough history" }.mapValues { stats(it.value) }
        val byFamily = all.filter { it.index >= splitIdx }.groupBy { familyOf(it.strategyId) }.mapValues { stats(it.value) }
        val picks = results.filter { it.inSample.n >= 20 && it.outOfSample.n >= 5 }.sortedByDescending { it.inSample.qualityScore ?: Double.NEGATIVE_INFINITY }.take(10)
        val oosAll = results.filter { it.outOfSample.n >= 5 }
        return BtResult(
            symbol, interval, n, candles.first().time, candles.last().time, candles[splitIdx].time, costFrac * 100, results, byRegime, byFamily,
            if (picks.size >= 3) picks.map { it.outOfSample.avgR }.average() else null,
            if (oosAll.isNotEmpty()) oosAll.map { it.outOfSample.avgR }.average() else null,
            all.size,
        )
    }

    /**
     * Walks through the history and, at every second candle, runs the pattern detectors on the candles up to that point only.
     * A CONFIRMED pattern with a direction becomes a trade at that candle's close (same stop and target rule as the strategies).
     * The same pattern is not traded again for 30 candles.
     */
    fun runPatterns(
        candles: List<Candle>, feeRate: Double, spread: Double, slippage: Double, split: Double = 0.6, progress: (Int, Int) -> Unit = { _, _ -> },
    ): Map<String, Pair<BtStats, BtStats>> {
        val n = candles.size
        val splitIdx = (n * split).toInt()
        val costFrac = 2 * feeRate + spread + 2 * slippage
        val last = HashMap<String, Int>()
        val trades = HashMap<String, ArrayList<BtTrade>>()
        val total = (n - 150) / 2
        var done = 0
        var idx = 150
        while (idx < n - 1) {
            if (done % 50 == 0) progress(done, total)
            done++
            val window = candles.subList(maxOf(0, idx - 299), idx + 1)
            val found = try { ChartPatterns.detect(window) } catch (e: Exception) { emptyList() }
            for (p in found) {
                if (p.status != PStatus.CONFIRMED || p.dir == 0) continue
                val key = p.name
                if (idx - (last[key] ?: -1000) < 30) continue
                val atr = ChartPatterns.atr(window)
                if (atr.isNaN() || atr <= 0) continue
                last[key] = idx
                val buy = p.dir == 1
                val e = candles[idx].close
                val risk = atr * Signals.SL_ATR
                val sg = Signal(idx, candles[idx].time, if (buy) Side.BUY else Side.SELL, e, if (buy) e + risk * Signals.REWARD_RISK else e - risk * Signals.REWARD_RISK, if (buy) e - risk else e + risk)
                val oc = Signals.outcome(candles, sg)
                val costR = costFrac * e / risk
                val gross: Double
                when (oc) {
                    Outcome.TP -> gross = Signals.REWARD_RISK
                    Outcome.SL -> gross = -1.0
                    Outcome.OPEN -> { val end = idx + 120; if (end >= n) continue; gross = (candles[end].close - e) * (if (buy) 1.0 else -1.0) / risk }
                }
                trades.getOrPut(key) { ArrayList() }.add(BtTrade(0, idx, sg.time, sg.side, gross - costR, oc, holdBars(candles, sg, oc == Outcome.TP), null))
            }
            idx += 2
        }
        return trades.mapValues { (_, t) -> stats(t.filter { it.index < splitIdx - EMBARGO }) to stats(t.filter { it.index >= splitIdx }) }
    }

    private fun holdBars(c: List<Candle>, s: Signal, tp: Boolean): Int {
        for (j in s.index + 1 until minOf(c.size, s.index + 121)) {
            val k = c[j]
            val sl = if (s.side == Side.BUY) k.low <= s.sl else k.high >= s.sl
            val t = if (s.side == Side.BUY) k.high >= s.tp else k.low <= s.tp
            if (sl || (tp && t)) return j - s.index
        }
        return 120
    }
}
