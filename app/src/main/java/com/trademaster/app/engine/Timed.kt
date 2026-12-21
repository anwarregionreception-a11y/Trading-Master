package com.trademaster.app.engine

enum class TStatus { OPEN, WIN, LOSS, TIE }

/** A practice "time-based" trade like a binary or digital option: pick UP or DOWN and an expiry time. No real money. */
class TimedTrade(
    val id: Long, val pair: String, val up: Boolean, val stake: Double, val payoutPct: Int, val entry: Double,
    val openTime: Long, val expiryMin: Int, val status: TStatus = TStatus.OPEN, val exit: Double? = null, val pnl: Double = 0.0,
    /** Exact expiry moment when it was set to a whole clock minute (IQ Option style). 0 = openTime + expiryMin. */
    val expiryAt: Long = 0L,
) {
    val expiryTime get() = if (expiryAt > 0) expiryAt else openTime + expiryMin * 60_000L
}

class TimedAccount(val balance: Double = 1000.0, val trades: List<TimedTrade> = emptyList())

object Timed {
    /** Share of trades that must win just to break even: stake / (stake + profit). With payout 85% this is 54.05%. */
    fun breakEvenWinRate(payoutPct: Int) = 100.0 / (100.0 + payoutPct)

    fun open(a: TimedAccount, t: TimedTrade): TimedAccount? =
        if (t.stake <= 0 || t.stake > a.balance) null else TimedAccount(a.balance - t.stake, listOf(t) + a.trades)

    /** Settles one trade with the price at expiry. Equal price = stake back (a tie). */
    fun settle(a: TimedAccount, id: Long, exit: Double): TimedAccount {
        var bal = a.balance
        val list = a.trades.map { t ->
            if (t.id != id || t.status != TStatus.OPEN) t else {
                val st = when { exit == t.entry -> TStatus.TIE; (exit > t.entry) == t.up -> TStatus.WIN; else -> TStatus.LOSS }
                val pnl = when (st) { TStatus.WIN -> t.stake * t.payoutPct / 100.0; TStatus.LOSS -> -t.stake; else -> 0.0 }
                bal += when (st) { TStatus.WIN -> t.stake + pnl; TStatus.TIE -> t.stake; else -> 0.0 }
                TimedTrade(t.id, t.pair, t.up, t.stake, t.payoutPct, t.entry, t.openTime, t.expiryMin, st, exit, pnl, t.expiryAt)
            }
        }
        return TimedAccount(bal, list)
    }
}
