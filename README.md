# Wifi Knowledge

Android app (Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines/Flow, WorkManager) for monitoring and securing a Wi-Fi network you own.
This branch (`wifi-knowledge`) is a separate app from Trading Master (`main`). Application ID `com.wifiknowledge.app`, minSdk 29 (Android 10).

## What is real, what is not

| Area | Status |
|---|---|
| Dashboard: SSID, BSSID, IP, gateway, subnet, DNS, frequency, channel, link speed, dBm, security type | Real. Anything Android hides is shown as "unavailable". Quality % is an estimate. |
| Device discovery: ICMP ping sweep, TCP connect checks, mDNS (NSD), hostnames | Real, best effort. MAC addresses are normally unavailable on Android 10+. Hidden devices are possible. |
| Device inventory (names, notes, known/review, history, removal) | Real, stored locally as JSON files. |
| Signal analyzer, nearby APs, congestion estimate | Real. Android throttles scans; congestion is an estimate. |
| Traffic monitor | Real for THIS phone only (TrafficStats, NetworkStatsManager per app with Usage access). Never other devices. |
| Diagnostics: ping, DNS, gateway, internet, latency/loss, traceroute, stability, export | Real (system ping tool, TCP fallback). |
| Security score and alerts (new device, gone, SSID/gateway/DNS change, weak security, connectivity) | Real, rule based. |
| Reports PDF / CSV | Real. |
| Device Access Control | Needs a router integration. MikroTik RouterOS v7 REST is implemented from the documentation and **untested on hardware**. "Demo" is **simulated**. Without a router: "Your router does not support access control through this app." |
| Firebase auth / Firestore sync | **Not included** (needs your own google-services.json, see docs/FIREBASE.md). |
| Room database | Not used; local JSON files instead. |
| ViewModel tests, instrumented UI tests | **Not written yet.** Unit tests cover the pure logic (see docs/TESTING.md). |

Never implemented, by design: RF jamming, deauthentication, packet capture, traffic interception, bypassing router login.

## Build
Actions > "Build APK" > Run workflow on branch `wifi-knowledge` > artifact `app-debug`. See docs/RELEASE.md for signed release builds.
Docs: docs/ROUTER.md, docs/FIREBASE.md, docs/TESTING.md, docs/RELEASE.md.

## Layout (`app/src/main/java/com/wifiknowledge/app`)
core, data, domain (pure logic), network, security, device_discovery, traffic_monitor, signal_analyzer, device_control, diagnostics, notifications, reports, settings, ui. Dependency injection is manual (`AppContainer`).
