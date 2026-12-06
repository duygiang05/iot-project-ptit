# Android mobile shell (Capacitor)

The project uses Capacitor 8.6.3, Node 24, Java 21, vanilla JavaScript, and the shared V4/V5 schema mapper at `frontend/shared-data.js`. The application ID is `vn.edu.ptit.smartcane.connect`. Tokens stay in memory and are cleared at logout; an app restart requires login again. API URL is the only value saved locally. The app requires HTTPS for non-loopback API hosts; do not add plaintext Internet endpoints.

From `mobile/`:

```powershell
npm ci
npm run check
npm run build
npm run sync:android
```

For browser testing, serve `mobile/www` on localhost and enter the local test API URL on the login screen. The backend must run with `SECURITY_ENABLED=true`, have a provisioned account/device grant, and include the browser origin in `SMARTCANE_CORS_ORIGINS`. The screen never substitutes sample coordinates or battery values for live data. `SIMULATOR` comes from the registered device type returned by the server.

For Android, install a compatible Android SDK and set `ANDROID_HOME` (or a local `android/local.properties`, which is gitignored), then run `android/gradlew.bat assembleDebug`. The Gradle wrapper is 8.14.3 and the generated project targets SDK 36. On this machine the debug APK was built and installed on an API 37 emulator. For local backend tests, use `adb reverse tcp:8082 tcp:8082` and enter `http://127.0.0.1:8082`; only the debug manifest enables Android cleartext traffic, while the app's URL validator accepts HTTP only for loopback hosts. The release manifest still disables cleartext traffic. Production API URLs require HTTPS.

On the prepared demo laptop, `powershell -NoProfile -ExecutionPolicy Bypass -File tools/Start-LocalDemo.ps1` from the project root checks Docker/backend, verifies the ignored local demo account, configures ADB reverse and opens the app. It uses the isolated simulator database and does not create Firebase or cloud resources. Run `python -m simulator.virtual_cane --scenario gps_fix --duration 120` separately for fresh synthetic location data.

The same debug APK was installed on a ZTE 8050 Android 13 phone on 2026-12-06. With USB debugging authorized, `adb devices` showed the phone, `adb install -r android/app/build/outputs/apk/debug/app-debug.apk` succeeded, and `adb reverse tcp:8082 tcp:8082` connected it to the isolated local demo backend. Enter `http://127.0.0.1:8082` as the API URL. Keep USB connected and the backend running during this local demo. The phone passed login, overview, map, history, SOS list/ACK, geofence and settings checks using synthetic data. `tests/v5_phone_smoke.py` and `tests/v5_phone_ack_smoke.py` require an ADB-forwarded debug WebView at localhost:9223 and ignored test credentials; they are test helpers, not production app features. Real push and non-USB HTTPS access remain untested.

For Firebase push later, the Android app needs its public `google-services.json` under `android/app/` and a matching Firebase Android app ID. That file is gitignored; never put a server service-account JSON in the mobile project. Run `npm run sync:android` and rebuild the APK after adding this file; the mobile build disables native push registration when it is absent, avoiding a Firebase plugin crash. The backend uses separate server credentials. Notification delivery to a phone remains untested until a test Firebase project and test phone are provided.

The native manifest disables Android backup of local app data and cleartext traffic. A production server must provide HTTPS and the mobile origin must be explicitly allowed in backend CORS. The map needs network access for OpenStreetMap tiles; REST data and labels still distinguish missing, old, and current location.
# F4/F6 final local update

`@capacitor/geolocation` 8.2.6 is pinned to the existing Capacitor 8 project. Sync with `npm run sync:android`; set `ANDROID_HOME` to the installed Android SDK before `mobile/android/gradlew.bat assembleDebug`. The main manifest requests foreground coarse/fine location only. The App asks for an explicit one-shot share when the OWNER phone is next to REAL cane, with no background tracking. A fresh cane GNSS/WIFI fix takes priority; otherwise the App may show an amber `PHONE_LOCATION` reference, then old cane location or NONE. Reference TTL is 45 seconds; Stop, logout and device switch attempt revoke. TTS is opt-in and reads only new foreground SOS/fall alerts through Web Speech when supported by the handset; no direct cane audio or STT is claimed. Firebase remains optional and absent credentials leave local polling intact.
