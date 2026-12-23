# Mobile Protection (parental control) — Stage 1: local pairing + device list

Two apps:
- **Wifi Knowledge** (`app/`, `com.wifiknowledge.app`) — the Parent app, already built.
- **Services** (`services/`, `com.wifiknowledge.services`) — new, separate Child app installed on the child's phone.

## What Stage 1 is
Pairing (QR code + 6-digit confirmation code) and a device list that shows each paired child device's
online/offline status, battery, model, Android version and last-seen time.

## How it works right now (LOCAL MODE — no Firebase yet)
There is no cloud backend in this stage. The Parent app runs a small plain-HTTP server on its own phone
(`mobile_protection/LocalPairingServer.kt`); the Child app talks to it directly over the **same Wi-Fi
network**. Nothing goes over the internet, nothing goes through Google/Anthropic/Firebase servers, and
nothing works if the two phones are on different networks (different Wi-Fi, or one on mobile data).

This also means:
- The Parent phone must have **Mobile Protection open at least once** (which starts a foreground
  service, "Mobile Protection active") for pairing and heartbeats to be received. Android can still kill
  background services after a long time; reopen Mobile Protection on the parent phone if a child shows
  as offline for an unusually long time.
- The connection is **not encrypted** (plain HTTP). Only use this on a trusted home Wi-Fi, never on
  public Wi-Fi.
- If the Parent app's data is cleared or the app is reinstalled, all paired devices are forgotten; the
  child app must pair again.

## Pairing flow
1. Parent: Mobile Protection > Add Child Device. A QR code and a 6-digit code appear (expires in 5 minutes,
   single-use).
2. Child: open Services > scan the QR. The same 6-digit code is shown; the child should check it matches
   before confirming (this stops someone swapping in a different QR code).
3. Child taps Confirm. The Parent app shows a pairing request; the parent taps Approve.
4. The Parent app issues the child a random device ID and a random secret (used like a password for all
   later requests). The child app stores them locally; they are never shown on screen again.
5. The child app sends a small "I'm online, here is my battery %" update roughly every 30 seconds while
   its own foreground service ("Protection active") is running.
6. Either side can unlink/unpair at any time. Unlinking on the parent side makes the next heartbeat from
   that device fail (401), after which the child app shows it is no longer paired.

## What is NOT in Stage 1 (planned for later stages, not implemented)
Live location, camera, microphone, screen sharing, app-usage dashboard, screen-time schedules/Device
Owner provisioning, GitHub Releases distribution for the Services APK, and the real Firebase backend
(Auth, Realtime Database/Firestore, Cloud Messaging, App Check, Cloud Functions) that would let pairing
and status work over the internet instead of only the same Wi-Fi. None of these are implemented yet —
screens in this build say so explicitly rather than showing fake data or non-functional buttons.

## Build
Both APKs come from the same "Build APK" GitHub Actions workflow: artifacts `app-debug` (parent) and
`services-debug` (child).

## Testing done
Unit tests cover the pairing token/code generation (`CodesTest`) and the rest of the existing Wifi
Knowledge test suite. The actual two-phone pairing flow, heartbeat, and unlink have **not** been tested on
real hardware yet — please test with two real phones on the same Wi-Fi and report any issue.
