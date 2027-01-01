/**
 * Pure Sniper signal engine. No network calls and no order execution.
 * Signals are emitted only when all five independent checks agree.
 */
export const TIMEFRAMES = ["5m", "10m", "15m"];
const MIN_BARS = 80;

export function validateCandles(candles, intervalMs) {
  if (!Array.isArray(candles) || candles.length < MIN_BARS) return false;
  let previous = 0;
  for (const c of candles) {
    if (![c.time, c.open, c.high, c.low, c.close].every(Number.isFinite)) return false;
    if (c.time <= previous || c.open <= 0 || c.low <= 0 ||
        c.high < Math.max(c.open, c.close, c.low) ||
        c.low > Math.min(c.open, c.close, c.high)) return false;
    if (previous && c.time - previous !== intervalMs) return false;
    previous = c.time;
  }
  return true;
}

export function aggregateCandles(candles, minutes) {
  const sourceMs = 5 * 60_000;
  const targetMs = minutes * 60_000;
  if (![10, 15].includes(minutes)) throw new Error("Only 10m and 15m aggregation is supported");
  const buckets = new Map();
  for (const candle of candles) {
    const start = Math.floor(candle.time / targetMs) * targetMs;
    const list = buckets.get(start) ?? [];
    list.push(candle);
    buckets.set(start, list);
  }
  return [...buckets.entries()].sort((a, b) => a[0] - b[0]).flatMap(([time, bars]) => {
    bars.sort((a, b) => a.time - b.time);
    if (bars.length !== minutes / 5 ||
        bars.some((bar, i) => i > 0 && bar.time - bars[i - 1].time !== sourceMs)) return [];
    return [{
      time, open: bars[0].open,
      high: Math.max(...bars.map(x => x.high)),
      low: Math.min(...bars.map(x => x.low)),
      close: bars.at(-1).close,
      volume: bars.reduce((n, x) => n + (x.volume ?? 0), 0)
    }];
  });
}

function ema(values, period) {
  if (values.length < period) return [];
  const k = 2 / (period + 1);
  const out = Array(values.length).fill(null);
  let seed = values.slice(0, period).reduce((a, b) => a + b, 0) / period;
  out[period - 1] = seed;
  for (let i = period; i < values.length; i++) {
    seed = values[i] * k + seed * (1 - k);
    out[i] = seed;
  }
  return out;
}
function rsi(values, period = 14) {
  if (values.length <= period) return [];
  let gain = 0, loss = 0;
  for (let i = 1; i <= period; i++) {
    const d = values[i] - values[i - 1];
    gain += Math.max(0, d); loss += Math.max(0, -d);
  }
  let avgGain = gain / period, avgLoss = loss / period;
  const out = Array(values.length).fill(null);
  out[period] = avgLoss === 0 ? 100 : 100 - 100 / (1 + avgGain / avgLoss);
  for (let i = period + 1; i < values.length; i++) {
    const d = values[i] - values[i - 1];
    avgGain = (avgGain * (period - 1) + Math.max(0, d)) / period;
    avgLoss = (avgLoss * (period - 1) + Math.max(0, -d)) / period;
    out[i] = avgLoss === 0 ? 100 : 100 - 100 / (1 + avgGain / avgLoss);
  }
  return out;
}
function atr(candles, period = 14) {
  const tr = candles.map((c, i) => i === 0 ? c.high - c.low :
    Math.max(c.high - c.low, Math.abs(c.high - candles[i - 1].close), Math.abs(c.low - candles[i - 1].close)));
  return ema(tr, period);
}
function mean(values) {
  const xs = values.filter(Number.isFinite);
  return xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : NaN;
}

/**
 * Five checks: EMA alignment, RSI momentum, MACD direction, 20-bar breakout,
 * and ATR expansion. A 4/5 result is deliberately NO TRADE.
 */
export function evaluateTimeframe(pair, timeframe, candles, now = Date.now()) {
  const intervalMs = Number.parseInt(timeframe, 10) * 60_000;
  if (!validateCandles(candles, intervalMs)) {
    return { pair, timeframe, status: "NO_TRADE", score: 0, reason: "INSUFFICIENT_OR_GAPPED_DATA" };
  }
  const last = candles.length - 1;
  const closes = candles.map(c => c.close);
  const e9 = ema(closes, 9), e21 = ema(closes, 21), e50 = ema(closes, 50);
  const r = rsi(closes), a = atr(candles);
  const macdLine = closes.map((_, i) => e9[i] == null || ema(closes, 26)[i] == null ? null : e9[i] - ema(closes, 26)[i]);
  const macdSignal = ema(macdLine.map(v => v ?? 0), 9);
  const hist = macdLine.map((v, i) => v == null || macdSignal[i] == null ? null : v - macdSignal[i]);
  const recent = candles.slice(Math.max(0, last - 20), last);
  const priorHigh = Math.max(...recent.map(c => c.high));
  const priorLow = Math.min(...recent.map(c => c.low));
  const atrNow = a[last];
  const atrBaseline = mean(a.slice(Math.max(0, last - 30), last));
  const close = closes[last];
  if (![e9[last], e21[last], e50[last], r[last], hist[last], atrNow, atrBaseline].every(Number.isFinite)) {
    return { pair, timeframe, status: "NO_TRADE", score: 0, reason: "INDICATOR_WARMUP" };
  }

  const longChecks = [
    close > e9[last] && e9[last] > e21[last] && e21[last] > e50[last],
    r[last] >= 50 && r[last] <= 70,
    hist[last] > 0 && hist[last] > (hist[last - 1] ?? 0),
    close > priorHigh,
    atrNow > atrBaseline
  ];
  const shortChecks = [
    close < e9[last] && e9[last] < e21[last] && e21[last] < e50[last],
    r[last] >= 30 && r[last] <= 50,
    hist[last] < 0 && hist[last] < (hist[last - 1] ?? 0),
    close < priorLow,
    atrNow > atrBaseline
  ];
  const longScore = longChecks.filter(Boolean).length;
  const shortScore = shortChecks.filter(Boolean).length;
  const side = longScore === 5 ? "BUY" : shortScore === 5 ? "SELL" : null;
  if (!side) return {
    pair, timeframe, status: "NO_TRADE", score: Math.max(longScore, shortScore),
    reason: "STRICT_5_OF_5_NOT_MET", buyScore: longScore, sellScore: shortScore,
    checkedAtUtc: new Date(now).toISOString()
  };

  const risk = atrNow * 1.5;
  const entry = close;
  const stopLoss = side === "BUY" ? entry - risk : entry + risk;
  const tp1 = side === "BUY" ? entry + risk : entry - risk;
  const tp2 = side === "BUY" ? entry + risk * 2 : entry - risk * 2;
  return {
    pair, timeframe, status: "SIGNAL", direction: side, score: 5,
    entry, stopLoss, tp1, tp2, atr: atrNow,
    checks: side === "BUY" ? longChecks : shortChecks,
    candleTimeUtc: new Date(candles[last].time).toISOString(),
    checkedAtUtc: new Date(now).toISOString(),
    paperTradingOnly: true, realOrders: false
  };
}

export function evaluateAllTimeframes(pair, candles5m, now = Date.now()) {
  const byTimeframe = {
    "5m": candles5m,
    "10m": aggregateCandles(candles5m, 10),
    "15m": aggregateCandles(candles5m, 15)
  };
  return TIMEFRAMES.map(tf => evaluateTimeframe(pair, tf, byTimeframe[tf], now));
}
