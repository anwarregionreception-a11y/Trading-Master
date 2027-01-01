const ALLOWED_SYMBOLS = new Set([
  "EURUSD=X", "GBPUSD=X", "USDJPY=X", "USDCHF=X", "AUDUSD=X",
  "USDCAD=X", "NZDUSD=X", "EURGBP=X", "EURJPY=X", "GBPJPY=X",
  "EURCHF=X", "EURAUD=X", "EURCAD=X", "EURNZD=X", "GBPCHF=X",
  "GBPAUD=X", "GBPCAD=X", "GBPNZD=X", "AUDJPY=X", "AUDCAD=X",
  "AUDCHF=X", "AUDNZD=X", "CADJPY=X", "CADCHF=X", "CHFJPY=X",
  "NZDJPY=X", "NZDCAD=X", "NZDCHF=X", "GC=F"
]);

function json(data, status = 200) {
  return new Response(JSON.stringify(data, null, 2), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*"
    }
  });
}

function validSymbol(value) {
  return typeof value === "string" && ALLOWED_SYMBOLS.has(value);
}

async function marketCheck(symbol) {
  const encoded = encodeURIComponent(symbol);
  const url = `https://query1.finance.yahoo.com/v8/finance/chart/${encoded}?interval=5m&range=5d`;
  const response = await fetch(url, {
    headers: { "user-agent": "Mozilla/5.0 TradingMasterSniper/1.0" },
    cf: { cacheTtl: 0, cacheEverything: false }
  });

  if (!response.ok) {
    return {
      ok: false,
      symbol,
      providerStatus: response.status,
      error: "Market-data provider rejected the request."
    };
  }

  const payload = await response.json();
  const result = payload?.chart?.result?.[0];
  const timestamps = result?.timestamp ?? [];
  const quote = result?.indicators?.quote?.[0];
  const closes = quote?.close ?? [];
  const usable = timestamps
    .map((time, index) => ({
      time: Number(time) * 1000,
      open: Number(quote?.open?.[index]),
      high: Number(quote?.high?.[index]),
      low: Number(quote?.low?.[index]),
      close: Number(closes[index])
    }))
    .filter(c => Number.isFinite(c.time) &&
      Number.isFinite(c.open) && Number.isFinite(c.high) &&
      Number.isFinite(c.low) && Number.isFinite(c.close));

  const latest = usable.at(-1) ?? null;
  const ageSeconds = latest ? Math.floor((Date.now() - latest.time) / 1000) : null;

  return {
    ok: usable.length >= 210 && latest !== null,
    symbol,
    interval: "5m",
    candlesReturned: usable.length,
    latestClosedOrProviderCandle: latest,
    latestCandleAgeSeconds: ageSeconds,
    note: "Diagnostic only. Yahoo Finance is an unofficial source; this endpoint does not create trading signals."
  };
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);

    if (request.method !== "GET") {
      return json({ ok: false, error: "GET only" }, 405);
    }

    if (url.pathname === "/" || url.pathname === "/health") {
      return json({
        ok: true,
        service: "Trading Master Sniper Worker",
        stage: "MARKET_DATA_DIAGNOSTICS",
        signalGeneration: "DISABLED",
        paperTradingOnly: true,
        cronConfigured: false,
        checkedAt: new Date().toISOString()
      });
    }

    if (url.pathname === "/market-check") {
      const symbol = url.searchParams.get("symbol") || "EURUSD=X";
      if (!validSymbol(symbol)) {
        return json({
          ok: false,
          error: "Symbol is not on the approved diagnostic allowlist."
        }, 400);
      }

      try {
        return json(await marketCheck(symbol));
      } catch (error) {
        console.error("Market data diagnostic failed", String(error));
        return json({
          ok: false,
          symbol,
          error: "Market-data request failed. Check Worker logs."
        }, 502);
      }
    }

    return json({ ok: false, error: "Not found" }, 404);
  },

  async scheduled(event, env, ctx) {
    // Intentionally does not scan or publish signals yet.
    // Enable a Cron Trigger only after the strategy engine, Firebase
    // credentials, stale-candle checks, and end-to-end tests are complete.
    console.log("Sniper scheduled event received; scan remains safely disabled.", {
      scheduledTime: event.scheduledTime,
      cron: event.cron
    });
  }
};
