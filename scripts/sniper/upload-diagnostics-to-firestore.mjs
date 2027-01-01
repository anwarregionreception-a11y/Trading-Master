import { readFile } from "node:fs/promises";
import { initializeApp, cert, getApps } from "firebase-admin/app";
import { getFirestore, FieldValue } from "firebase-admin/firestore";

const secret = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
if (!secret) {
  console.log("FIREBASE_SERVICE_ACCOUNT_JSON is not configured; skipping Firestore upload.");
  process.exit(0);
}

let serviceAccount;
try {
  serviceAccount = JSON.parse(secret);
} catch {
  throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not valid JSON. Re-add the complete service-account JSON as a GitHub Actions secret.");
}
if (!serviceAccount.project_id || !serviceAccount.client_email || !serviceAccount.private_key) {
  throw new Error("Service-account JSON is missing project_id, client_email, or private_key.");
}

const report = JSON.parse(await readFile("sniper-market-diagnostics.json", "utf8"));
const app = getApps()[0] ?? initializeApp({ credential: cert(serviceAccount) });
const db = getFirestore(app);

const docId = report.generatedAtUtc.replace(/[^0-9TZ]/g, "-");
await db.collection("sniper_scan_log").doc(docId).set({
  stage: report.stage,
  signalGeneration: "DISABLED",
  paperTradingOnly: true,
  realOrders: false,
  firestoreWrites: true,
  pushNotifications: false,
  generatedAtUtc: report.generatedAtUtc,
  uploadedAt: FieldValue.serverTimestamp(),
  symbolsChecked: report.symbolsChecked,
  freshData: report.freshData,
  staleData: report.staleData,
  invalidData: report.invalidData,
  providerOrHistoryProblems: report.providerOrHistoryProblems,
  results: report.results
});
console.log(`Saved diagnostic report to Firestore: sniper_scan_log/${docId}`);
