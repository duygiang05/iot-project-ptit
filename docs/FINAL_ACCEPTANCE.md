# Final acceptance — evidence boundary

Baseline: branch `final/connect-pro`, initial commit `922dd84c`. Results from earlier M0–M10 in `IMPLEMENTATION_STATUS.md` are historical, not current REAL verification.

Current run matrix: `tests/results/final_completion_20261206T080713Z.json`; software suite: `tests/results/software-20261206T080144Z.json` (25/25 software checks, including live local E2E on isolated DB). Latest backend rerun: 42/42 tests, zero failures/errors. V4/mock/REAL firmware build exit 0; Android debug APK build exit 0; `docker compose -f infra/compose.demo-lan.yaml config --quiet` exit 0 using an example IP. The user authorized `adb install -r`: install exit 0, Android WebView login, SIM badge, five screens, distinct SIM/REAL IDs and logout passed. After the phone was unlocked, `python -m tests.v5_phone_sos_ack_e2e` exited 0 with a fresh synthetic SOS visible in App and caregiver/device ACK displayed as `APPLIED`. `python -m tests.v5_phone_reference_e2e` and `python -m tests.v5_broker_acl_e2e` passed separately. Broker ACL ran only on loopback with random test credentials; no Wi-Fi LAN or board connection was tested. Hardware, Firebase, real phone position and audible TTS require separate observed checks; builds and mocks do not satisfy them.

Local artifacts (ignored by Git): `backend/target/smartcane-backend-0.1.0-SNAPSHOT.jar` SHA-256 `6B97DC8918AD06F4DFD0C216188BBB171917C1C9DFAB1A4CAB71B32EE727C439`; `mobile/android/app/build/outputs/apk/debug/app-debug.apk` SHA-256 `EB6D3F3D2C228DC936D14C49478E029534162AAAF1F36DA4233A0826D633978F`. Both were built on 2026-12-06 UTC after source changes.

| Milestone | Current gate | Reason |
|---|---|---|
| F0 | PASS (local SIM) | Demo launcher, isolated DB, 25/25 software checks, Android login/screens/logout and fresh synthetic SOS plus caregiver/device ACK on the phone passed. |
| F1 | PARTIAL | REAL grant and both Android device IDs passed; broker ACL negative checks passed on loopback. LAN reachability and REAL MQTT data await the board. |
| F2 | BLOCKED | Midterm board not present for supervised measurement; no upload performed. |
| F3 | PARTIAL | Existing backend/simulator ACK tests and foreground App polling; REAL SOS/reconnect not verified. |
| F4 | PARTIAL | Unit/controller and live API E2E passed with synthetic coordinates; real phone location and marker behavior await explicit one-shot consent and observation. |
| F5 | BLOCKED | No Firebase Android/server test credentials; fake provider only. |
| F6 | PARTIAL | Opt-in Web Speech TTS code/build; Vietnamese speech on handset not verified; STT deferred. |
| F7 | PARTIAL | Software 25/25 and separate API/ACL/Android checks passed; physical REAL E2E unavailable. |
| F8 | PARTIAL | Quickstart and status updated; final physical evidence awaits supervised trial. |

Known limitations: MQTT demo broker is cleartext on an explicitly chosen private LAN IP with password and ACL, not production TLS. Phone reference is memory-only and disappears on restart. Firmware command duplicate cache and last STORED SOS remain RAM-only across reboot. Real GNSS timestamp is emitted only when NEO-6M supplies valid UTC; without it the backend marks a REAL V5 position as stale/unknown age. No independent Wi-Fi positioning, LTE, direct cane voice, or real FCM is claimed.
