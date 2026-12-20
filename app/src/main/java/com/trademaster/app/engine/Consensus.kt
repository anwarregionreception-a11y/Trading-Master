package com.trademaster.app.engine

/** What a panel of strategies says about one coin right now. */
class Vote(
    val buy: Int,
    val sell: Int,
    val panel: Int,
    val price: Double,
    val atr: Double,
    /** Open time of the last closed candle. */
    val time: Long,
    val buyNames: List<String>,
    val sellNames: List<String>,
) {
    /** Strategies that currently have an opinion. The others stay silent. */
    val voters get() = buy + sell
}

/**
 * Asks every strategy of a panel for its latest opinion and counts them.
 * A strategy's opinion is the direction of its most recent signal within the last [WINDOW] closed candles.
 * No recent signal means it abstains.
 */
object Consensus {
    const val WINDOW = 6
    const val MIN_CANDLES = 120

    fun vote(closed: List<Candle>, panel: List<Strategy>): Vote? {
        val n = closed.size
        if (n < MIN_CANDLES) return null
        var buy = 0
        var sell = 0
        val bn = ArrayList<String>()
        val sn = ArrayList<String>()
        for (s in panel) {
            val sg = try { s.run(closed).signals.lastOrNull { it.index >= n - WINDOW } } catch (e: Exception) { null } ?: continue
            if (sg.side == Side.BUY) { buy++; bn.add(s.name) } else { sell++; sn.add(s.name) }
        }
        val h = DoubleArray(n) { closed[it].high }
        val l = DoubleArray(n) { closed[it].low }
        val c = DoubleArray(n) { closed[it].close }
        val atr = Ind.atr(h, l, c, 14)[n - 1]
        return Vote(buy, sell, panel.size, c[n - 1], atr, closed[n - 1].time, bn, sn)
    }

    /** BUY or SELL when at least [pct] percent of the strategies that voted agree and enough of them voted. */
    fun decide(v: Vote, pct: Int, minVoters: Int): Side? {
        if (v.voters < minVoters) return null
        val b = v.buy * 100.0 / v.voters
        val s = v.sell * 100.0 / v.voters
        return when {
            b >= pct && v.buy > v.sell -> Side.BUY
            s >= pct && v.sell > v.buy -> Side.SELL
            else -> null
        }
    }

    fun minVoters(panelSize: Int) = if (panelSize >= 50) 10 else 5
}
