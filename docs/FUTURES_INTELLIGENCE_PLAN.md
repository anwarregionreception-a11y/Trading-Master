# Futures Intelligence — implementation plan

## Confirmed settings
- Exchange: Binance USDⓈ-M perpetual futures.
- Mode: demo / paper analysis only.
- Execution: signals only. Never submit, amend, or cancel a real or demo exchange order from this section.
- Universe: every eligible, currently trading USDT-margined perpetual contract from Binance Exchange Information. Exclude delivery contracts, non-USDT quote assets, suspended contracts and invalid/illiquid markets.
- Timeframes: 4H market regime, 1H structure and support/resistance, 15m closed-candle entry confirmation.
- Minimum planned reward/risk: 1:2 after estimated fees and slippage.
- Initial demo risk policy: 0.5% account-equity risk per signal for sizing examples; leverage guidance is informational and capped at 3x in the first demo release.

## Existing project integration
The repository is an Android Kotlin + Jetpack Compose app (com.trademaster.app). Existing reusable components include:
- app/src/main/java/com/trademaster/app/data/Binance.kt — Binance public market-data client and spot/futures source switch.
- app/src/main/java/com/trademaster/app/engine/Strategies.kt — candle context, indicators and technical strategies.
- app/src/main/java/com/trademaster/app/engine/Scan.kt — signal model, TP/SL lifecycle and signal statistics.
- app/src/main/java/com/trademaster/app/engine/DayTrader.kt — existing paper-trading risk checks and sizing concepts.
- app/src/main/java/com/trademaster/app/ui/MainVM.kt — navigation, market state and app-level coroutines.
- app/src/main/java/com/trademaster/app/ui/HubScreens.kt and MainActivity.kt — Crypto Desk navigation and Compose screen routing.

The new section is additive and must not break Spot, Forex, Day Trader, Scanner, Backtest or Paper Trading.

## Proposed navigation and screen
Add a Crypto Desk tile named FUTURES INTELLIGENCE.

The screen should show:
1. Market summary: eligible contracts, scanned, skipped, data errors, LONG / SHORT / WAIT counts and last scan time.
2. Filters: LONG / SHORT / all, minimum strategy confirmations, minimum 24h quote volume and symbol search.
3. Signal list: symbol, side, entry zone, current price, SL, TP1/TP2, R:R, leverage guidance, confirmations and signal age.
4. Signal detail: 4H trend, 1H support/resistance, 15m setup, strategy-by-strategy evidence, volume/OI/funding/spread facts, invalidation and risk calculation.
5. Strategy evidence: each strategy shown as CONFIRMED / NOT CONFIRMED / CONFLICT.
6. History: TP, SL, expired or invalidated outcomes, simulated net R after fees and timestamps. A model score must never be labelled as a win probability.

## Market data layer
Create a dedicated Futures data interface rather than silently reusing spot endpoint assumptions.

Required public USDⓈ-M endpoints:
- GET /fapi/v1/exchangeInfo — contract universe and filters.
- GET /fapi/v1/ticker/24hr — 24h volume and change.
- GET /fapi/v1/klines — 4h, 1h and 15m candles.
- GET /fapi/v1/premiumIndex — mark price, index price and funding context.
- GET /fapi/v1/openInterest — current open interest per symbol.
- GET /fapi/v1/depth or book ticker — liquidity and bid/ask spread.

Only completed candles may create a signal. The in-progress candle may be shown as live price context but must not trigger a signal.

Use bounded concurrency (initial target 4–6 symbols at a time), request pacing, exponential backoff for 429/5xx, cancellation when leaving the screen and cached Exchange Information. Scan all eligible contracts in batches; do not use a hard-coded top-40 list. Show partial-scan status and failed-symbol counts rather than pretending every symbol was analyzed.

Public market-data endpoints do not require API keys. Account credentials are not part of this signals-only feature.

