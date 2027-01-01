#!/usr/bin/env node
/**
 * Sniper market-data diagnostics only.
 * No signal generation, FCM delivery, or broker orders.
 * Yahoo Finance remains an unofficial temporary data source.
 */
import { writeFile } from "node:fs/promises";

const SYMBOLS = [
  "EURUSD=X", "GBPUSD=X", "USDJPY=X", "USDCHF=X", "AUDUSD=X",
  "USDCAD=X", "NZDUSD=X", "EURGBP=X", "EURJPY=X", "GBPJPY=X",
  "EURCHF=X", "EURAUD=X", "EURCAD=X", "GBPAUD=X", "AUDJPY=X",
  "AUDCAD=X", "AUDCHF=X", "CADJPY=X", "CHFJPY=X", "GC=F"
];
const SOURCE_INTERVAL = 5 * 60_000;
const FRESHNESS_LIMIT_MINUTES = 15;
const NOW = Date.now();
const HOSTS = ["query1.finance.yahoo.com", "query2.finance.yahoo.com"];

function aggregate(candles, minutes) {
  const span = minutes * 60_000;
  const expected = minutes / 5;
  const buckets = new Map();
  for (const c of candles) {
    const start = Math.floor(c.time / span) * span;
    const bucket = buckets.get(start) ?? [];
    bucket.push(c);
    buckets.set(start, bucket);
  }
  return [...buckets.entries()]
    .filter(([, bars]) => {
      bars.sort((a, b) => a.time - b.time);
      return bars.length === expected &&
        bars.every((bar, i) => i === 0 || bar.time - bars[i - 1].time === SOURCE_INTERVAL);
    })
    .map(([time, bars]) => ({
      time,
      open: bars[0].open,
      high: Math.max(...bars.map(x => x.high)),
      low: Math.min(...bars.map(x => x.low)),
      close: bars.at(-1).close,
      count: bars.length
    }))
    .sort((a, b) => a.time - b.time);
}

function parseCandles(result) {
  const timestamps = result?.timestamp ?? [];
  const q = result?.indicators?.quote?.[0];
  if (!q) return { candles: [], missingOhlc: timestamps.length };
  const byTime = new Map();
  let missingOhlc = 0;
  let invalidOhlc = 0;
  for (let i = 0; i < timestamps.length; i++) {
    const raw = [q.open?.[i], q.high?.[i], q.low?.[i], q.close?.[i]];
    if (raw.some(v => v === null || v === undefined)) {
      missingOhlc++;
      continue;
    }
    const [open, high, low, close] = raw.map(Number);
    if (![open, high, low, close].every(Number.isFinite) ||
        open <= 0 || close <= 0 || low <= 0 ||
        high < Math.max(open, high, low, close) ||
        low > Math.min(open, high, low, close)) {
      invalidOhlc++;
      continue;
    }
    const time = Number(timestamps[i]) * 1000;
    if (!Number.isFinite(time)) {
      invalidOhlc++;
      continue;
    }
    byTime.set(time, { time, open, high, low, close });
  }
  return {
    candles: [...byTime.values()].sort((a, b) => a.time - b.time),
    missingOhlc,
    invalidOhlc
  };
}

async function requestChart(symbol, host) {
  const url = `https://${host}/v8/finance/chart/${encodeURIComponent(symbol)}?interval=5m&range=5d`;
  const response = await fetch(url, {
    headers: { "user-agent": "Mozilla/5.0 TradingMasterSniperDiagnostics/2.0", accept: "application/json" },
    cache: "no-store",
    signal: AbortSignal.timeout(12_000)
  });
  if (!response.ok) {
    const error = new Error(`HTTP ${response.status} from ${host}`);
    error.httpStatus = response.status;
    throw error;
  }
  const payload = await response.json();
  if (payload?.chart?.error) throw new Error(String(payload.chart.error.description ?? "Yahoo chart error"));
  const result = payload?.chart?.result?.[0];
  if (!result) throw new Error(`No chart result from ${host}`);
  return result;
}

