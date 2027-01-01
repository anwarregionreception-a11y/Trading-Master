# Sniper Trading Firestore schema

Sniper Trading extends the existing Firebase project. It does not create a second database.

Firestore collections are created on first write (they are not SQL tables):

## `sniper_settings/{user_id}`
- `api_key`: optional provider key entered by the account owner (never put in source code)
- `telegram_token`: private bot token entered by the account owner
- `telegram_chat_id`: destination chat ID
- `gold_enabled`: boolean, default true
- `asian_session_enabled`: boolean, default true
- `max_signals_per_day`: integer, default 10 (bounded 1..10)
- `timezone`: `Asia/Karachi`
- `updated_at`: Firestore timestamp

The current settings screen writes only the signed-in user's document. The Firestore rules added in this change permit an active account to read/write only its own settings document.

## `sniper_signals/{signal_id}`
Server-written, owner/user-scoped signal documents:
`id, user_id, pair, timeframe, direction, entry, stop_loss, tp1, tp2, rsi, adx, point1, point2, point3, point4, point5, session, status, result_pips, result_r, created_at, closed_at`.

## `sniper_scan_log/{log_id}`
Server-written scan log documents:
`id, scan_time, pairs_scanned, signals_found, error`.

The Cloudflare worker will use a server-side Firebase Admin credential stored as a Cloudflare secret. Never commit a service-account JSON file or API/bot credentials to this repository.

## Initial operational defaults
- Gold enabled
- Asian session filter enabled
- Maximum 10 signals per user per day
- Timezone Asia/Karachi
- Monday-Friday scan schedule
- News filter manual
- Until a provider key/worker deployment is configured and validated, the app must display DEMO / NOT RUNNING rather than claiming background scans are active.

## Market-data caveat
The existing Android Forex source is Yahoo Finance's unofficial chart endpoint. It has no published service-level agreement or guaranteed request quota. It must be load-tested from Cloudflare before the worker can be marked Running. Do not claim guaranteed 1-minute scanning or generate signals from missing/stale candles.
