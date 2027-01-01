# Sniper backend — GitHub Actions stage 1

This stage replaces the Cloudflare Worker experiment with a GitHub Actions diagnostic workflow.

## What runs
- Manual run from Actions, or automatic weekday run every 15 minutes.
- Checks the approved 19 FX Yahoo symbols plus `GC=F` (gold futures proxy).
- Fetches 5-minute Yahoo chart data, validates basic OHLC structure and gaps, and derives 10-minute and 15-minute candles for history diagnostics.
- Uploads `sniper-market-diagnostics.json` as a 7-day Actions artifact.

## Safety limits
- This is market-data diagnostics only, not a trading signal engine.
- No BUY/SELL signal is generated.
- No Firestore write, FCM push, Telegram message, broker connection, or real order is made.
- Yahoo Finance is unofficial and may delay, throttle, or change its data. `GC=F` is a gold-futures proxy, not executable XAU/USD spot pricing.
- GitHub scheduled workflows are best-effort and may be delayed; this is not a guaranteed 24/7 low-latency scanner.

## Next required stage
Before enabling signal publication, port and test the exact approved Sniper 5/5 strategy rules, validate the data feed against the broker's prices, then add Firebase Admin credentials as GitHub Actions secrets (never commit credentials), Firestore deduplication and per-user limits, and FCM delivery. Keep paper trading only.
