package com.trademaster.app.engine

import kotlin.math.abs

class QuickSignal(val code: String, val label: String, val up: Boolean, val price: Double, val score: Double, val reasons: List<String>, val time: Long)

/** Ranks pairs against each other for the Quick Signal window. Pure functions, no network. */
object QuickScan {
    /** Average % move of each currency over the last [bars] closed candles: a pair's base counts +, its quote counts -. */
    fun strength(data: Map<String, List<Candle>>, bars: Int = 30): Map<String, Double> {
        val sum = HashMap<String, Double>(); val n = HashMap<String, Int>()
        for ((code, c) in data) {
            if (code.length != 6 || c.size < bars + 1) continue
            val chg = (c.last().close - c[c.size - 1 - bars].close) / c[c.size - 1 - bars].close * 100.0
            val b = code.substring(0, 3); val q = code.substring(3)
            sum[b] = (sum[b] ?: 0.0) + chg; n[b] = (n[b] ?: 0) + 1
            sum[q] = (sum[q] ?: 0.0) - chg; n[q] = (n[q] ?: 0) + 1
        }
        return sum.mapValues { it.value / n.getValue(it.key) }
    }

    /**
     * Keeps pairs whose evidence says UP or DOWN, adds a small bonus when the stronger currency is on the side of the signal, and
     * returns them best first. A signal must still have a score of at least [minScore] in its own direction.
     */
    fun rank(results: Map<String, QxResult>, labels: Map<String, String>, str: Map<String, Double>, now: Long, minScore: Double = 0.25): List<QuickSignal> {
        val spread = str.values.maxOfOrNull { abs(it) } ?: 0.0
        val out = ArrayList<QuickSignal>()
        for ((code, r) in results) {
            if (r.verdict == QxVerdict.WAIT) continue
            val dir = if (r.verdict == QxVerdict.UP) 1 else -1
            val b = code.substring(0, 3); val q = code.substring(3)
            val diff = (str[b] ?: 0.0) - (str[q] ?: 0.0)
            val bonus = if (spread > 0) 0.15 * (diff / (2 * spread)).coerceIn(-1.0, 1.0) else 0.0
            val s = dir * (r.score + bonus)
            if (s < minScore) continue
            val why = ArrayList<String>()
            r.strategies.firstOrNull()?.let { why.add(it) }
            r.patterns.firstOrNull { !it.startsWith("no ") }?.let { why.add(it) }
            r.indicators.lastOrNull()?.let { why.add(it) }
            if (spread > 0 && abs(diff) > spread * 0.5) why.add("Currency strength: $b ${if (diff > 0) "stronger" else "weaker"} than $q (${if ((diff > 0) == (dir > 0)) "supports" else "against"} the signal)")
            out.add(QuickSignal(code, labels[code] ?: code, dir > 0, r.price, s, why, now))
        }
        return out.sortedByDescending { it.score }
    }
}
