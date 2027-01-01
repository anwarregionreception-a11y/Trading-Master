#!/usr/bin/env node
/**
 * Sniper market-data diagnostics only.
 * No signal generation, Firestore writes, FCM delivery, or broker orders.
 * Uses Yahoo Finance's unofficial chart endpoint as a temporary diagnostic source.
 */
import { writeFile } from "node:fs/promises";

const SYMBOLS = [
  "EURUSD=X", "GBPUSD=X", "USDJPY=X", "USDCHF=X", "AUDUSD=X",
  "USDCAD=X", "NZDUSD=X", "EURGBP=X", "EURJPY=X", "GBPJPY=X",
  "EURCHF=X", "EURAUD=X", "EURCAD=X", "GBPAUD=X", "AUDJPY=X",
  "AUDCAD=X", "AUDCHF=X", "CADJPY=X", "CHFJPY=X", "GC=F"
];
const SOURCE_INTERVAL = 5 * 60_000;
const NOW = Date.now();

function marketOpenUtc(ms) {
  const d = new Date(ms);
  const day = d.getUTCDay();
  const minutes = d.getUTCHours() * 60 + d.getUTCMinutes();
  // Approximate global FX session: Sunday 21:00 UTC through Friday 21:00 UTC.
  if (day === 6 || day === 0 && minutes < 21 * 60) return false;
  if (day === 5 && minutes >= 21 * 60) return false;
  return true;
}

function aggregate(candles, minutes) {
  const span = minutes * 60_000;
  const buckets = new Map();
  for (const c of candles) {
    const start = Math.floor(c.time / span) * span;
    const entry = buckets.get(start);
    if (!entry) buckets.set(start, { time: start, open: c.open, high: c.high, low: c.low, close: c.close, count: 1 });
    else {
      entry.high = Math.max(entry.high, c.high);
      entry.low = Math.min(entry.low, c.low);
      entry.close = c.close;
      entry.count += 1;
    }
  }
  return [...buckets.values()].filter(b => b.count === minutes / 5).sort((a, b) => a.time - b.time);
}

async function checkSymbol(symbol) {
  const url = `https://query1.finance.yahoo.com/v8/finance/chart/${encodeURIComponent(symbol)}?interval=5m&range=5d`;
  try {
    const response = await fetch(url, {
      headers: { "user-agent": "Mozilla/5.0 TradingMasterSniperDiagnostics/1.0" },
      signal: AbortSignal.timeout(15_000)
    });
    if (!response.ok) return { symbol, status: "PROVIDER_ERROR", httpStatus: response.status, candles5m: 0 };
    const payload = await response.json();
    const result = payload?.chart?.result?.[0];
    const timestamps = result?.timestamp ?? [];
    const q = result?.indicators?.quote?.[0];
    if (!q) return { symbol, status: "NO_DATA", candles5m: 0 };

    const candles = timestamps.flatMap((t, i) => {
      const raw = [q.open?.[i], q.high?.[i], q.low?.[i], q.close?.[i]];
      if (raw.some(value => value === null || value === undefined)) return [];
      const [open, high, low, close] = raw.map(Number);
      const candle = { time: Number(t) * 1000, open, high, low, close };
      return Number.isFinite(candle.time) && [open, high, low, close].every(Number.isFinite) ? [candle] : [];
    });

    const closed = candles.filter(c => c.time + SOURCE_INTERVAL <= NOW);
    let invalid = 0;
    let gaps = 0;
    for (let i = 0; i < closed.length; i++) {
      const c = closed[i];
      if (c.open <= 0 || c.high < Math.max(c.open, c.close, c.low) || c.low > Math.min(c.open, c.close, c.high)) invalid++;
      if (i > 0 && c.time - closed[i - 1].time > SOURCE_INTERVAL) gaps++;
    }
    const latest = closed.at(-1) ?? null;
    const ageMinutes = latest ? Math.floor((NOW - (latest.time + SOURCE_INTERVAL)) / 60_000) : null;
    const bars10m = aggregate(closed, 10);
    const bars15m = aggregate(closed, 15);
    const fresh = latest !== null && ageMinutes <= 15;
    const enough = closed.length >= 120 && bars10m.length >= 60 && bars15m.length >= 40;
    const status = invalid > 0 ? "INVALID_OHLC" :
      !enough ? "INSUFFICIENT_HISTORY" :
      fresh ? "FRESH_DATA" : "STALE_DATA";

    return {
      symbol,
      status,
      provider: "Yahoo Finance (unofficial; diagnostic only)",
      sourceInterval: "5m",
      candles5m: closed.length,
      derivedCandles10m: bars10m.length,
      derivedCandles15m: bars15m.length,
      latestClosedCandleUtc: latest ? new Date(latest.time).toISOString() : null,
      latestCandleAgeMinutes: ageMinutes,
      invalidOhlc: invalid,
      gapsOver5m: gaps,
      freshnessNote: "Freshness is measured from the latest candle; market holidays are not inferred."
    };
  } catch (error) {
    return { symbol, status: "FETCH_ERROR", error: String(error).slice(0, 240), candles5m: 0 };
  }
}

const results = [];
for (let i = 0; i < SYMBOLS.length; i += 4) {
  const batch = SYMBOLS.slice(i, i + 4);
  results.push(...await Promise.all(batch.map(checkSymbol)));
}
const summary = {
  generatedAtUtc: new Date(NOW).toISOString(),
  stage: "MARKET_DATA_DIAGNOSTICS",
  signalGeneration: "DISABLED",
  paperTradingOnly: true,
  realOrders: false,
  firestoreWrites: false,
  pushNotifications: false,
  symbolsChecked: results.length,
  freshData: results.filter(x => x.status === "FRESH_DATA").length,
  staleData: results.filter(x => x.status === "STALE_DATA").length,
  invalidData: results.filter(x => x.status === "INVALID_OHLC").length,
  providerOrHistoryProblems: results.filter(x => ["PROVIDER_ERROR", "FETCH_ERROR", "NO_DATA", "INSUFFICIENT_HISTORY"].includes(x.status)).length,
  results
};
await writeFile("sniper-market-diagnostics.json", JSON.stringify(summary, null, 2));
console.log(JSON.stringify(summary, null, 2));
