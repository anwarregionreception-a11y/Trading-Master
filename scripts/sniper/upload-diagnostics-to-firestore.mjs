import { readFile } from "node:fs/promises";
import { createHash } from "node:crypto";
import { initializeApp, cert, getApps } from "firebase-admin/app";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

const secret = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
if (!secret) {
  console.log("FIREBASE_SERVICE_ACCOUNT_JSON is not configured; skipping Firestore upload.");
  process.exit(0);
}
let serviceAccount;
try { serviceAccount = JSON.parse(secret); }
catch { throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not valid JSON."); }
if (!serviceAccount.project_id || !serviceAccount.client_email || !serviceAccount.private_key) {
  throw new Error("Service-account JSON is missing project_id, client_email, or private_key.");
}

const diagnostics = JSON.parse(await readFile("sniper-market-diagnostics.json", "utf8"));
let scan = null;
try { scan = JSON.parse(await readFile("sniper-signal-report.json", "utf8")); }
catch { /* diagnostics-only workflow run */ }

const app = getApps()[0] ?? initializeApp({ credential: cert(serviceAccount) });
const db = getFirestore(app);
const docId = diagnostics.generatedAtUtc.replace(/[^0-9TZ]/g, "-");
const signals = scan?.signals ?? [];
let published = 0;
let skippedInactive = 0;
let skippedLimit = 0;
let skippedNewsPaused = 0;
let pushSent = 0;
let pushFailed = 0;
let tp1Hits = 0;
let tp2Hits = 0;
let stopHits = 0;
let ambiguousBars = 0;

if (scan?.stage === "SNIPER_SIGNAL_SCAN") {
  const settingsSnapshot = await db.collection("sniper_settings").get();
  const karachiDay = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Karachi" }).format(new Date());
  const dayStart = Timestamp.fromDate(new Date(karachiDay + "T00:00:00+05:00"));
  const latestBars = new Map();
  for (const item of (scan.diagnostics ?? [])) {
    for (const timeframe of ["5m", "10m", "15m"]) {
      const bars = item.latestCandles?.[timeframe];
      if (Array.isArray(bars)) latestBars.set(item.symbol + "|" + timeframe, bars.filter(bar => Number.isFinite(bar.time)).sort((a, b) => a.time - b.time));
    }
  }

  for (const settingDoc of settingsSnapshot.docs) {
    const uid = settingDoc.id;
    const settings = settingDoc.data();
    const userDoc = await db.collection("users").doc(uid).get();
    if (!userDoc.exists) { skippedInactive++; continue; }
    const user = userDoc.data();
    const expiresAt = user.expiresAt?.toDate?.() ?? null;
    if (user.disabled === true || (expiresAt && expiresAt <= new Date())) {
      skippedInactive++;
      continue;
    }

    const cap = Math.max(1, Math.min(10, Number(settings.max_signals_per_day ?? 10)));
    const existing = await db.collection("sniper_signals").where("user_id", "==", uid).get();
    const todayDocs = existing.docs.filter(d => {
      const created = d.data().created_at?.toDate?.();
      return created && created >= dayStart.toDate();
    });
    let count = todayDocs.length;
    const existingIds = new Set(existing.docs.map(d => d.id));

    // Update outcomes using only a newer, closed candle from the same timeframe.
    for (const doc of existing.docs) {
      const old = doc.data();
      if (!["OPEN", "TP1_HIT"].includes(old.status)) continue;
      const bars = latestBars.get(old.pair + "|" + old.timeframe) ?? [];
      if (!bars.length) continue;
      const signalTime = Date.parse(old.candleTimeUtc ?? "");
      let checkedTime = Date.parse(old.last_checked_candle_utc ?? old.candleTimeUtc ?? "");
      if (!Number.isFinite(signalTime)) continue;
      let status = old.status;
      const update = { updated_at: FieldValue.serverTimestamp() };
      for (const bar of bars) {
        if (bar.time <= signalTime || bar.time <= checkedTime) continue;
        if (!Number.isFinite(bar.high) || !Number.isFinite(bar.low)) continue;
        const buy = old.direction === "BUY";
        const hitSl = buy ? bar.low <= old.stopLoss : bar.high >= old.stopLoss;
        const hitTp1 = buy ? bar.high >= old.tp1 : bar.low <= old.tp1;
        const hitTp2 = buy ? bar.high >= old.tp2 : bar.low <= old.tp2;
        checkedTime = bar.time;
        update.last_checked_candle_utc = new Date(bar.time).toISOString();
        if (hitSl && (hitTp1 || hitTp2)) {
          status = "AMBIGUOUS_BAR";
          update.closed_at = FieldValue.serverTimestamp();
          update.outcome_note = "Stop and target were both inside the same candle range; outcome not assumed.";
          ambiguousBars++;
          break;
        } else if (hitSl) {
          status = status === "TP1_HIT" ? "SL_AFTER_TP1" : "SL_HIT";
          update.closed_at = FieldValue.serverTimestamp();
          update.exit_price = old.stopLoss;
          stopHits++;
          break;
        } else if (hitTp2) {
          status = "TP2_HIT";
          update.closed_at = FieldValue.serverTimestamp();
          update.exit_price = old.tp2;
          tp2Hits++;
          break;
        } else if (hitTp1 && status === "OPEN") {
          status = "TP1_HIT";
          update.tp1_hit_at = FieldValue.serverTimestamp();
          tp1Hits++;
        }
      }
      if (update.last_checked_candle_utc) {
        update.status = status;
        await doc.ref.update(update);
      }
    }
    const createdForUser = [];
    if (settings.news_paused === true) { skippedNewsPaused++; continue; }

    for (const signal of signals) {
      if (signal.pair === "XAU/USD" && settings.gold_enabled === false) continue;
      if (count >= cap) { skippedLimit++; break; }
      const stable = [uid, signal.pair, signal.timeframe, signal.candleTimeUtc, signal.direction].join("|");
      const id = createHash("sha256").update(stable).digest("hex").slice(0, 40);
      if (existingIds.has(id)) continue;
      await db.collection("sniper_signals").doc(id).create({
        ...signal,
        id,
        user_id: uid,
        status: "OPEN",
        created_at: FieldValue.serverTimestamp(),
        karachi_day: karachiDay,
        paper_trading_only: true,
        real_orders: false
      });
      existingIds.add(id);
      count++;
      published++;
      createdForUser.push({ ...signal, id });
    }

    if (createdForUser.length) {
      const tokenSnapshot = await db.collection("users").doc(uid).collection("fcm_tokens").get();
      const tokens = tokenSnapshot.docs.map(d => d.get("token")).filter(t => typeof t === "string" && t.length > 20);
      if (tokens.length) {
        for (const signal of createdForUser) {
          const title = `${signal.direction} • ${signal.pair} • ${signal.timeframe}`;
          const body = `Sniper 5/5 paper signal. Entry ${signal.entry}; SL ${signal.stopLoss}; TP1 ${signal.tp1}; TP2 ${signal.tp2}.`;
          try {
            const result = await getMessaging(app).sendEachForMulticast({
              tokens: tokens.slice(0, 500),
              notification: { title, body },
              data: { symbol: signal.pair, pair: signal.pair, direction: signal.direction, timeframe: signal.timeframe, title, body, signalId: signal.id }
            });
            pushSent += result.successCount;
            pushFailed += result.failureCount;
          } catch (e) { pushFailed += tokens.length; }
        }
      }
    }
  }
}

await db.collection("sniper_scan_log").doc(docId).set({
  stage: scan?.stage ?? diagnostics.stage,
  signalGeneration: scan?.signalGeneration ?? "DISABLED",
  paperTradingOnly: true,
  realOrders: false,
  pushNotifications: pushSent > 0,
  generatedAtUtc: diagnostics.generatedAtUtc,
  uploadedAt: FieldValue.serverTimestamp(),
  symbolsChecked: scan?.symbolsChecked ?? diagnostics.symbolsChecked,
  freshData: diagnostics.freshData,
  staleData: diagnostics.staleData,
  invalidData: diagnostics.invalidData,
  providerOrHistoryProblems: diagnostics.providerOrHistoryProblems,
  signalsFound: signals.length,
  signalsPublished: published,
  skippedInactiveUsers: skippedInactive,
  skippedDailyLimit: skippedLimit,
  skippedNewsPaused,
  pushSent,
  pushFailed,
  tp1Hits,
  tp2Hits,
  stopHits,
  ambiguousBars,
  provider: scan?.provider ?? "Yahoo Finance (unofficial diagnostics only)",
  diagnostics: diagnostics.results,
  scanDiagnostics: scan?.diagnostics ?? []
});
console.log(`Saved Sniper scan log ${docId}; candidate signals=${signals.length}; published=${published}; inactive skipped=${skippedInactive}; news-paused skipped=${skippedNewsPaused}; daily-limit skipped=${skippedLimit}; TP1=${tp1Hits}; TP2=${tp2Hits}; SL=${stopHits}; ambiguous=${ambiguousBars}; push=${pushSent}/${pushFailed}.`);
