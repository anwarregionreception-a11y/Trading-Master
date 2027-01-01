import { readFile } from "node:fs/promises";
import { createHash } from "node:crypto";
import { initializeApp, cert, getApps } from "firebase-admin/app";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";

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

if (signals.length && scan?.stage === "SNIPER_SIGNAL_SCAN") {
  const settingsSnapshot = await db.collection("sniper_settings").get();
  const karachiDay = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Karachi" }).format(new Date());
  const dayStart = Timestamp.fromDate(new Date(karachiDay + "T00:00:00+05:00"));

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

    if (settings.news_paused === true) { skippedInactive++; continue; }
    const cap = Math.max(1, Math.min(10, Number(settings.max_signals_per_day ?? 10)));
    const existing = await db.collection("sniper_signals").where("user_id", "==", uid).get();
    const todayDocs = existing.docs.filter(d => {
      const created = d.data().created_at?.toDate?.();
      return created && created >= dayStart.toDate();
    });
    let count = todayDocs.length;
    const existingIds = new Set(existing.docs.map(d => d.id));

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
    }
  }
}

await db.collection("sniper_scan_log").doc(docId).set({
  stage: scan?.stage ?? diagnostics.stage,
  signalGeneration: scan?.signalGeneration ?? "DISABLED",
  paperTradingOnly: true,
  realOrders: false,
  pushNotifications: false,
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
  provider: scan?.provider ?? "Yahoo Finance (unofficial diagnostics only)",
  diagnostics: diagnostics.results,
  scanDiagnostics: scan?.diagnostics ?? []
});
console.log(`Saved Sniper scan log ${docId}; candidate signals=${signals.length}; published=${published}; inactive skipped=${skippedInactive}; daily-limit skipped=${skippedLimit}.`);
