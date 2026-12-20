package com.trademaster.app.engine

import kotlin.math.max

enum class Market { SPOT, FUTURES }
enum class Dir { LONG, SHORT }

class PaperPosition(
    val id: Long, val symbol: String, val market: Market, val dir: Dir, val leverage: Int,
    val entry: Double, val qty: Double, val margin: Double, val tp: Double?, val sl: Double?,
    val liq: Double?, val entryFee: Double, val openTime: Long, val checkedUntil: Long,
)

class PaperTrade(
    val symbol: String, val market: Market, val dir: Dir, val leverage: Int, val entry: Double, val exit: Double,
    val qty: Double, val margin: Double, val pnl: Double, val reason: String, val openTime: Long, val closeTime: Long,
)

/** [balance] is free cash. Money used as margin is held inside the open positions. */
class PaperAccount(
    val balance: Double = START,
    val positions: List<PaperPosition> = emptyList(),
    val history: List<PaperTrade> = emptyList(),
) {
    companion object { const val START = 10_000.0 }

    fun unrealized(prices: Map<String, Double>) = positions.sumOf { Paper.pnl(it, prices[it.symbol] ?: it.entry) }
    fun equity(prices: Map<String, Double>) = balance + positions.sumOf { it.margin } + unrealized(prices)
}

class OpenResult(val account: PaperAccount?, val error: String?)

/** Practice trading with fake money. Rates follow Binance's usual public fees; no real orders exist anywhere. */
object Paper {
    const val FEE_SPOT = 0.001
    const val FEE_FUT = 0.0004
    const val MMR = 0.005
    const val MIN_NOTIONAL = 5.0
    const val MAX_LEVERAGE = 100

    private fun rate(m: Market) = if (m == Market.SPOT) FEE_SPOT else FEE_FUT
    private fun sign(d: Dir) = if (d == Dir.LONG) 1.0 else -1.0

    fun pnl(p: PaperPosition, price: Double) = (price - p.entry) * p.qty * sign(p.dir)

    fun liquidation(market: Market, dir: Dir, lev: Int, entry: Double): Double? = when {
        market == Market.SPOT -> null
        dir == Dir.LONG -> if (lev <= 1) null else entry * (1 - 1.0 / lev + MMR)
        else -> entry * (1 + 1.0 / lev - MMR)
    }

    fun open(
        acc: PaperAccount, symbol: String, market: Market, dir: Dir, lev: Int, margin: Double,
        price: Double, tp: Double?, sl: Double?, now: Long, id: Long,
    ): OpenResult {
        fun err(m: String) = OpenResult(null, m)
        if (price <= 0.0 || price.isNaN()) return err("No live price yet")
        if (market == Market.SPOT && dir == Dir.SHORT) return err("Spot cannot short. Use Futures to sell short.")
        val leverage = if (market == Market.SPOT) 1 else lev
        if (leverage !in 1..MAX_LEVERAGE) return err("Leverage must be 1 to $MAX_LEVERAGE")
        if (margin.isNaN() || margin <= 0.0) return err("Enter an amount")
        val notional = margin * leverage
        if (notional < MIN_NOTIONAL) return err("Position size must be at least $${MIN_NOTIONAL.toInt()}")
        val fee = notional * rate(market)
        if (margin + fee > acc.balance + 1e-9) return err("Not enough balance (need margin + fee)")
        if (tp != null && (if (dir == Dir.LONG) tp <= price else tp >= price)) return err("Take profit must be ${if (dir == Dir.LONG) "above" else "below"} the price")
        if (sl != null && (if (dir == Dir.LONG) sl >= price else sl <= price)) return err("Stop loss must be ${if (dir == Dir.LONG) "below" else "above"} the price")
        val liq = liquidation(market, dir, leverage, price)
        if (liq != null && sl != null && (if (dir == Dir.LONG) sl <= liq else sl >= liq)) return err("Stop loss is beyond the liquidation price")
        val pos = PaperPosition(id, symbol, market, dir, leverage, price, notional / price, margin, tp, sl, liq, fee, now, now)
        return OpenResult(PaperAccount(acc.balance - margin - fee, acc.positions + pos, acc.history), null)
    }

    fun close(acc: PaperAccount, p: PaperPosition, price: Double, reason: String, now: Long): PaperAccount {
        val exitFee = p.qty * price * rate(p.market)
        val gross = pnl(p, price)
        val liquidated = reason == "LIQUIDATED"
        val back = if (liquidated) 0.0 else max(0.0, p.margin + gross - exitFee)
        val net = if (liquidated) -p.margin - p.entryFee else gross - p.entryFee - exitFee
        val t = PaperTrade(p.symbol, p.market, p.dir, p.leverage, p.entry, price, p.qty, p.margin, net, reason, p.openTime, now)
        return PaperAccount(acc.balance + back, acc.positions.filter { it.id != p.id }, listOf(t) + acc.history)
    }

    /**
     * Feeds one price bar to every open position of [symbol]. If more than one level is touched in the same bar we
     * cannot know the order, so the loss is counted first (stop, then liquidation, then target).
     */
    fun tick(acc: PaperAccount, symbol: String, high: Double, low: Double, now: Long): PaperAccount {
        var a = acc
        for (p in acc.positions) {
            if (p.symbol != symbol) continue
            val long = p.dir == Dir.LONG
            val hitSl = p.sl != null && (if (long) low <= p.sl else high >= p.sl)
            val hitLiq = p.liq != null && (if (long) low <= p.liq else high >= p.liq)
            val hitTp = p.tp != null && (if (long) high >= p.tp else low <= p.tp)
            a = when {
                hitSl -> close(a, p, p.sl!!, "STOP LOSS", now)
                hitLiq -> close(a, p, p.liq!!, "LIQUIDATED", now)
                hitTp -> close(a, p, p.tp!!, "TAKE PROFIT", now)
                else -> a
            }
        }
        return a
    }

    fun stamp(acc: PaperAccount, symbol: String, time: Long) = PaperAccount(acc.balance, acc.positions.map {
        if (it.symbol == symbol && time > it.checkedUntil) PaperPosition(it.id, it.symbol, it.market, it.dir, it.leverage, it.entry, it.qty, it.margin, it.tp, it.sl, it.liq, it.entryFee, it.openTime, time) else it
    }, acc.history)
}
