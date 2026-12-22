# Signed release APK

Debug APK: Actions > Build APK > artifact `app-debug` (signed with the debug key).

Release: create your own keystore once and keep it OUT of the repo:
`keytool -genkeypair -v -keystore wifiknowledge-release.jks -alias wk -keyalg RSA -keysize 2048 -validity 10000`
Back up the file and passwords separately; losing them means you can never update the app.
Build with environment variables `RELEASE_KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` set, then `gradle assembleRelease`
(`app/build.gradle.kts` uses them; without them release falls back to the debug key). In GitHub Actions store them as repository secrets and decode the keystore from a base64 secret.
