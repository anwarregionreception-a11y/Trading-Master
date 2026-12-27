package com.trademaster.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class Verdict { BUY, SELL, WAIT }

enum class Regime(val label: String) {
    STRONG_UP("Strong Uptrend"), WEAK_UP("Weak Uptrend"), STRONG_DOWN("Strong Downtrend"), WEAK_DOWN("Weak Downtrend"),
    SIDEWAYS("Sideways"), HIGH_VOL("High Volatility"), LOW_VOL("Low Volatility"), BREAKOUT("Breakout"),
    CONSOLIDATION("Consolidation"), UNCERTAIN("Uncertain / Transition"),
}

class RegimeResult(val regime: Regime, val confidence: Double, val features: List<String>)

/** Rebuilds longer candles (for example 10 minutes from 5 minutes). Only complete buckets are returned, aligned to UTC. */
object Aggregate {
    fun merge(base: List<Candle>, baseMs: Long, targetMs: Long): List<Candle> {
        require(targetMs % baseMs == 0L)
        val per = (targetMs / baseMs).toInt()
        val out = ArrayList<Candle>()
        var i = 0
        while (i < base.size) {
            val start = base[i].time - base[i].time % targetMs
            val bucket = ArrayList<Candle>()
            var j = i
            while (j < base.size && base[j].time < start + targetMs) { bucket.add(base[j]); j++ }
            val complete = bucket.size == per && (0 until per).all { bucket[it].time == start + it * baseMs }
            if (complete) out.add(Candle(start, bucket.first().open, bucket.maxOf { it.high }, bucket.minOf { it.low }, bucket.last().close, bucket.sumOf { it.volume }))
            i = j
        }
        return out
    }
}

class DataReport(val ok: Boolean, val issues: List<String>)

/** Checks CLOSED candles. Anything doubtful means the bot says WAIT. */
object DataCheck {
    fun check(closed: List<Candle>, stepMs: Long, now: Long, minCandles: Int = 210): DataReport {
        val issues = ArrayList<String>()
        if (closed.size < minCandles) return DataReport(false, listOf("Only ${closed.size} candles, need $minCandles"))
        var bad = 0; var order = 0; var gaps = 0; var jumps = 0
        for (i in closed.indices) {
            val k = closed[i]
            if (k.low <= 0 || k.high < max(k.open, k.close) - 1e-12 || k.low > min(k.open, k.close) + 1e-12 || k.volume < 0 || k.high < k.low) bad++
            if (i > 0) {
                val d = k.time - closed[i - 1].time
                if (d <= 0) order++ else if (d != stepMs && i >= closed.size - 200) gaps++
                if (abs(k.close / closed[i - 1].close - 1) > 0.15) jumps++
            }
        }
        if (bad > 0) issues.add("$bad candles with invalid open/high/low/close")
        if (order > 0) issues.add("$order duplicate or out-of-order candles")
        if (gaps > 3) issues.add("$gaps missing candles in the last 200")
        if (jumps > 0) issues.add("$jumps abnormal price jumps (over 15% in one candle)")
        if (now - closed.last().time > stepMs * 3) issues.add("Data is old: the last closed candle is more than 3 candles behind")
        return DataReport(issues.isEmpty(), issues)
    }
}

