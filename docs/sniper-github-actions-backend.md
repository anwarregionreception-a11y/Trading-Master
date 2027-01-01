# Sniper backend — market-data diagnostics stage

## What runs
- Manual run from Actions, or automatic weekday run every 15 minutes.
- Checks 19 FX Yahoo symbols plus `GC=F` (gold-futures proxy).
- Fetches 5-minute candles from Yahoo Finance using two Yahoo chart hosts, bounded retries, request timeouts, and low-concurrency batches.
- Deduplicates and sorts timestamps, validates OHLC ranges, counts missing OHLC values and time gaps, and only derives 10-minute / 15-minute bars from complete consecutive 5-minute groups.
- Reports provider host, retries, fallback usage, latest closed-candle age, and data-quality counts.
- Saves each report to Firestore collection `sniper_scan_log` and uploads a 7-day Actions artifact.

## Important data limitations
- Yahoo Finance is unofficial and may delay, throttle, or change its data. A second Yahoo host is failover, not an independent market-data provider.
- `GC=F` is a gold-futures proxy, not executable XAU/USD spot pricing.
- A fresh timestamp does not prove the quote matches the intended broker. Before signals are enabled, compare bid/ask and candle OHLC against the actual broker feed and use an approved independent provider with documented limits.
- Market holidays are not automatically inferred. A stale quote during a holiday must not be interpreted as a trading opportunity.
- GitHub scheduled workflows are best-effort and may be delayed; this is not a guaranteed 24/7 low-latency scanner.

## Safety limits
- Market-data diagnostics only. No BUY/SELL signal generation, FCM push, Telegram, broker connection, or real order.
- Signal generation remains disabled and paper-trading-only safeguards remain in place.
- Do not enable signal publication until the approved 5/5 rules are separately implemented and tested, broker-price parity is demonstrated, and Firestore deduplication / per-user limits / FCM are reviewed.
