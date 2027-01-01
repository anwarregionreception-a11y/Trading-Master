# Sniper Trading — backend status and setup

## Automated workflow
- Weekday GitHub Actions schedule: every 15 minutes (best effort, not a guaranteed low-latency service).
- Node 24 runs unit tests, market diagnostics, the Twelve Data scan, then optionally writes reports/signals to Firestore.
- The Twelve Data runner requests 5-minute candles for 19 FX pairs plus XAU/USD and derives strict 10m/15m candles only from complete consecutive 5m groups.
- The signal engine checks five conditions independently: EMA 9/21/50 alignment, RSI momentum zone, MACD histogram direction/acceleration, 20-candle breakout, and ATR expansion.
- Only a 5/5 BUY or SELL is a candidate. A 4/5 Near Miss remains NO TRADE.
- Entry is the last closed candle close; SL is 1.5 ATR; TP1 is 1R and TP2 is 2R. These are mechanical paper-trade levels, not performance guarantees.
- Stale data, gaps, insufficient history, provider errors, weekends, and (by default) times outside 05:00–14:00 Asia/Karachi fail closed and do not generate signals.
- The Firestore uploader deduplicates by user/pair/timeframe/candle/direction, enforces each user's configured 1–10 daily cap, respects the per-user Gold toggle and manual news pause, and updates open paper-trade outcomes from subsequent closed candles. It only publishes for users with a settings document and an active users/{uid} record.

## Required GitHub Actions secrets
1. `FIREBASE_SERVICE_ACCOUNT_JSON` — already configured by the repository owner; never commit or share it.
2. `TWELVEDATA_API_KEY` — required to retrieve the independent FX/XAU spot feed. Add it in GitHub repository Settings → Secrets and variables → Actions → New repository secret.

Do not put the API key in Kotlin source, Firestore client settings, or a public file. The scan deliberately writes a WAITING_FOR_PROVIDER_KEY report and publishes no signals when the key is absent.

## Data plan / usage
The configured scan is scheduled every 15 minutes but only runs inside the enabled 05:00–14:00 Asia/Karachi window: up to 36 scans × 20 symbols = approximately 720 symbol-credits per weekday at one credit per time-series symbol. Twelve Data Basic allows 800 API credits/day and 8/minute, so the quota may cover this limited session if all requested instruments are included; the runner paces requests conservatively. Basic lists real-time forex but not commodity market data, so XAU/USD access may require a Grow plan or eligible commodity access. Confirm XAU/USD availability on the account before treating Gold as active. Twelve Data's individual plans are for personal/internal use; if market data is displayed to external app users, confirm and obtain the required commercial redistribution licence before enabling that distribution.

## Firestore
- `sniper_settings/{uid}`: per-user settings.
- `sniper_signals/{id}`: server-written paper signals scoped by `user_id`.
- `sniper_scan_log/{id}`: scan diagnostics and publication counts.
- Firebase Admin SDK writes bypass client security rules; app clients remain read-only for server-generated signals.
- Android registers each signed-in user's FCM token under `users/{uid}/fcm_tokens`. The backend sends push alerts only for newly published signals. Delivery still needs an end-to-end device test after the provider key is configured and Android notification permission is granted.

## Safety and remaining app work
- No broker connection, no broker credentials, and no real orders.
- Yahoo Finance is retained only for diagnostics; it is not the Sniper signal source.
- The Android Sniper area currently exposes settings. A dedicated signal/history/results screen and verified FCM registration/notification flow still need to be completed and tested before calling the feature production-ready.
- GitHub Actions scheduling is best effort. Do not use this workflow as a high-frequency execution service.
