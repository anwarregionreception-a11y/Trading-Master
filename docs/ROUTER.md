# Router integration (Device Access Control)

Android cannot block another device on Wi-Fi by itself. Pausing a device works only if your router has an official, documented management API and you give the app its login.
The app never bypasses router authentication, never deauthenticates clients and never jams radio.

## MikroTik RouterOS v7 (REST API)
1. On the router enable the `www-ssl` service (HTTPS). Create a separate user with only the rights it needs (firewall write, read).
2. In the app: Settings > Router integration > MikroTik. Enter the router address, username and password.
3. Press "Fetch certificate fingerprint". Compare it with the fingerprint on the router (System > Certificates), then "Trust this fingerprint". The app talks HTTPS only and accepts only that certificate.
4. "Save & test connection".

Pause = `POST /rest/ip/firewall/filter/add` (`chain=forward, src-address=<device IP>, action=drop, place-before=0`).
Resume = `DELETE /rest/ip/firewall/filter/<id>`. Rules carry the comment `WifiKnowledge pause: ...`.
**Not verified on real hardware.** Test with a spare device first. If a restore fails, delete the rule on the router.

Passwords are encrypted with AES-256-GCM, key in the Android Keystore, never plain text. Pauses and their restore time are saved; on app start (and through WorkManager) overdue pauses are restored.

## Adding another router
Implement `RouterIntegration` (`block`, `unblock`) in `device_control/` and select it in `AppContainer.router()`. Only documented APIs.