object RegimeDetector {
    fun detect(c: List<Candle>): RegimeResult {
        val n = c.size
        val h = DoubleArray(n) { c[it].high }; val l = DoubleArray(n) { c[it].low }
        val cl = DoubleArray(n) { c[it].close }; val v = DoubleArray(n) { c[it].volume }
        val last = n - 1
        val adx = Ind.adx(h, l, cl, 14).adx[last]
        val ema20 = Ind.ema(cl, 20)
        val atr = Ind.atr(h, l, cl, 14)
        val atrPct = DoubleArray(n) { atr[it] / cl[it] }
        val window = (n - 200 until n).map { atrPct[it] }.filter { !it.isNaN() }
        val pctile = window.count { it <= atrPct[last] }.toDouble() / window.size
        val slope = (ema20[last] - ema20[last - 10]) / ema20[last - 10]
        val slopeN = slope / atrPct[last]            // slope measured in ATR units over 10 candles
        val sign = if (slope >= 0) 1 else -1
        val persistence = (last - 19..last).count { (cl[it] - ema20[it]) * sign > 0 } / 20.0
        val range = h[last] - l[last]
        val avgRange = (last - 20 until last).map { h[it] - l[it] }.average()
        val rangeExp = if (avgRange > 0) range / avgRange else 1.0
        val avgVol = (last - 20 until last).map { v[it] }.average()
        val volRatio = if (avgVol > 0) v[last] / avgVol else 1.0
        val hi20 = (last - 20 until last).maxOf { h[it] }; val lo20 = (last - 20 until last).minOf { l[it] }
        val broke = cl[last] > hi20 || cl[last] < lo20
        val mid = Ind.sma(cl, 20); val sd = Ind.stdev(cl, 20)
        val bw = DoubleArray(n) { if (mid[it].isNaN() || mid[it] == 0.0) Double.NaN else 4 * sd[it] / mid[it] }
        val bwWin = (n - 150 until n).map { bw[it] }.filter { !it.isNaN() }
        val bwPct = bwWin.count { it <= bw[last] }.toDouble() / bwWin.size
        val f = listOf(
            "ADX ${"%.1f".format(adx)}", "EMA20 slope ${"%.2f".format(slopeN)} ATR/10 bars", "ATR percentile ${"%.0f".format(pctile * 100)}%",
            "Range x${"%.1f".format(rangeExp)}", "Volume x${"%.1f".format(volRatio)}", "Persistence ${"%.0f".format(persistence * 100)}%", "Band width percentile ${"%.0f".format(bwPct * 100)}%",
        )
        fun res(r: Regime, conf: Double) = RegimeResult(r, conf.coerceIn(0.0, 1.0), f)
        return when {
            broke && rangeExp >= 1.5 && volRatio >= 1.3 -> res(Regime.BREAKOUT, 0.4 + (rangeExp - 1.5) * 0.2 + (volRatio - 1.3) * 0.2)
            adx >= 30 && abs(slopeN) >= 1.0 && persistence >= 0.7 -> res(if (slope > 0) Regime.STRONG_UP else Regime.STRONG_DOWN, 0.5 + (adx - 30) / 40)
            adx >= 20 && abs(slopeN) >= 0.4 -> res(if (slope > 0) Regime.WEAK_UP else Regime.WEAK_DOWN, 0.4 + (adx - 20) / 40)
            pctile >= 0.9 -> res(Regime.HIGH_VOL, pctile)
            adx < 18 && bwPct <= 0.2 -> res(Regime.CONSOLIDATION, 0.6 + (0.2 - bwPct))
            adx < 18 -> res(Regime.SIDEWAYS, 0.5 + (18 - adx) / 36)
            pctile <= 0.1 -> res(Regime.LOW_VOL, 0.5 + (0.1 - pctile))
            else -> res(Regime.UNCERTAIN, 0.3)
        }
    }
}

enum class Kind { TREND, REVERSION, BREAKOUT, VOLUME, PRICE_ACTION }

/** Strategies that measure nearly the same thing are grouped, so they count as ONE opinion, not many. */
class Family(val name: String, val kind: Kind, val ids: List<Int>)

object Families {
    val all = listOf(
        Family("Moving-average crosses", Kind.TREND, listOf(1, 2, 12, 21, 22, 23, 24, 25, 26, 27, 28)),
        Family("MACD", Kind.TREND, listOf(3, 29, 30, 49)),
        Family("RSI", Kind.REVERSION, listOf(4, 31, 32, 33)),
        Family("Band reversion", Kind.REVERSION, listOf(5, 37, 60)),
        Family("Oscillators", Kind.REVERSION, listOf(8, 13, 14, 15, 39, 40, 41, 42)),
        Family("Supertrend / SAR", Kind.TREND, listOf(6, 10, 53, 54, 55, 59)),
        Family("Directional movement", Kind.TREND, listOf(9, 50, 51, 52)),
        Family("Ichimoku", Kind.TREND, listOf(7, 58)),
        Family("Momentum", Kind.TREND, listOf(19, 47, 48, 61, 62, 63)),
        Family("Band / channel breakout", Kind.BREAKOUT, listOf(34, 35, 36, 38)),
        Family("Range breakout", Kind.BREAKOUT, listOf(11, 56, 57, 68, 70)),
        Family("Volume and money flow", Kind.VOLUME, listOf(16, 17, 43, 44, 45, 46, 69)),
        Family("Candle patterns", Kind.PRICE_ACTION, listOf(18, 20, 64, 65, 66, 67)),
    )

