#!/usr/bin/env node
import { writeFile } from "node:fs/promises";
import { evaluateAllTimeframes, aggregateCandles } from "./signal-engine.mjs";

const KEY = process.env.TWELVEDATA_API_KEY;
const SYMBOLS = [
  "EUR/USD", "GBP/USD", "USD/JPY", "USD/CHF", "AUD/USD", "USD/CAD", "NZD/USD",
  "EUR/GBP", "EUR/JPY", "GBP/JPY", "EUR/CHF", "EUR/AUD", "EUR/CAD",
  "GBP/AUD", "AUD/JPY", "AUD/CAD", "AUD/CHF", "CAD/JPY", "CHF/JPY", "XAU/USD"
];
const now = Date.now();
const report = {
  generatedAtUtc: new Date(now).toISOString(),
  stage: "SNIPER_SIGNAL_SCAN",
  provider: "Twelve Data",
  signalGeneration: "ENABLED_ONLY_WITH_FRESH_VALID_DATA",
  paperTradingOnly: true,
  realOrders: false,
  pushNotifications: false,
  symbolsChecked: 0,
  signals: [],
  diagnostics: [],
};

function parseTime(value) {
  const iso = String(value).replace(" ", "T") + "Z";
  const time = Date.parse(iso);
  if (!Number.isFinite(time)) throw new Error("Invalid candle timestamp");
  return time;
}
function contiguousTail(candles) {
  if (!candles.length) return [];
  const out = [candles.at(-1)];
  for (let i = candles.length - 2; i >= 0; i--) {
    if (out[0].time - candles[i].time !== 300_000) break;
    out.unshift(candles[i]);
  }
  return out.slice(-300);
}
async function fetchSymbol(symbol) {
  const url = new URL("https://api.twelvedata.com/time_series");
  url.searchParams.set("symbol", symbol);
  url.searchParams.set("interval", "5min");
  url.searchParams.set("outputsize", "500");
  url.searchParams.set("timezone", "UTC");
  url.searchParams.set("apikey", KEY);
  const response = await fetch(url, { signal: AbortSignal.timeout(15_000), headers: { accept: "application/json" } });
  if (!response.ok) throw new Error("HTTP " + response.status);
  const body = await response.json();
  if (body.status === "error" || !Array.isArray(body.values)) {
    throw new Error(String(body.message ?? body.code ?? "Provider returned no candle values").slice(0, 180));
  }
  const candles = body.values.map(v => ({
    time: parseTime(v.datetime),
    open: Number(v.open), high: Number(v.high), low: Number(v.low), close: Number(v.close),
    volume: Number(v.volume ?? 0)
  })).sort((a, b) => a.time - b.time);
  const tail = contiguousTail(candles);
  const last = tail.at(-1);
  const ageMinutes = last ? Math.floor((now - (last.time + 300_000)) / 60_000) : Infinity;
  if (ageMinutes < 0 || ageMinutes > 15) throw new Error("Stale 5m candles (" + ageMinutes + " minutes)");
  if (tail.length < 80) throw new Error("Only " + tail.length + " consecutive 5m candles available");
  return { candles: tail, ageMinutes };
}
function isWeekdayInKarachi(timestamp) {
  const parts = new Intl.DateTimeFormat("en-US", { timeZone: "Asia/Karachi", weekday: "short" }).format(new Date(timestamp));
  return !["Sat", "Sun"].includes(parts);
}
function inAsianWindow(timestamp) {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Asia/Karachi", hour: "2-digit", minute: "2-digit", hourCycle: "h23"
  }).formatToParts(new Date(timestamp));
  const h = Number(parts.find(x => x.type === "hour")?.value ?? 0);
  // Asia session filter: 05:00–14:00 Pakistan time (approximate Tokyo/London overlap boundary).
  return h >= 5 && h < 14;
}

if (!KEY) {
  report.stage = "WAITING_FOR_PROVIDER_KEY";
  report.signalGeneration = "DISABLED";
  report.diagnostics.push({ status: "CONFIGURATION_REQUIRED", message: "Add TWELVEDATA_API_KEY as a GitHub Actions secret. No signals were generated." });
} else if (!isWeekdayInKarachi(now)) {
  report.stage = "MARKET_CLOSED_WEEKEND";
  report.diagnostics.push({ status: "SKIPPED", message: "Weekday-only scan policy; no signals generated." });
} else {
  const asianEnabled = process.env.SNIPER_ASIAN_SESSION_ENABLED !== "false";
  if (asianEnabled && !inAsianWindow(now)) {
    report.stage = "OUTSIDE_ASIAN_SESSION";
    report.diagnostics.push({ status: "SKIPPED", message: "Asian-session filter is enabled; no signals generated outside 05:00–14:00 Asia/Karachi." });
  } else {
    for (let i = 0; i < SYMBOLS.length; i++) {
      const symbol = SYMBOLS[i];
      try {
        const { candles, ageMinutes } = await fetchSymbol(symbol);
        report.symbolsChecked++;
        const evaluated = evaluateAllTimeframes(symbol, candles, now);
        report.signals.push(...evaluated.filter(x => x.status === "SIGNAL"));
        report.diagnostics.push({ symbol, status: "OK", consecutive5mCandles: candles.length, latestCandleAgeMinutes: ageMinutes, timeframes: evaluated, latestCandles: { "5m": candles.at(-1), "10m": aggregateCandles(candles, 10).at(-1) ?? null, "15m": aggregateCandles(candles, 15).at(-1) ?? null } });
      } catch (error) {
        report.diagnostics.push({ symbol, status: "NO_TRADE_DATA", error: String(error).slice(0, 200) });
      }
      // Conservative pacing for the Basic API limit of 8 credits/minute.
      if (i < SYMBOLS.length - 1) await new Promise(resolve => setTimeout(resolve, 8_000));
    }
  }
}
report.signalCount = report.signals.length;
report.nearMissCount = report.diagnostics.reduce((n, d) =>
  n + (d.timeframes ?? []).filter(x => x.status === "NO_TRADE" && x.reason === "STRICT_5_OF_5_NOT_MET" && x.score === 4).length, 0);
report.maxSignalsPerDay = 10;
report.note = "Signals are rule-based paper-trading candidates, not guarantees. Verify provider coverage, latency and broker price parity before relying on them.";
await writeFile("sniper-signal-report.json", JSON.stringify(report, null, 2));
console.log(JSON.stringify({ ...report, diagnostics: report.diagnostics.map(d => ({ ...d, timeframes: d.timeframes?.map(t => ({ ...t, checks: undefined })) })) }, null, 2));
