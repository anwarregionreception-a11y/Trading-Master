package com.trademaster.app.engine

import kotlin.math.abs

enum class QxVerdict { UP, DOWN, WAIT }

class QxResult(
    val verdict: QxVerdict, val price: Double, val expiryMin: Int, val interval: String,
    /** Plain-language lines. Each group is one kind of evidence. */
    val indicators: List<String>, val patterns: List<String>, val strategies: List<String>, val context: List<String>, val warnings: List<String>,
    val checks: Int, val checksTotal: Int, val headline: String,
    /** BUY range, SELL range and the entry range of the signal, as plain text lines. */
    val ranges: List<String> = emptyList(),
    /** Mixed evidence score from -1 (strong down) to +1 (strong up). Used to rank pairs against each other. */
    val score: Double = 0.0,
)

/**
 * Reads one chart (closed candles only) with three kinds of evidence and gives UP, DOWN or WAIT for a time-based trade.
 * It does not give a probability: no accuracy has been measured. WAIT is a valid answer and is common.
 */
object QxSignal {
    fun expiryInterval(expiryMin: Int) = when { expiryMin <= 2 -> "1m"; expiryMin <= 7 -> "5m"; else -> "15m" }
    fun higherInterval(i: String) = when (i) { "1m" -> "5m"; "5m" -> "15m"; else -> "1h" }

    private fun name(d: Int) = if (d > 0) "bullish" else if (d < 0) "bearish" else "neutral"

