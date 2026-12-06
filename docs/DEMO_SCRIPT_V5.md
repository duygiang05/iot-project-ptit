# End of term demo script (conditional)

## Local phone demo on this laptop

From the project root in PowerShell, with Docker Desktop running and the Android phone unlocked/USB debugging authorized:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/Start-LocalDemo.ps1
python -m simulator.virtual_cane --scenario gps_fix --duration 120
```

The first command checks/starts the local Docker services, starts the packaged backend if needed with the isolated demo DB bound to 127.0.0.1, checks the ignored demo account and simulator device grant, sets ADB reverse, installs the debug APK if missing, and opens the app. It never targets the original `smartcane` database when starting a backend. Keep the laptop/backend/USB connected. The second command sends synthetic GNSS telemetry for two minutes; the app must show the `SIMULATOR` badge. To demonstrate a test SOS, use `python -m tests.v5_phone_sos_demo` while the backend and simulator are available, then refresh the SOS screen. Do not describe a simulated voice ACK as audio played by a real cane.

This command was run successfully on 2026-12-06 against the ZTE 8050 and an already running backend. The JAR startup path was separately exercised on port 8083 with UTC, passed health and account/device checks, and the temporary process and ADB reverse were removed. The original port 8082 demo backend remained running.

1. Explain which parts come from the midterm cane: local SOS button, tilt alert, buzzer, motor, sensors, MQTT and legacy web view. Show the V5 additions by source and test evidence.
2. Start the local test broker/backend and simulator with its separate synthetic ID. Show mobile login, granted device list, `SIMULATOR` badge and empty/no-fix map without fabricated coordinates.
3. Send a test SOS through the simulator UI or test script. Show one DB incident, `STORED` server ACK, caregiver HTTP ACK, then command ACK with `SIMULATED` voice state. Re-send the same event ID to show deduplication. Do not describe this as actual speech on the cane.
4. Show geofence transition using synthetic coordinates and one alert after dwell. Switch to no-fix state and explain source/last-known labels.
5. If an approved board and voice module are available, run supervised bench playback and record the actual result. If not, show the manifest/interface and native queue test only.
6. If Firebase credentials, an authorized test phone and APK are available, demonstrate foreground/background/lock notification and separate server acceptance from phone receipt. Otherwise show fake outbox and label push as untested.
7. If a production VPS passed its security/deployment gates, demonstrate access from a separate network with the development laptop off. Otherwise state that this is a local deployment template.
8. Close with the test matrix, failures, actual metrics only, and remaining hardware/deployment work. Keep screenshots/logs free of credentials and private locations.

Fallback material: local CLI logs from the isolated test DB and source diagrams. No video, phone receipt, physical alert or LTE transition has been recorded by this implementation.
# Final defense scope correction

Follow [FINAL_DEMO_QUICKSTART.md](FINAL_DEMO_QUICKSTART.md). Prefer REAL only after supervised bench evidence: select `cane-connect-01`, show real telemetry/local safety, distinguish fresh GNSS from optional `PHONE_LOCATION`, then demonstrate STORED → caregiver ACK → command ACK. If board/broker is unavailable, run the existing simulator with a visible SIMULATOR badge and state plainly that it is synthetic. Do not describe LTE, cane speech, Firebase handset receipt or indoor GNSS accuracy as achieved without corresponding test results. Never stage a real fall or blind-walking trial.
