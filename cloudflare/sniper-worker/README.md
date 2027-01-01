# Trading Master — Sniper Cloudflare Worker

This is the first deployment stage: **health + market-data diagnostics only**.

## Current safety state

- Signal generation is disabled.
- No BUY/SELL calls are produced.
- No broker or real-order integration exists.
- No Firebase service-account credential is needed for this diagnostic stage.
- Do not add a Cron Trigger yet. The scheduled handler intentionally logs and exits.

## Deploy in the Cloudflare dashboard

1. Open the Worker named `trading-master-sniper`.
2. Open **Edit Code**.
3. Replace the Hello World source with the complete contents of `src/index.js`.
4. Save and Deploy.
5. Open the Worker URL followed by `/health`.
6. Test `/market-check?symbol=EURUSD%3DX`.

The health response must show:
- `stage: MARKET_DATA_DIAGNOSTICS`
- `signalGeneration: DISABLED`
- `paperTradingOnly: true`

The market-check response reports the number and age of Yahoo Finance 5-minute candles. A failed or stale response means the provider is not suitable for production scanning.

## Approved diagnostic symbols

The source allowlists the approved FX pairs and `GC=F` (gold futures proxy). This is a data-feed diagnostic only; it does not imply that Yahoo quotes match a broker's executable prices. Yahoo Finance is unofficial and can throttle, delay, or change its response.

## Next stage — not enabled here

Before adding Cron or publishing signals, the project must:
1. Port and test the approved Sniper 5/5 scoring rules from the Android engine.
2. Validate closed candles, gaps, and staleness independently for 5m, 10m, and 15m.
3. Add Firebase server authentication using a Cloudflare secret (never commit credentials).
4. Write scoped signals and scan logs to Firestore.
5. Add deduplication, per-user daily limits, status tracking, and notification delivery.
6. Pass end-to-end tests against live provider responses.

Never mark the Worker as Running until those checks pass.