async function checkSymbol(symbol) {
  const errors = [];
  for (const host of HOSTS) {
    for (let attempt = 1; attempt <= 2; attempt++) {
      try {
        const result = await requestChart(symbol, host);
        const parsed = parseCandles(result);
        const closed = parsed.candles.filter(c => c.time + SOURCE_INTERVAL <= NOW);
        let gaps = 0;
        for (let i = 1; i < closed.length; i++) {
          if (closed[i].time - closed[i - 1].time > SOURCE_INTERVAL) gaps++;
        }
        const latest = closed.at(-1) ?? null;
        const ageMinutes = latest ? Math.max(0, Math.floor((NOW - (latest.time + SOURCE_INTERVAL)) / 60_000)) : null;
        const bars10m = aggregate(closed, 10);
        const bars15m = aggregate(closed, 15);
        const enough = closed.length >= 120 && bars10m.length >= 60 && bars15m.length >= 40;
        const fresh = latest !== null && ageMinutes <= FRESHNESS_LIMIT_MINUTES;
        const status = parsed.invalidOhlc > 0 ? "INVALID_OHLC" :
          !enough ? "INSUFFICIENT_HISTORY" :
          fresh ? "FRESH_DATA" : "STALE_DATA";
        return {
          symbol, status, provider: "Yahoo Finance (unofficial; diagnostic only)",
          host, sourceInterval: "5m", candles5m: closed.length,
          derivedCandles10m: bars10m.length, derivedCandles15m: bars15m.length,
          latestClosedCandleUtc: latest ? new Date(latest.time).toISOString() : null,
          latestCandleAgeMinutes: ageMinutes,
          invalidOhlc: parsed.invalidOhlc, missingOhlc: parsed.missingOhlc,
          gapsOver5m: gaps, retryCount: attempt - 1,
          fallbackHostUsed: host !== HOSTS[0],
          freshnessLimitMinutes: FRESHNESS_LIMIT_MINUTES,
          note: "Freshness alone does not prove executable broker-price accuracy. Market holidays are not inferred."
        };
      } catch (error) {
        errors.push(String(error).slice(0, 180));
        const status = error?.httpStatus;
        if (attempt < 2 && (status === 429 || status >= 500 || !status)) {
          await new Promise(resolve => setTimeout(resolve, 500 * attempt));
          continue;
        }
        break;
      }
    }
  }
  return {
    symbol, status: "PROVIDER_ERROR", provider: "Yahoo Finance (unofficial; diagnostic only)",
    errors: errors.slice(-4), candles5m: 0, retryCount: 3
  };
}

const results = [];
for (let i = 0; i < SYMBOLS.length; i += 2) {
  results.push(...await Promise.all(SYMBOLS.slice(i, i + 2).map(checkSymbol)));
}
const summary = {
  generatedAtUtc: new Date(NOW).toISOString(),
  stage: "MARKET_DATA_DIAGNOSTICS",
  signalGeneration: "DISABLED",
  paperTradingOnly: true,
  realOrders: false,
  pushNotifications: false,
  symbolsChecked: results.length,
  freshData: results.filter(x => x.status === "FRESH_DATA").length,
  staleData: results.filter(x => x.status === "STALE_DATA").length,
  invalidData: results.filter(x => x.status === "INVALID_OHLC").length,
  providerOrHistoryProblems: results.filter(x => ["PROVIDER_ERROR", "INSUFFICIENT_HISTORY"].includes(x.status)).length,
  fallbackHostCount: results.filter(x => x.fallbackHostUsed).length,
  retryCount: results.reduce((n, x) => n + (x.retryCount ?? 0), 0),
  results
};
await writeFile("sniper-market-diagnostics.json", JSON.stringify(summary, null, 2));
console.log(JSON.stringify(summary, null, 2));