## Strategy engine
Implement deterministic, testable pure Kotlin analysis functions. Each strategy returns evidence, direction, trigger price/zone, invalidation level and a human-readable reason.

### 4H regime — trend following and moving averages
- Calculate EMA 20 / 50 / 200, swing structure and ADX(14).
- Bullish regime requires aligned bullish structure and price/EMA confirmation; bearish regime mirrors it.
- If structure and averages disagree, regime is MIXED and the scanner must not force a directional signal.

### 1H structure — support and resistance
- Detect confirmed swing highs/lows using closed candles only.
- Cluster nearby pivots using an ATR-based tolerance; rank zones by recency and repeated reactions.
- Keep support and resistance as zones, not falsely precise single-price levels.

### 15m setup — breakout and pullback
- Breakout: candle close beyond a confirmed 1H zone, with volume expansion (initial default: volume > 20-bar average × 1.3) and no immediate close back inside the zone.
- Pullback: after a valid 4H trend and 1H break/continuation, wait for a retest of the broken zone or EMA 20/50 area; require a 15m rejection/continuation close.
- Require 4H and 1H directional alignment for standard trend-following entries. A counter-trend reversal may be shown as WATCH only until separately validated.

### Chart patterns
Detect only defined, closed-candle patterns (double top/bottom, head-and-shoulders, inverse H&S, triangles). Each pattern must expose pivots, neckline/boundary, confirmation close and invalidation. Unconfirmed shapes are WATCH, not a trade-ready signal.

### Spread analysis
Treat spread trading as a separate relative-value watchlist, not a normal directional LONG/SHORT signal. Compare only explicitly defined related contracts/pairs and normalize the spread; show funding, basis, correlation window and divergence. Do not recommend a spread trade until both legs, hedge ratio, execution costs and leg risk are modeled and tested. First release can show spread opportunities as informational WATCH cards.

## Signal decision and ranking
- Each signal must be explainable: list exact evidence and strategy confirmations.
- Require at least 4H directional regime + 1H structure + 15m closed-candle trigger + volume confirmation.
- Conflicting directional evidence => WAIT / NO TRADE.
- Rank by evidence quality, liquidity, freshness and net reward/risk, not an uncalibrated AI confidence claim.
- Deduplicate the same symbol/direction/setup; update an existing signal rather than creating one on every scan.
- Expire a signal when invalidated, stale, or price has already reached TP/SL.
- If SL and TP are both touched within the same candle, conservatively record SL first.

## Entry, stop, targets and leverage guidance
- Entry: confirmed 15m close or clearly stated retest zone. Display when price has moved too far and entry is no longer valid.
- Stop: beyond the structural invalidation swing/zone with an ATR buffer; never use an arbitrary fixed percentage.
- TP1: minimum 2R from planned entry after estimated taker fees and conservative slippage. Optional TP2 may be 3R or the next 1H opposing zone, whichever is nearer.
- If a structural stop cannot produce net R:R >= 1:2, show NO TRADE.
- Position quantity: calculate from user-set risk amount divided by stop distance plus estimated round-trip fees/slippage.
- Leverage guidance: derive margin requirement from position notional and available paper equity; display a conservative suggested range and estimated liquidation buffer. Initial demo cap is 3x isolated. If liquidation could occur before the stop with a safety buffer, reject the leverage suggestion and show NO TRADE.
- Explain that leverage does not reduce underlying price risk; position size is the primary risk control. Never imply suggested leverage is safe or guarantees a result.

## Scan scheduling and UI lifecycle
- Manual SCAN NOW plus optional periodic refresh while screen is open.
- Initial scan interval: 5 minutes, with 15m closed-candle checks; do not rescan every symbol every few seconds.
- Refresh ticker/mark/funding more frequently than candles, but cache candle history by symbol/timeframe.
- Pause work when app is backgrounded or screen is closed; resume with a fresh scan.
- Display last successful scan time and data age on every signal.