    fun read(main: String, c: List<Candle>, higher: List<Candle>, higherName: String, expiryMin: Int, now: Long): QxResult {
        val step = TfMath.stepMs[main] ?: 60_000L
        val warn = ArrayList<String>()
        if (c.size < Analyzer.MIN_CANDLES) return QxResult(QxVerdict.WAIT, c.lastOrNull()?.close ?: Double.NaN, expiryMin, main, emptyList(), emptyList(), emptyList(), emptyList(),
            listOf("Not enough candles (${c.size} of ${Analyzer.MIN_CANDLES})."), 0, 3, "WAIT: not enough data")
        if (now - c.last().time > 3 * step + 600_000L) return QxResult(QxVerdict.WAIT, c.last().close, expiryMin, main, emptyList(), emptyList(), emptyList(), emptyList(),
            listOf("The last candle is old. The market looks closed (weekend or holiday), so there is nothing live to read."), 0, 3, "WAIT: market closed")
        val forming = Candle(c.last().time + step, c.last().close, c.last().close, c.last().close, c.last().close, 0.0)
        val a = Analyzer.analyze(main, c + forming, now)

        // 1. indicators (RSI, MACD, EMA, Bollinger, Stochastic, VWAP... as read by the Analyzer)
        val ind = ArrayList<String>()
        val indScore = if (a.maxScore == 0) 0.0 else a.score.toDouble() / a.maxScore
        for (r in a.readings.filter { it.state != 0 }.take(8)) ind.add("${r.name}: ${r.value} (${name(r.state)})")
        ind.add("Indicator score ${a.score} of ${a.maxScore}: ${a.bias.label.lowercase()}")

        // 2. patterns: candle patterns of the last 3 candles plus chart patterns and price action
        val pat = ArrayList<String>()
        var patScore = 0.0
        for (p in a.patterns.filter { it.barsAgo <= 2 }) {
            pat.add("${p.name}: ${name(p.dir)}, ${if (p.confirmed) "confirmed" else "not confirmed"}")
            if (p.dir != 0) patScore += p.dir * (if (p.confirmed) 0.5 else 0.2)
        }
        val ch = try { ChartPatterns.detect(c) } catch (e: Exception) { emptyList() }
        for (p in ch) {
            pat.add("${p.name}: ${if (p.status == PStatus.CONFIRMED) "CONFIRMED ${name(p.dir)}" else "forming"}")
            if (p.status == PStatus.CONFIRMED) patScore += p.dir * 0.6
        }
        val pa = try { PriceAction.analyze(c) } catch (e: Exception) { null }
        val ctx = ArrayList<String>()
        if (pa != null) {
            ctx.add("Structure: ${pa.structure}. ${pa.position}.")
            for (e in pa.events.take(2)) ctx.add(e)
            val z = pa.zones.firstOrNull { c.last().close in it.low..it.high }
            if (z != null) { ctx.add("Price is inside a ${z.kind.lowercase()} (hypothesis)."); if (z.bullish) patScore += 0.2 else patScore -= 0.2 }
        }
        ctx.add("Support ${com.trademaster.app.data.fmtPrice(a.support)}, resistance ${com.trademaster.app.data.fmtPrice(a.resistance)}")
        if (pat.isEmpty()) pat.add("no candle or chart pattern right now")
        patScore = patScore.coerceIn(-1.0, 1.0)

        // 3. strategies
        val panel = Strategies.all
        val v = Consensus.vote(c, panel)
        val str = ArrayList<String>()
        var strScore = 0.0
        if (v == null) str.add("not enough data for the strategy vote")
        else {
            str.add("${v.buy} strategies say UP, ${v.sell} say DOWN, ${panel.size - v.voters} have no signal in the last ${Consensus.WINDOW} candles")
            if (v.voters >= Consensus.minVoters(panel.size)) strScore = (v.buy - v.sell).toDouble() / v.voters
            else str.add("fewer than ${Consensus.minVoters(panel.size)} strategies have an opinion: vote ignored")
        }

        // higher chart: trend filter
        val ha = if (higher.size >= Analyzer.MIN_CANDLES) Analyzer.analyze(higherName, higher + Candle(higher.last().time + (TfMath.stepMs[higherName] ?: 3_600_000L), higher.last().close, higher.last().close, higher.last().close, higher.last().close, 0.0), now) else null
        val hdir = ha?.trend ?: 0
        if (ha != null) ctx.add("Bigger chart $higherName trend: ${name(hdir)}")
        if (a.highVolatility) warn.add("Volatility is unusually high. Very short moves are hard to read.")
        if (expiryMin <= 2) warn.add("Expiry of $expiryMin minute(s) is mostly noise. Treat it as the weakest kind of signal.")

        // buy range / sell range: nearest zone or level below / above price, and where entering is not chasing
        val px = c.last().close
        val atr = if (a.atr.isNaN() || a.atr <= 0) (a.resistance - a.support).coerceAtLeast(px * 0.0005) / 10 else a.atr
        val fp: (Double) -> String = { com.trademaster.app.data.fmtPrice(it) }
        val below = pa?.zones?.filter { it.high <= px && it.bullish }?.maxByOrNull { it.high }
        val above = pa?.zones?.filter { it.low >= px && !it.bullish }?.minByOrNull { it.low }
        val buyR = if (below != null) "${fp(below.low)} to ${fp(below.high)} (${below.kind.lowercase()}, hypothesis)" else "${fp(a.support - 0.25 * atr)} to ${fp(a.support + 0.25 * atr)} (near support ${fp(a.support)})"
        val sellR = if (above != null) "${fp(above.low)} to ${fp(above.high)} (${above.kind.lowercase()}, hypothesis)" else "${fp(a.resistance - 0.25 * atr)} to ${fp(a.resistance + 0.25 * atr)} (near resistance ${fp(a.resistance)})"
        val ranges = ArrayList<String>()
        ranges.add("BUY range (price where buyers showed up before): $buyR")
        ranges.add("SELL range (price where sellers showed up before): $sellR")
        ranges.add("These ranges are past reaction areas, not a promise that price will turn there.")

        val total = 0.4 * indScore + 0.35 * strScore + 0.25 * patScore
        val dirs = listOf(indScore, strScore, patScore).map { if (it > 0.15) 1 else if (it < -0.15) -1 else 0 }
        val dir = if (total >= 0.25) 1 else if (total <= -0.25) -1 else 0
        val agree = if (dir == 0) 0 else dirs.count { it == dir }
        var verdict = when {
            dir == 0 -> QxVerdict.WAIT
            agree < 2 -> QxVerdict.WAIT
            else -> if (dir > 0) QxVerdict.UP else QxVerdict.DOWN
        }
        if (verdict != QxVerdict.WAIT && hdir == -dir && abs(total) < 0.5) { warn.add("The bigger chart trend is against this direction, so the signal is held back."); verdict = QxVerdict.WAIT }
        val checks = (if (verdict == QxVerdict.WAIT) 0 else agree) + (if (hdir == dir && dir != 0) 1 else 0)
        val head = when (verdict) {
            QxVerdict.UP -> "UP (CALL) for $expiryMin min"
            QxVerdict.DOWN -> "DOWN (PUT) for $expiryMin min"
            else -> "WAIT: evidence is mixed or too weak"
        }
        if (verdict == QxVerdict.UP) {
            ranges.add(0, "ENTER UP while price is between ${fp(px - 0.5 * atr)} and ${fp(px + 0.25 * atr)}. Above ${fp(px + 0.25 * atr)} you would be chasing: skip it.")
            ranges.add(1, "UP wins only if price at expiry is above your entry price.")
        } else if (verdict == QxVerdict.DOWN) {
            ranges.add(0, "ENTER DOWN while price is between ${fp(px - 0.25 * atr)} and ${fp(px + 0.5 * atr)}. Below ${fp(px - 0.25 * atr)} you would be chasing: skip it.")
            ranges.add(1, "DOWN wins only if price at expiry is below your entry price.")
        }
        return QxResult(verdict, c.last().close, expiryMin, main, ind, pat, str, ctx, warn, checks, 4, head, ranges, total)
    }
}
