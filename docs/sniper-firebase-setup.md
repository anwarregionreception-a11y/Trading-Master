# Firebase connection for Sniper diagnostics

Firebase project ID in the Android configuration: `master-trading-b0b55`.

## Add the server credential safely

1. Firebase Console → Project settings → Service accounts.
2. Select **Generate new private key** for the Firebase Admin SDK and download the JSON.
3. Do not upload it to the repository, paste it in chat, or put it in the Android app.
4. GitHub repository → Settings → Secrets and variables → Actions → New repository secret.
5. Secret name: `FIREBASE_SERVICE_ACCOUNT_JSON`.
6. Open the downloaded JSON locally, copy the complete JSON text, and paste it into the secret value. Save.

The workflow will automatically detect the secret on its next scheduled run or manual run. The Admin SDK derives the project ID from the service-account JSON, so no project ID secret is required.

## What this integration does
- Writes diagnostic-only reports to Firestore collection `sniper_scan_log`.
- Uses Firebase Admin SDK on GitHub-hosted runners; client Firestore rules are bypassed by the server credential.
- Never generates trade signals, sends FCM messages, or submits broker orders.
- If the secret is absent, the workflow skips the Firestore upload without failing the diagnostics job.

## Important
Keep the service-account private key secret. If it is ever exposed, revoke/delete that key in Google Cloud IAM and generate a new one. Do not change Firestore rules just to make this server upload work.