    fun fit(kind: Kind, r: Regime): Double = when (r) {
        Regime.STRONG_UP, Regime.STRONG_DOWN -> when (kind) { Kind.TREND -> 1.0; Kind.BREAKOUT -> 0.7; Kind.VOLUME -> 0.7; Kind.PRICE_ACTION -> 0.6; Kind.REVERSION -> 0.2 }
        Regime.WEAK_UP, Regime.WEAK_DOWN -> when (kind) { Kind.TREND -> 0.8; Kind.BREAKOUT -> 0.6; Kind.VOLUME -> 0.7; Kind.PRICE_ACTION -> 0.7; Kind.REVERSION -> 0.5 }
        Regime.SIDEWAYS -> when (kind) { Kind.TREND -> 0.3; Kind.REVERSION -> 1.0; Kind.BREAKOUT -> 0.5; Kind.VOLUME -> 0.6; Kind.PRICE_ACTION -> 0.7 }
        Regime.CONSOLIDATION -> when (kind) { Kind.TREND -> 0.3; Kind.REVERSION -> 0.9; Kind.BREAKOUT -> 0.8; Kind.VOLUME -> 0.6; Kind.PRICE_ACTION -> 0.7 }
        Regime.BREAKOUT -> when (kind) { Kind.BREAKOUT -> 1.0; Kind.VOLUME -> 0.9; Kind.TREND -> 0.8; Kind.PRICE_ACTION -> 0.6; Kind.REVERSION -> 0.1 }
        Regime.HIGH_VOL -> when (kind) { Kind.REVERSION -> 0.4; Kind.PRICE_ACTION -> 0.5; else -> 0.6 }
        Regime.LOW_VOL -> when (kind) { Kind.BREAKOUT -> 0.8; Kind.TREND -> 0.4; else -> 0.6 }
        Regime.UNCERTAIN -> 0.4
    }
}

class FamilyVote(val family: Family, val stance: Int, val buyN: Int, val sellN: Int) {
    val voters get() = buyN + sellN
}

class BotInput(
    val symbol: String,
    val derivatives: Boolean,
    val horizonMin: Int,
    /** Low to high, for example 1m, 5m, 15m. The middle one is the main chart. */
    val tfs: List<String>,
    /** CLOSED candles only. */
    val candles: Map<String, List<Candle>>,
    val price: Double,
    val spread: Double?,
    val now: Long,
    val disabledFamilies: Set<String> = emptySet(),
)

class TfReading(val tf: String, val score: Double, val trend: Int, val votes: List<FamilyVote>, val atrPct: Double)

class BotSignal(
    val symbol: String, val derivatives: Boolean, val verdict: Verdict, val horizonMin: Int, val tfs: List<String>, val mainTf: String,
    val price: Double, val entry: Double, val sl: Double, val tp1: Double, val tp2: Double,
    val regime: RegimeResult?, val readings: List<TfReading>, val combined: Double,
    val reasons: List<String>, val warnings: List<String>, val confidence: String,
    val costPct: Double, val spreadPct: Double?, val dataTime: Long, val generatedAt: Long, val expiresAt: Long,
    val agreeing: List<String>, val patterns: List<String>, val supportResistance: String,
)

object TfMath {
    val stepMs = mapOf("1m" to 60_000L, "3m" to 180_000L, "5m" to 300_000L, "10m" to 600_000L, "15m" to 900_000L, "1h" to 3_600_000L)
    fun minutes(tf: String) = (stepMs[tf] ?: 60_000L) / 60_000.0

    /** Default chart set for each forecast horizon. A forecast horizon is not a candle size. */
    fun defaultTfs(horizonMin: Int): List<String> = when (horizonMin) {
        1 -> listOf("1m", "3m", "5m")
        3 -> listOf("1m", "3m", "15m")
        5 -> listOf("1m", "5m", "15m")
        10 -> listOf("3m", "10m", "1h")
        else -> listOf("5m", "15m", "1h")
    }
}