## Testing and acceptance criteria
Unit tests:
- EMA / ADX and swing-point calculations.
- Support/resistance clustering and zone invalidation.
- Breakout false-positive rejection (close back inside zone).
- Pullback confirmation and volume threshold.
- Long and short symmetry.
- Chart pattern confirmation and invalidation.
- Net R:R after fees/slippage; reject below 1:2.
- Position sizing, leverage cap and liquidation-buffer rejection.
- Conflicting strategies => WAIT.
- Stale, duplicate and expired signal handling.
- Spread watch cards do not become directional trade signals.

Integration / QA:
- Validate exchangeInfo filtering against live public metadata.
- Test full-universe scanning with rate-limit handling.
- Test offline, 429, 5xx, partial failures and navigation cancellation.
- Confirm no authenticated order endpoint is called anywhere in this feature.
- Confirm no API key or secret is stored in source code, Firebase documents or logs.
- Build APK and run unit tests through GitHub Actions before merging.

## Delivery phases
1. Foundation: Futures market-data client, contract universe, rate-safe batching, tests.
2. Analysis engine: 4H trend, 1H zones, 15m breakout/pullback, volume and moving-average evidence.
3. Risk engine: structural SL, net 1:2 TP, position sizing, conservative leverage guidance and liquidation buffer.
4. UI: Futures Intelligence dashboard, filters, signal details, explanations and history.
5. Advanced analysis: chart patterns, open interest/funding context and spread watchlist.
6. Validation: historical backtest with fees/slippage, walk-forward checks, demo observation and APK QA.

## Release gate
Do not enable a signal as TRADE-READY until it passes 4H / 1H / 15m alignment, volume, freshness, structural stop, net 1:2 reward/risk, liquidity and leverage/liquidation checks. No live execution is in scope for this feature.


## Delivery status — 2027-01-02

Implemented on `feature/futures-intelligence-spec`:
- Binance USDⓈ-M public contract discovery and full eligible USDT perpetual scan.
- Bounded scan concurrency, closed-candle-only signals, 4H / 1H / 15m analysis, volume confirmation, structural stops and cost-adjusted 1:2 target check.
- Futures Intelligence dashboard and signal evidence.
- Defined chart-pattern detectors with tests, plus historical strategy and chart-pattern backtest with in-sample / out-of-sample reporting.
- Relative-value spread WATCH analysis for up to the 12 highest-quote-volume contracts from the scan. It uses rolling log-price regression, correlation and z-score thresholds. It is explicitly informational and does not construct or execute paired orders.
- Position sizing calculator using 0.5% illustrative account risk and estimated round-trip costs. The UI shows a clearly labelled 1,000 USDT example; it is not connected to the user's actual demo balance.
- GitHub Actions verification and debug APK artifact.

Known release limitations — do not treat these as completed:
- Spread watch is not a validated cointegration strategy; it does not yet model hedge-leg fills, funding on both legs, borrow/maintenance tiers, execution costs per leg or paired stop logic.
- Position sizing is an example calculator. Actual Binance account equity, symbol filters/lot size, maintenance-margin brackets and liquidation prices are not fetched; the app must not present the 3x margin illustration as a safe leverage recommendation.
- A local on-device paper signal journal now persists up to 200 records and tracks TP / SL / 24-hour expiry from later closed 15m candles; it is not cloud-synced and may miss an intermediate touch if the app is not scanning during that candle.
- Pattern backtest is exploratory and needs larger out-of-sample samples and paper observation; it is not proof of profitability.
- The scanner's 0.16% round-trip cost is an estimate. Configure actual account fees and realistic slippage before relying on net R:R.
- Demo API key integration remains deferred because this release is signals-only and uses public endpoints.

Release rule: retain signals-only behavior. Do not merge or advertise as production-ready until the remaining limitations above are either implemented and tested or explicitly accepted as out of scope.
