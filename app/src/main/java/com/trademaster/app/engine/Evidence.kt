package com.trademaster.app.engine

/**
 * Plain-text evidence about one coin on its main chart. Shown for every verdict (also WAIT), so the user sees what is on the
 * chart even when the bot decides not to trade. It does not change the verdict or the score.
 */
object Evidence {
    private fun dirName(d: Int) = if (d > 0) "bullish" else if (d < 0) "bearish" else "neutral"

    fun lines(main: String, closed: List<Candle>, topStrategies: List<Pair<Int, String>>, noLeaderboard: Boolean, now: Long): List<String> {
        val out = ArrayList<String>()
        if (closed.size < 120) return out
        // candle patterns of the last 3 closed candles (all of them, with or without confirmation)
        val step = TfMath.stepMs[main] ?: 60_000L
        val forming = Candle(closed.last().time + step, closed.last().close, closed.last().close, closed.last().close, closed.last().close, 0.0)
        val a = try { Analyzer.analyze(main, closed + forming, now) } catch (e: Exception) { null }
        val cp = a?.patterns.orEmpty().filter { it.barsAgo <= 2 }
        out.add("CANDLE PATTERNS ON $main (last 3 candles)")
        if (cp.isEmpty()) out.add("none, for example no Three Black Crows or Three White Soldiers")
        for (p in cp) out.add("${p.name}: ${dirName(p.dir)}, ${if (p.confirmed) "confirmed by the next candle" else "not confirmed yet"}, ${p.barsAgo} candle(s) ago")
        // chart patterns
        val ch = try { ChartPatterns.detect(closed) } catch (e: Exception) { emptyList() }
        out.add("CHART PATTERNS ON $main")
        if (ch.isEmpty()) out.add("none clear right now")
        for (p in ch) out.add("${p.name}: ${if (p.status == PStatus.CONFIRMED) "CONFIRMED ${dirName(p.dir)}" else "forming"}")
        // top strategies from the user's Strategy Records leaderboard
        out.add("TOP STRATEGIES FROM YOUR STRATEGY RECORDS (signal in the last 3 candles on $main)")
        if (noLeaderboard) out.add("leaderboard is still building in the background (about 30 seconds). Scan again after it finishes.")
        else if (topStrategies.isEmpty()) out.add("no strategy has enough finished trades with a positive result yet")
        var buy = 0; var sell = 0
        for ((id, name) in topStrategies) {
            val s = try { Strategies.byId(id).run(closed).signals.lastOrNull { it.index >= closed.size - 3 } } catch (e: Exception) { null }
            if (s == null) out.add("$name: no signal now")
            else { if (s.side == Side.BUY) buy++ else sell++; out.add("$name: ${s.side}") }
        }
        if (topStrategies.isNotEmpty()) out.add("Top strategies now: $buy say BUY, $sell say SELL, ${topStrategies.size - buy - sell} have no signal. Past ranking, not a promise.")
        return out
    }
}