/** Strict setup-quality gate. This is not a calibrated win probability. */
object SignalQuality {
    fun isHigh(
        combined: Double, agreeingFamilies: Int, agreeingTimeframes: Int, timeframeCount: Int,
        regimeConfidence: Double, higherTimeframeAligned: Boolean, opposingTimeframes: Int, regime: Regime,
    ): Boolean = abs(combined) >= 0.45 && agreeingFamilies >= 5 &&
        agreeingTimeframes == timeframeCount && regimeConfidence >= 0.6 &&
        higherTimeframeAligned && opposingTimeframes == 0 && regime != Regime.HIGH_VOL && regime != Regime.UNCERTAIN
}

object Brain {
    const val FEE_SPOT = 0.001
    const val FEE_FUT = 0.0004
    const val SLIPPAGE = 0.0002
    const val MAX_SPREAD = 0.0015

    /** Opinion of every strategy on one chart, grouped by family. */
    fun familyVotes(closed: List<Candle>, disabled: Set<String>): List<FamilyVote> {
        val n = closed.size
        val stance = HashMap<Int, Int>()
        for (s in Strategies.all) {
            val sg = try { s.run(closed).signals.lastOrNull { it.index >= n - Consensus.WINDOW } } catch (e: Exception) { null } ?: continue
            stance[s.id] = if (sg.side == Side.BUY) 1 else -1
        }
        return Families.all.filter { it.name !in disabled }.map { f ->
            val b = f.ids.count { stance[it] == 1 }; val s = f.ids.count { stance[it] == -1 }
            val st = when {
                b + s == 0 -> 0
                b * 100 >= (b + s) * 60 -> 1
                s * 100 >= (b + s) * 60 -> -1
                else -> 0
            }
            FamilyVote(f, st, b, s)
        }
    }

    private fun trendOf(c: List<Candle>): Int {
        val cl = DoubleArray(c.size) { c[it].close }
        val e50 = Ind.ema(cl, 50).last(); val s200 = Ind.sma(cl, 200).last(); val p = cl.last()
        return if (p > e50 && p > s200) 1 else if (p < e50 && p < s200) -1 else 0
    }

    private fun wait(i: BotInput, reasons: List<String>, regime: RegimeResult? = null, readings: List<TfReading> = emptyList(), combined: Double = 0.0, warnings: List<String> = emptyList(), dataTime: Long = 0L) =
        BotSignal(i.symbol, i.derivatives, Verdict.WAIT, i.horizonMin, i.tfs, i.tfs.getOrElse(1) { i.tfs.first() }, i.price, i.price, Double.NaN, Double.NaN, Double.NaN,
            regime, readings, combined, reasons, warnings, "Low", 0.0, i.spread, dataTime, i.now, i.now + i.horizonMin * 60_000L, emptyList(), emptyList(), "")

