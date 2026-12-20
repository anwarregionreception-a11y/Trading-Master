package com.trademaster.app.engine

class CoinRecord(val symbol: String, val tp: Int, val sl: Int)

/** Result of one strategy over many coins on the same past period. */
class StrategyRecord(val id: Int, val name: String, val signals: Int, val tp: Int, val sl: Int, val open: Int, val coins: List<CoinRecord>) {
    val finished get() = tp + sl
    /** Share of finished trades that hit TP first. */
    val tpRate: Double? get() = if (finished == 0) null else tp * 100.0 / finished
    /** Average result in R before fees: TP = +2R (reward:risk), SL = -1R. */
    val avgR: Double? get() = if (finished == 0) null else (tp * Signals.REWARD_RISK - sl) / finished
}

object Records {
    /** Needed to call a result a record rather than luck. Below this the row is marked as a small sample. */
    const val MIN_FINISHED = 30

    /** Runs every strategy on every coin's candles (closed candles only) and counts how each signal ended. */
    fun build(data: Map<String, List<Candle>>, progress: (Int, Int) -> Unit = { _, _ -> }): List<StrategyRecord> {
        val strategies = Strategies.all
        val tp = HashMap<Int, Int>(); val sl = HashMap<Int, Int>(); val op = HashMap<Int, Int>(); val sg = HashMap<Int, Int>()
        val per = HashMap<Int, ArrayList<CoinRecord>>()
        var done = 0
        for ((sym, c) in data) {
            progress(done++, data.size)
            if (c.size < 250) continue
            for (s in strategies) {
                val r = try { s.run(c) } catch (e: Exception) { continue }
                val sum = Signals.summarize(c, r.signals)
                sg[s.id] = (sg[s.id] ?: 0) + sum.total
                tp[s.id] = (tp[s.id] ?: 0) + sum.tp
                sl[s.id] = (sl[s.id] ?: 0) + sum.sl
                op[s.id] = (op[s.id] ?: 0) + sum.open
                per.getOrPut(s.id) { ArrayList() }.add(CoinRecord(sym, sum.tp, sum.sl))
            }
        }
        progress(data.size, data.size)
        return strategies.map { s ->
            StrategyRecord(s.id, s.name, sg[s.id] ?: 0, tp[s.id] ?: 0, sl[s.id] ?: 0, op[s.id] ?: 0, per[s.id].orEmpty().sortedByDescending { it.tp })
        }
    }
}
