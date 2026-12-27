package com.trademaster.app.engine

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Crypto day trading: opening-range breakout, long only, on closed 5-minute candles.
 * Crypto never closes, so one "session" is one UTC day (00:00 UTC is 5:00 AM in Pakistan).
 * Adapted from the MIT-licensed day-trader-skill by Jake Schincariol.
 */
object DayTrader {
    const val BAR = 300_000L
    const val DAY = 86_400_000L
    const val SLOTS = 288
    const val RANGE_BARS = 3            // first 15 minutes of the day
    const val LAST_ENTRY_SLOT = 276     // no new entry from 23:00 UTC
    const val FLAT_SLOT = 287           // out when the 23:55 UTC candle opens
    const val MIN_STOP = 0.003          // a tighter stop is mostly eaten by fees

    enum class State { FORMING, WAITING, TRIGGERED, FINISHED, TOO_TIGHT, EXPIRED, NO_DATA }

    class Plan(val entry: Double, val stop: Double, val target: Double, val entrySlot: Int)

    class Setup(val state: State, val high: Double = 0.0, val low: Double = 0.0, val last: Double = 0.0, val plan: Plan? = null)

    fun dayStart(t: Long) = t - Math.floorMod(t, DAY)
    fun slot(t: Long) = (Math.floorMod(t, DAY) / BAR).toInt()

    /** [bars] = closed candles of one UTC day, oldest first. */
    fun setup(bars: List<Candle>, rr: Double): Setup {
        if (bars.isEmpty()) return Setup(State.FORMING)
        val range = bars.filter { slot(it.time) < RANGE_BARS }
        val last = bars.last().close
        if (range.size < RANGE_BARS) return Setup(if (slot(bars.last().time) < RANGE_BARS) State.FORMING else State.NO_DATA, last = last)
        val high = range.maxOf { it.high }
        val low = range.minOf { it.low }
        val i = bars.indexOfFirst { slot(it.time) >= RANGE_BARS && slot(it.time) < LAST_ENTRY_SLOT && it.close > high }
        if (i < 0) {
            val over = slot(bars.last().time) >= LAST_ENTRY_SLOT - 1
            return Setup(if (over) State.EXPIRED else State.WAITING, high, low, last)
        }
        val entry = bars[i].close
        val stop = (high + low) / 2
        val plan = Plan(entry, stop, entry + rr * (entry - stop), slot(bars[i].time))
        if ((entry - stop) / entry < MIN_STOP) return Setup(State.TOO_TIGHT, high, low, last, plan)
        val done = bars.drop(i + 1).any { it.low <= plan.stop || it.high >= plan.target }
        return Setup(if (done || slot(bars.last().time) >= FLAT_SLOT - 1) State.FINISHED else State.TRIGGERED, high, low, last, plan)
    }

    private class Shape(val open: Double, val high: Double, val low: Double, val close: Double)

    class Replay(
        val runs: Int, val targetPct: Double, val stopPct: Double, val openPct: Double, val avgR: Double,
        val pastDays: Int, val fired: Int, val hit: Int, val stopped: Int, val neither: Int, val pastAvgR: Double,
    )

    private fun split(bars: List<Candle>): List<List<Candle>> = bars.groupBy { dayStart(it.time) }.toSortedMap().values.toList()

    /**
     * Result of a plan over candles that follow the entry: exit price and 1 (target), -1 (stop) or 0 (time).
     * If one candle touches both, the stop is counted. A gap below the stop fills at the open.
     */
    private fun outcome(after: List<Candle>, plan: Plan): Pair<Double, Int> {
        var price = plan.entry
        for (k in after) {
            if (slot(k.time) >= FLAT_SLOT) return k.open to 0
            if (k.low <= plan.stop) return min(k.open, plan.stop) to -1
            if (k.high >= plan.target) return plan.target to 1
            price = k.close
        }
        return price to 0
    }

    /** R after buying and selling fees. */
    fun netR(plan: Plan, exit: Double, fee: Double): Double =
        (exit - plan.entry - fee * (plan.entry + exit)) / (plan.entry - plan.stop)