    fun decide(i: BotInput, stage: (String) -> Unit = {}): BotSignal {
        stage("ANALYZING_CANDLES")
        val main = i.tfs[1.coerceAtMost(i.tfs.size - 1)]
        // 1. data must be clean on every chart
        val problems = ArrayList<String>()
        var dataTime = 0L
        for (tf in i.tfs) {
            val c = i.candles[tf] ?: run { problems.add("$tf: no data"); continue }
            val rep = DataCheck.check(c, TfMath.stepMs[tf] ?: 60_000L, i.now)
            if (!rep.ok) rep.issues.forEach { problems.add("$tf: $it") }
            if (tf == i.tfs.first() && c.isNotEmpty()) dataTime = c.last().time
        }
        if (problems.isNotEmpty()) return wait(i, listOf("NO TRADE: the data is not good enough.") + problems, dataTime = dataTime)
        if (i.spread != null && i.spread > MAX_SPREAD) return wait(i, listOf("NO TRADE: the bid/ask spread is too wide (${"%.3f".format(i.spread * 100)}%)."), dataTime = dataTime)

        // 2. regime on the main chart
        stage("CHECKING_INDICATORS")
        val mainC = i.candles[main]!!
        val regime = RegimeDetector.detect(mainC)
        // Adaptive profile uses only historical signals whose full outcome window has closed.
        val adaptive = AdaptiveEngine.evaluate(mainC, i.symbol)
        // 3. strategy families on every chart
        stage("COMPARING_STRATEGIES")
        val readings = i.tfs.map { tf ->
            val c = i.candles[tf]!!
            val votes = familyVotes(c, i.disabledFamilies)
            var num = 0.0; var den = 0.0
            for (v in votes) {
                val regimeWeight = Families.fit(v.family.kind, regime.regime)
                val w = regimeWeight * adaptive.multiplier(v.family.name)
                den += w
                if (v.stance != 0) num += w * v.stance * (max(v.buyN, v.sellN).toDouble() / v.voters)
            }
            val h = DoubleArray(c.size) { c[it].high }; val l = DoubleArray(c.size) { c[it].low }; val cl = DoubleArray(c.size) { c[it].close }
            TfReading(tf, if (den > 0) num / den else 0.0, trendOf(c), votes, Ind.atr(h, l, cl, 14).last() / cl.last())
        }
        val weights = when (readings.size) { 3 -> listOf(0.25, 0.35, 0.40); 2 -> listOf(0.4, 0.6); else -> listOf(1.0) }
        val combined = readings.indices.sumOf { readings[it].score * weights[it] }
        val dir = if (combined > 0) 1 else -1
        val reasons = ArrayList<String>(); val warnings = ArrayList<String>()
        reasons.add("Market regime on $main: ${regime.regime.label} (${(regime.confidence * 100).toInt()}% sure).")
        reasons.add("Adaptive profile: ${adaptive.instrumentClass}; ${adaptive.evidenceCount} completed historical family outcomes used for bounded strategy weighting.")
        if (!adaptive.volumeAvailable) warnings.add("No traded volume is available on this feed; volume and money-flow family is excluded from adaptive scoring.")

        // 4. the gates. Any failed gate means WAIT.
        if (regime.regime == Regime.UNCERTAIN) return wait(i, listOf("NO TRADE: the market regime is unclear (transition)."), regime, readings, combined, dataTime = dataTime)
        if (abs(combined) < 0.2) return wait(i, listOf("NO TRADE: the strategies do not agree enough (score ${"%.2f".format(combined)}, need 0.20)."), regime, readings, combined, dataTime = dataTime)
        val mainReading = readings[readings.indexOfFirst { it.tf == main }]
        val agreeing = mainReading.votes.filter { it.stance == dir }.map { it.family.name }
        if (agreeing.size < 3) return wait(i, listOf("NO TRADE: only ${agreeing.size} independent strategy families agree on $main (need 3)."), regime, readings, combined, dataTime = dataTime)
        val tfAgree = readings.count { it.score * dir > 0.05 }
        val tfOppose = readings.count { it.score * dir < -0.05 }
        if (tfAgree < 2) return wait(i, listOf("NO TRADE: only $tfAgree of ${readings.size} timeframes agree."), regime, readings, combined, dataTime = dataTime)
        val htf = readings.last()
        if (htf.trend == -dir && abs(combined) < 0.4) return wait(i, listOf("NO TRADE: the ${htf.tf} trend is against this direction and the signal is not strong enough to overrule it."), regime, readings, combined, dataTime = dataTime)

        // 5. costs and levels
        stage("CHECKING_RISK")
        val fee = if (i.derivatives) FEE_FUT else FEE_SPOT
        val cost = 2 * fee + (i.spread ?: 0.0005) + 2 * SLIPPAGE
        val mainMin = TfMath.minutes(main)
        val atrH = mainReading.atrPct * i.price * sqrt(max(1.0, i.horizonMin / mainMin))
        val tp1Pct = 1.5 * atrH / i.price
        if (tp1Pct < 3 * cost) return wait(i, listOf("NO TRADE: the expected move (${"%.3f".format(tp1Pct * 100)}%) is too small compared with trading costs (${"%.3f".format(cost * 100)}%)."), regime, readings, combined, dataTime = dataTime)
        val sl = i.price - dir * atrH; val tp1 = i.price + dir * 1.5 * atrH; val tp2 = i.price + dir * 3 * atrH

        stage("GENERATING_SIGNAL")
        // 6. evidence and confidence (a transparent checklist, not a probability)
        val main2 = Analyzer.analyze(main, mainC + Candle(mainC.last().time + (TfMath.stepMs[main] ?: 60_000L), mainC.last().close, mainC.last().close, mainC.last().close, mainC.last().close, 0.0), i.now)
        val patterns = main2.patterns.filter { it.dir == dir && it.confirmed }.map { it.name }
        var pts = 0
        if (abs(combined) >= 0.45) pts++
        if (agreeing.size >= 5) pts++
        if (tfAgree == readings.size) pts++
        if (regime.confidence >= 0.6) pts++
        if (htf.trend == dir) pts++
        if (tfOppose > 0) pts--
        if (regime.regime == Regime.HIGH_VOL) { pts--; warnings.add("Volatility is unusually high. Short moves are hard to predict.") }
        if (htf.trend == -dir) warnings.add("The ${htf.tf} trend is against this signal.")
        if (main2.dataOk && main2.conflicts.isNotEmpty()) warnings.addAll(main2.conflicts.take(2))
        val highQuality = SignalQuality.isHigh(
            combined, agreeing.size, tfAgree, readings.size, regime.confidence,
            htf.trend == dir, tfOppose, regime.regime,
        )
        val confidence = when { highQuality -> "High"; pts >= 2 -> "Moderate"; else -> "Low" }
        reasons.add("${agreeing.size} independent strategy families agree on $main: ${agreeing.joinToString()}.")
        reasons.add("Timeframes: " + readings.joinToString { "${it.tf} ${if (it.score > 0.05) "bullish" else if (it.score < -0.05) "bearish" else "neutral"}" } + ".")
        reasons.add("Expected move over ${i.horizonMin} min is about ${"%.3f".format(atrH / i.price * 100)}% (1 ATR); costs about ${"%.3f".format(cost * 100)}% round trip.")
        if (patterns.isNotEmpty()) reasons.add("Confirmed candle pattern: ${patterns.joinToString()}.")
        // chart patterns and price-action zones: shown as evidence only. They do not change the score until a backtest supports them.
        val cps = try { ChartPatterns.detect(mainC) } catch (e: Exception) { emptyList() }
        for (p in cps.filter { it.status == PStatus.CONFIRMED && it.dir == dir }) reasons.add("Chart pattern on $main: ${p.name} confirmed (evidence only, not in the score).")
        for (p in cps.filter { it.status == PStatus.CONFIRMED && it.dir == -dir }) warnings.add("Chart pattern against this signal on $main: ${p.name}.")
        for (p in cps.filter { it.status == PStatus.FORMING }.take(2)) reasons.add("Forming on $main: ${p.name} (not confirmed).")
        val pa = try { PriceAction.analyze(mainC) } catch (e: Exception) { null }
        if (pa != null) {
            reasons.add("Structure on $main: ${pa.structure}. ${pa.position}.")
            for (e in pa.events.take(2)) reasons.add("$e (hypothesis, not validated).")
            val z = pa.zones.firstOrNull { !it.touched && abs(it.low - i.price) / i.price < 0.004 || (i.price in it.low..it.high) }
            if (z != null) warnings.add("Price is at an untested ${z.kind.lowercase()} ${com.trademaster.app.data.fmtPrice(z.low)} - ${com.trademaster.app.data.fmtPrice(z.high)} (hypothesis, not validated).")
        }
        val sr = "Support ${if (main2.support.isNaN()) "-" else com.trademaster.app.data.fmtPrice(main2.support)} / Resistance ${if (main2.resistance.isNaN()) "-" else com.trademaster.app.data.fmtPrice(main2.resistance)}"
        if (!i.derivatives && dir == -1) warnings.add("Spot market: SELL means closing an existing position, not opening a short.")
        return BotSignal(
            i.symbol, i.derivatives, if (dir == 1) Verdict.BUY else Verdict.SELL, i.horizonMin, i.tfs, main, i.price, i.price, sl, tp1, tp2, regime, readings, combined,
            reasons, warnings, confidence, cost, i.spread, dataTime, i.now, i.now + i.horizonMin * 60_000L, agreeing, patterns, sr,
        )
    }
}
