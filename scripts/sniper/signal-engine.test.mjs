import test from "node:test";
import assert from "node:assert/strict";
import { aggregateCandles, evaluateTimeframe, evaluateAllTimeframes } from "./signal-engine.mjs";

function bars(count = 120) {
  const start = Date.UTC(2027, 0, 2, 0, 0, 0);
  return Array.from({ length: count }, (_, i) => {
    const close = 1.1 + i * 0.0001;
    return { time: start + i * 300_000, open: close - 0.00002, high: close + 0.00005, low: close - 0.00005, close, volume: 1 };
  });
}

test("10m and 15m aggregation only uses complete consecutive 5m groups", () => {
  const input = bars(12);
  assert.equal(aggregateCandles(input, 10).length, 6);
  assert.equal(aggregateCandles(input, 15).length, 4);
  input.splice(2, 1);
  assert.ok(aggregateCandles(input, 10).length < 6);
  assert.ok(aggregateCandles(input, 15).length < 4);
});

test("incomplete or gapped candle history never emits a signal", () => {
  const input = bars(120);
  input[80].time += 60_000;
  const result = evaluateTimeframe("EUR/USD", "5m", input);
  assert.equal(result.status, "NO_TRADE");
});

test("four-of-five is NO_TRADE and never promoted to a signal", () => {
  const result = evaluateAllTimeframes("EUR/USD", bars(120));
  assert.equal(result.length, 3);
  assert.ok(result.every(x => x.status === "NO_TRADE" || x.status === "SIGNAL"));
  assert.ok(result.every(x => x.status !== "SIGNAL" || x.score === 5));
});
