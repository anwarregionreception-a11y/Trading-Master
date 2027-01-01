# Sniper Trading Firestore schema

Sniper Trading uses the existing Firebase project. No second database is created.

## `sniper_settings/{user_id}`
- `gold_enabled`: whether this user receives XAU/USD signals (default true).
- `asian_session_enabled`: kept true by the app; the scanner's fixed window is 05:00–14:00 Asia/Karachi.
- `news_paused`: manual pause; when true, no new Sniper signals are delivered to this user.
- `max_signals_per_day`: integer 1–10 (default 10).
- `timezone`: `Asia/Karachi`.
- `updated_at`: Firestore timestamp.

## `sniper_signals/{signal_id}`
Server-written, user-scoped paper signals:
`id, user_id, pair, timeframe, direction, entry, stopLoss, tp1, tp2, atr, checks, score, status, candleTimeUtc, checkedAtUtc, created_at, karachi_day, paper_trading_only, real_orders`.

Signal IDs are deterministic for user/pair/timeframe/candle/direction, preventing duplicate publication. The uploader checks the user's daily cap before publishing. Clients can read only their own signals; clients cannot create or edit them.

## `sniper_scan_log/{log_id}`
Server-written diagnostic report, provider status, candidate count, published count, and scan diagnostics. Owner-only client read.

## Push tokens\n\nAndroid registers a token at `users/{uid}/fcm_tokens/{token_hash}`. The user can read/write only their own token documents. Firebase Admin sends messages to these tokens after a new signal is created.\n\n## Server credentials
- `FIREBASE_SERVICE_ACCOUNT_JSON`: GitHub Actions secret for Firebase Admin writes.
- `TWELVEDATA_API_KEY`: GitHub Actions secret for market data.
Never commit either credential or paste it into chat.

## Safety
- Paper trading only; no MT5/ broker integration and no real order execution.
- FCM tokens are stored under `users/{uid}/fcm_tokens`; server sends push notifications for newly published signals. Android 13+ notification permission is required.
- Yahoo Finance remains diagnostic-only. Sniper candidates require fresh Twelve Data 5m candles and complete 10m/15m aggregation.
- GitHub scheduled Actions are best-effort, not a guaranteed low-latency trading service.