    /**
     * Time Machine. [history] = closed candles of earlier days, [price] = where the simulation starts,
     * [fromSlot] = first 5-minute slot still to come. Returns null when there is too little history.
     */
    fun replay(history: List<Candle>, plan: Plan, price: Double, fromSlot: Int, rr: Double, fee: Double, runs: Int = 10_000, seed: Int = 19): Replay? {
        val days = split(history)
        val pool = Array(SLOTS) { ArrayList<Shape>() }
        for (i in 1 until history.size) {
            val k = history[i]
            val p = history[i - 1].close
            if (k.time - history[i - 1].time != BAR || p <= 0.0) continue
            pool[slot(k.time)].add(Shape(k.open / p, k.high / p, k.low / p, k.close / p))
        }
        val from = fromSlot.coerceIn(0, FLAT_SLOT)
        if (days.size < 10 || (from until FLAT_SLOT).any { pool[it].isEmpty() }) return null

        val rnd = Random(seed)
        var target = 0
        var stop = 0
        var sum = 0.0
        repeat(runs) {
            var p = price
            var exit = 0.0
            var how = 0
            var s = from
            while (s < FLAT_SLOT && how == 0) {
                val x = pool[s][rnd.nextInt(pool[s].size)]
                if (p * x.low <= plan.stop) { exit = min(p * x.open, plan.stop); how = -1 }
                else if (p * x.high >= plan.target) { exit = plan.target; how = 1 }
                p *= x.close
                s++
            }
            if (how == 0) exit = p
            if (how == 1) target++
            if (how == -1) stop++
            sum += netR(plan, exit, fee)
        }

        // the same rule on every past day
        var fired = 0
        var hit = 0
        var stopped = 0
        var pastSum = 0.0
        for (d in days) {
            val range = d.filter { slot(it.time) < RANGE_BARS }
            if (range.size < RANGE_BARS) continue
            val high = range.maxOf { it.high }
            val mid = (high + range.minOf { it.low }) / 2
            val i = d.indexOfFirst { slot(it.time) >= RANGE_BARS && slot(it.time) < LAST_ENTRY_SLOT && it.close > high }
            if (i < 0) continue
            val e = d[i].close
            if ((e - mid) / e < MIN_STOP) continue
            val pl = Plan(e, mid, e + rr * (e - mid), slot(d[i].time))
            val (exit, how) = outcome(d.drop(i + 1), pl)
            fired++
            if (how == 1) hit++
            if (how == -1) stopped++
            pastSum += netR(pl, exit, fee)
        }
        fun pct(n: Int) = 100.0 * n / runs
        return Replay(
            runs, pct(target), pct(stop), pct(runs - target - stop), sum / runs,
            days.size, fired, hit, stopped, fired - hit - stopped, if (fired == 0) 0.0 else pastSum / fired,
        )
    }

    /** What the app says about a replay. It never calls a trade safe. */
    fun verdict(r: Replay): String = when {
        r.avgR <= 0.0 || (r.fired >= 10 && r.pastAvgR <= 0.0) -> "WEAK: after fees this setup lost or broke even here. Better to skip."
        r.fired < 10 -> "NOT ENOUGH HISTORY: the setup fired fewer than 10 times."
        r.avgR < 0.1 -> "CLOSE TO A COIN FLIP: the edge is too small to rely on."
        else -> "POSITIVE ON PAST DATA: still no guarantee for today."
    }

    class Size(val qty: Double, val cost: Double, val lossAtStop: Double, val error: String? = null)

    /** Coins to buy so that the loss at the stop, fees included, stays inside [maxLoss]. */
    fun size(entry: Double, stop: Double, maxLoss: Double, cash: Double, fee: Double): Size {
        fun no(m: String) = Size(0.0, 0.0, 0.0, m)
        if (!(entry > 0 && stop > 0 && stop < entry)) return no("Stop must be below the price")
        if (!(maxLoss > 0)) return no("Enter your max loss per trade")
        val perCoin = entry - stop + fee * (entry + stop)
        val qty = floor(max(0.0, min(maxLoss / perCoin, cash / (entry * (1 + fee)))) * 1e6) / 1e6
        if (qty * entry < Paper.MIN_NOTIONAL) return no("Position would be under $${Paper.MIN_NOTIONAL.toInt()}. Check cash and max loss.")
        return Size(qty, qty * entry, qty * perCoin)
    }

    /** null = PASS, otherwise why the trade is blocked. [usedRisk] = today's losses plus risk still open. */
    fun riskCheck(loss: Double, usedRisk: Double, dailyLimit: Double, tradesToday: Int, maxTrades: Int): String? = when {
        !(dailyLimit > 0) -> "Enter your daily loss limit"
        tradesToday >= maxTrades -> "Already $tradesToday trades today (your limit is $maxTrades)"
        usedRisk + loss > dailyLimit + 1e-9 -> "This would break your daily loss limit"
        else -> null
    }
}
