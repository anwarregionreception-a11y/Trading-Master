# Testing

Run: `gradle testDebugUnitTest` (also run by the "Build APK" workflow).

Unit tests (JVM, `app/src/test`): signal math, subnet math, MAC/vendor, device type estimate, device merge (new/gone/history/MAC upgrade),
security parsing and scoring, baseline change detection (gateway/DNS/SSID), ping/traceroute parsing, CSV escaping, permission list per Android version,
access control with a mock router (pause, resume, failed restore, timer restoration after restart, unsupported router message).

Not covered yet: ViewModel tests, Android instrumented UI tests, LAN scanner/mDNS on a real network.
Manual checklist on a real phone (emulators cannot show a real LAN): grant permissions, scan, check device list vs router page, signal screen, diagnostics, export PDF/CSV, pause with Demo router and watch the timer, kill the app during a pause and re-open it.
