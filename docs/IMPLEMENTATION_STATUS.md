# Smart Cane Connect Pro — implementation status

Updated 2026-12-06 (Asia/Saigon). Branch `final/connect-pro`, baseline HEAD `081f1176`. `PASS` means the listed test ran successfully; `PARTIAL` means the milestone gate is not met. No Git push, DB deletion or real notification was performed.

## M0 — Baseline and regression

- **Status:** PARTIAL
- **Changed files:** `tests/SafetyModuleTest.cpp`, `docs/BASELINE_AUDIT.md`, this status file.
- **Tests executed:** `mvn test` with workspace Maven cache → 15/15 baseline passed; `node --check frontend/app.js` → passed; `pio run -d firmware` with workspace PlatformIO core → build SUCCESS; native `g++ ... SafetyModuleTest.cpp ...` after updating stale test → 3/3 passed.
- **Evidence:** Maven Surefire reports in `backend/target/surefire-reports/` (local build output), `docs/BASELINE_AUDIT.md`.
- **Outstanding issues:** Docker required approved local access; a separate test database was subsequently created and used. Baseline `cane-01` was not written. No physical hardware test.
- **Next step:** Repeat baseline on the actual board under supervision when available.

## M1 — Configuration, contract and migration

- **Status:** PARTIAL
- **Changed files:** `MessageService.java`, `TelemetryRecord.java`, `IncidentRecord.java`, `ReadApi.java`, `TelemetryRepository.java`, `TelegramNotificationService.java`, `application.yml`, `frontend/config.js`, `frontend/app.js`, `frontend/index.html`, `.env.example`, `tests/v5.*.json`, `docs/MQTT_CONTRACT_V5.md`, `docs/DATA_MODEL_V5.md`, manual SQL draft, tests.
- **Tests executed:** `mvn test` with workspace cache → 19/19 passed at M1 (V4 and V5 validator cases); `node --check frontend/app.js` and `frontend/config.js` → passed; `git diff --check` → no whitespace errors. On 2026-12-05 an isolated DB `smartcane_migration_agent_20261205` was created from `tests/sql/legacy_schema_repro.sql` with two baseline tables and two sentinel rows. The V5 SQL ran successfully in a single transaction, then ran again without error. Both sentinel rows retained their original values; 11 tables were present. A production-profile `ddl-auto:validate` startup initially found incorrect SQL names `radius_m` and `location_accuracy_m`; the migration was corrected to Hibernate's `radiusm` and `location_accuracym`, then production-profile JPA validation passed. With an ephemeral bootstrap account in the isolated DB, the backend started and `/api/health` returned HTTP 200. `pg_dump -Fc` and `pg_restore --exit-on-error` restored the isolated DB into `smartcane_migration_restore_agent_20261205`; the original and restored counts matched (`1|1|1|11|1`: two sentinel rows, temporary account, table count and geofence column check).
- **Actual legacy DB rehearsal (2026-12-06):** Found the original midterm `smartcane` DB in Docker volume `infra_pgdata`, with only `telemetry` (50,267 rows) and `incident` (319 rows). Created a private `pg_dump -Fc` backup at ignored `tests/.state/legacy_smartcane_20261206.dump` (739,343 bytes), restored it with `pg_restore --exit-on-error` into a new isolated `smartcane_legacy_copy_agent_20261206` DB, then ran the V5 SQL twice using `psql -1 -v ON_ERROR_STOP=1` on the copy. It ended with 12 tables and the same original row counts. Hashes of every original column matched between the original and migrated copy for both tables; original primary/unique constraints also matched. With a temporary test account only in the copy, the production-profile backend passed Hibernate `ddl-auto:validate`, started, and returned HTTP 200 from `/api/health`. The original `smartcane` DB was read only throughout.
- **Evidence:** Surefire reports, V5 fixtures, baseline schema reproduction fixture, private backup and isolated restored DB. The backup may contain real location data and must stay outside Git.
- **Outstanding issues:** Managed migration history/Flyway baseline and a controlled production cutover remain. DTO coverage remains incomplete. Telegram is disabled by default and simulated events cannot trigger it. Temporary test accounts on isolated DBs are not deployable credentials.
- **Next step:** Add managed migration history, review broker ACL and rehearse a controlled cutover before any network deployment.

## M2 — Local virtual cane simulator

- **Status:** PARTIAL
- **Changed files:** `simulator/virtual_cane.py`, `app.py`, `requirements.txt`, `README.md`, tests including `tests/v5_simulator_ui_smoke.py`, `.gitignore`.
- **Tests executed:** `python -m unittest discover -s simulator/tests -v` → 6/6 passed; `python -m py_compile simulator/virtual_cane.py simulator/app.py` → passed. CLI `python simulator/virtual_cane.py --scenario normal --duration 60` → 60 telemetry rows in isolated DB, online during run, offline after 16 seconds. Local SOS/ACK E2E passed. A synthetic `wifi_position` run returned source `WIFI` with declared 120 m accuracy in the API. On 2026-12-06 the Streamlit UI loaded in headless Chrome; title/controls were visible, Start connected to the local broker and Stop returned to offline. The UI smoke script did not trigger SOS.
- **Evidence:** Unit test stdout. Pending SOS journal reload and matching server ACK covered.
- **Outstanding issues:** Network reconnect under forced failure has no test. Wi-Fi position is a synthetic simulator value, not a provider measurement. No claim of LTE or voice hardware.
- **Next step:** Exercise forced broker reconnect using a dedicated test broker without affecting other local services.

## M3 — Location, status, history and geofence

- **Status:** PARTIAL
- **Changed files:** `ReadApi.java`, `TelemetryRepository.java`, `GeofenceApi.java`, `GeofenceService.java`, geofence entity/repository and math tests.
- **Tests executed:** `mvn test` → 28/28 passed in the latest Java suite, including an uncertain boundary point after a confirmed exit that did not create a second alert, and a confirmed return inside followed by one new exit alert; simulator GNSS fixture on isolated DB for 9 seconds → geofence state OUTSIDE and 1 alert; second 5 second run → still exactly 1 alert. Latest location API returned GNSS with measurement timestamp. An initial test found state stuck UNKNOWN; fixed by using a new transaction after telemetry commit, then retested. `tests/v5_sequence_e2e.py` passed with same-boot sequence 100 followed by 99 and duplicate 100: the latest location did not regress.
- **Evidence:** Surefire reports and local REST responses.
- **Outstanding issues:** Real Wi-Fi provider, MQTT LWT status, cross-boot ordering and advanced location filtering remain. No real GNSS accuracy result.
- **Next step:** Add Wi-Fi positioning provider and LWT status, then complete boundary/accuracy tests.

## M4 — SOS ACK and outbox

- **Status:** PARTIAL
- **Changed files:** simulator event queue/command handling, `EventAckPublisher.java`, incident hash/dedup, incident ACK and command entities/API/service, fake notification outbox, per-installation FCM delivery/lease worker, `tests/v5_local_e2e.py`.
- **Tests executed:** `python -m tests.v5_local_e2e` on isolated DB + local Mosquitto → PASS: STORED event ACK, duplicate MQTT event count 1, viewer HTTP ACK 403, owner HTTP ACK idempotent with one command ID, command state APPLIED, voice status SIMULATED. On 2026-12-06 `mvn test` → 31/31 passed, including fake outbox backoff/terminal failure and new FCM worker cases: one recipient fails while another stays accepted, simulated event creates no delivery, and unregistered token triggers conditional disable. The additive `notification_delivery` table was applied only to isolated DBs; production-profile schema validation and HTTP 200 health passed with two baseline sentinel rows preserved.
- **Phone SOS verification:** The isolated simulator created one new synthetic SOS and received STORED; the real Android phone displayed it and sent caregiver ACK. The resulting command reached `APPLIED` with `voice_status=SIMULATED` in the isolated DB. This verifies the local phone UI/MQTT loop, not physical cane voice playback.
- **Evidence:** E2E stdout and persisted test DB rows. Telegram disabled; no real push sent.
- **Outstanding issues:** FCM provider acceptance is implemented but untested against real Firebase credentials or a phone. Per-installation lease and invalid-token handling passed unit tests, but concurrent workers, process restart and DB rollback have not been exercised against a real FCM setup. A crash after FCM accepts but before the DB marks success may still cause a duplicate notification on retry; delivery is at least once. Firmware voice/command remain untested hardware.
- **Next step:** Exercise worker concurrency and restart with an isolated database and provider fault injection; test real FCM only after test credentials and phone are available.

## M5 — Security and device access

- **Status:** PARTIAL
- **Changed files:** Spring Security dependency; bearer auth, user/device/access/session entities, filter, login/refresh/logout/me API, bootstrap, CORS config, `tests/v5_auth_e2e.py`.
- **Tests executed:** `mvn test` → 28/28 passed again on 2026-12-06. `python -m tests.v5_auth_e2e` on isolated DB → PASS for anonymous 401, cross-device 404, viewer geofence PUT 403, refresh rotation, logout revocation, authenticated SSE, allowed CORS origin and rejection of an unknown origin. Android WebView preflight from `https://localhost` returned HTTP 200 with matching `Access-Control-Allow-Origin`; authenticated emulator login then passed. E2E SOS test also verified viewer ACK 403. A DEBUG log exposed a local test token; all test sessions were revoked, DTO `toString()` now redacts password/token, and backend reran with debug disabled. Startup was checked without a generated Spring password.
- **Evidence:** E2E stdout, test DB only. No credentials committed.
- **Demo account update (2026-12-06):** In isolated DB `smartcane_v5_agent_20261205`, owner user ID 1 was renamed to the user-requested `duygiang05` and assigned a BCrypt-hashed demo password; 15 existing owner sessions were revoked. The device grant stayed attached to the same user ID. Local ignored test credentials and test scripts were updated. New login returned HTTP 200 with one device grant; the old login and old owner password returned HTTP 401. `python -m tests.v5_auth_e2e` passed. After the phone was unlocked, `python -m tests.v5_phone_smoke` passed login with the new credentials, SIMULATOR badge, and overview/map/history/SOS/geofence/settings checks on the ZTE 8050.
- **Local bind check (2026-12-06):** The temporary demo backend using the weak user-selected demo password was restarted through `tools/Start-LocalDemo.ps1` with `SERVER_ADDRESS=127.0.0.1`. `netstat` showed only `127.0.0.1:8082` LISTENING (PID 23980), `/api/health` returned HTTP 200, and ADB reverse `tcp:8082` remained active. No public/LAN listener is claimed for this demo backend.
- **Outstanding issues:** MQTT TLS/per-device ACL, login throttle durability, production HTTPS and audit remain. Do not expose current broker/API to the Internet.
- **Next step:** Add broker ACL/TLS config and inspect security startup against production template.

## M6 — Android Capacitor

- **Status:** PARTIAL
- **Changed files:** `mobile/` Capacitor project, debug-only Android cleartext manifest, Firebase build guard, Android source/manifest, shared frontend mapper, README; backend CORS defaults and `.env.example`.
- **Tests executed:** `npm ci --ignore-scripts`, `npm run check`, `npm run build` and `npm run sync:android` passed. A headless Chrome smoke test at 390×844 passed login, simulator badge, last-known map note and no document overflow. On 2026-12-06, `assembleDebug` passed after adding a debug-only loopback HTTP manifest and Firebase guard; the latest APK SHA-256 is `F747EDBC1E12F9A4C68AD0F1A61A7934E1E60909068B8F912F6376C859BA35B1`. `adb install -r` passed on the API 37 emulator. With `adb reverse tcp:8082 tcp:8082`, local test credentials and production-profile backend on the isolated V5 DB, emulator login passed. Screenshots in ignored `tests/.state/` show overview, last-known map with tiles, 24 history points, SOS list/detail, geofence and settings. Saving the existing geofence from Android raised its version from 1 to 2 in the isolated DB. A simulated unacknowledged SOS was ACKed from Android; one `incident_ack` and one `device_command` row were observed. The first logout attempt exposed a native crash because Firebase was absent; after the guard and rebuild, tapping push showed the missing-configuration message and logout returned to login while the app process remained alive. `npm run check`, sync and Gradle build passed after the fix.
- **Physical phone verification (2026-12-06):** A ZTE 8050 running Android 13/API 33 appeared as an authorized ADB device. The existing debug APK installed successfully; `adb reverse tcp:8082 tcp:8082` connected its WebView to the production-profile backend on isolated `smartcane_v5_agent_20261205`. Phone login and SIMULATOR badge passed, followed by overview, map, history, SOS, geofence and settings checks. A 30-second synthetic GNSS stream showed fresh data and a GNSS map marker on the phone. A synthetic SOS received server STORED ACK and appeared at the top of the phone list. Phone caregiver ACK produced a DB command with `APPLIED|SIMULATED` while the simulator was running. Screenshots are private under ignored `tests/.state/phone-*.png`; no real location or push was tested.
- **Outstanding issues:** No real Firebase push receipt, HTTPS server or accessibility audit. The debug APK permits cleartext only for loopback USB testing; the main/release manifest still disables it. The workspace Gradle cache had a transform directory move error; the installed user Gradle cache succeeded.
- **Next step:** Test HTTPS and real push with Firebase credentials, then complete accessibility and release-signing checks.

## M7 — FCM and VPS

- **Status:** PARTIAL
- **Changed files:** Firebase Admin/fake notification adapters and outbox worker, push token API, health API, backend Dockerfile, `infra/compose.prod.yaml`, `infra/compose.prod.fcm.yaml`, TLS broker/ACL/Caddy templates.
- **Tests executed:** latest Java unit suite 31/31; `python -m tests.v5_push_token_e2e` on isolated DB passed registration, rotation, cross-user denial, logout revocation and disabled installation. Base and FCM-override `docker compose config --quiet` passed with dummy variables; this checks syntax only. The Android emulator without `google-services.json` now shows an explicit unavailable message instead of calling the native Firebase plugin; no push delivery claim is made. Per-installation retry/lease and invalid-token paths passed mocked provider tests.
- **Outstanding issues:** A test phone is now available, but Firebase app/server credentials are absent, so no real push receipt; no VPS, domain or certificates, so no independent deployment. Multi-worker DB concurrency, restart and real provider error classification remain unverified. Production cutover and managed migration history remain incomplete; actual legacy data was migrated only on an isolated copy.
- **Next step:** Complete migration/security/deployment gates, then test with authorized Firebase phone and VPS resources.

## M8 — Firmware logic

- **Status:** PARTIAL
- **Changed files:** `OfflineEventQueue`/NVS adapter, `CommandGate`, `VoiceManager`, `NetworkManager`, audio manifest, opt-in V5 path in `main.cpp`, PlatformIO mock environment, native tests.
- **Tests executed:** baseline and `esp32dev_v5_mock` PlatformIO builds passed; native SafetyModule 3/3, OfflineEventQueue (reboot, stable snapshot, ACK, storage fault, capacity/CRC), CommandGate (target/type/clock/expiry/duplicate), UTC conversion, fake voice queue and fake network policy passed. Audio manifest schema validation passed. Compiler initially rejected `timegm`; replaced with timezone-independent UTC conversion and rebuilt successfully.
- **Outstanding issues:** No board upload or measured safety-loop timing. NVS power-loss behavior was simulated through a fake store, not tested on flash. V5 command ACK is software-only with `voice_status=QUEUED` for a queued fake clip; last STORED SOS and duplicate command cache are RAM-only and not valid across reboot. No DFPlayer, LTE, real Wi-Fi positioning, recognition or battery driver. Firmware V5 payload has not been sent from real board to broker.
- **Next step:** Implement and test voice/network adapters and persistent command history after actual board/interface review; then supervised hardware regression.

## M9 — Hardware

- **Status:** PARTIAL (documentation only)
- **Changed files:** `hardware/BOM.md`, `hardware/COMPATIBILITY_MATRIX.md`.
- **Tests executed:** none; no new hardware was available or connected.
- **Input update (2026-12-06):** The group confirmed the physical cane/board is not available yet and will complete it later. No hardware PASS claim is made from simulator or PlatformIO results.
- **Outstanding issues:** Board/module models, power design approval and supervised bench results are missing.
- **Next step:** Prepare BOM/compatibility checklist; test only when parts and technical supervision are available.

## M10 — Final evidence and report

- **Status:** PARTIAL
- **Changed files:** `docs/API_V5.md`, `ARCHITECTURE_V5.md`, `SECURITY_PRIVACY.md`, `DEPLOYMENT_RUNBOOK.md`, `TEST_PLAN_V5.md`, `DEMO_SCRIPT_V5.md`, `FINAL_REPORT_OUTLINE.md`, `FINAL_REPORT_DRAFT.md`, `REUSE_MATRIX.md`, `HANDOVER.md`, `tools/Start-LocalDemo.ps1` and this file.
- **Tests executed:** `python tests/run_software_checks.py --e2e` recorded 24/24 checks PASS in `tests/results/software-20261205T111024Z.json`: Java suite then 24/24, Python simulator 6/6, web/mobile checks, native safety/queue/command/UTC/voice/network tests, audio manifest, baseline/V5 mock PlatformIO builds, and local auth/SOS/push-token/sequence E2E scripts with fake provider and isolated DB. The latest separate Java run passed 31/31 on 2026-12-06, including per-installation FCM worker tests. Separate headless Chrome mobile viewport and Streamlit simulator Start/Stop smoke tests passed. Latest Android sync, debug APK build, emulator installation and authenticated overview/map/history/SOS/geofence/settings/ACK/logout flows passed using an isolated V5 DB. A native logout crash without Firebase was found and fixed, then push-unconfigured and logout were retested. The reconstructed and actual-legacy-copy migration rehearsals, production-profile health checks and backup/restore drills also passed. The latest production-profile startup after the new delivery schema and token query returned HTTP 200 health; the two baseline sentinel rows remained (`1|1|1`: telemetry, incident, delivery table). Offline Maven `package -DskipTests` passed using the installed user Maven cache and produced `backend/target/smartcane-backend-0.1.0-SNAPSHOT.jar`; packaging with the workspace cache alone failed because jar-plugin dependencies were missing there.
- **Latest local demo work (2026-12-06):** `tools/Start-LocalDemo.ps1` now checks/starts Docker services, uses the isolated test DB when starting a JAR, verifies the demo login and simulator device grant, connects the authorized phone with ADB reverse, installs the APK if needed and opens it. The already-running backend path passed on port 8082. A cold JAR start first failed because Windows supplied an unsupported PostgreSQL timezone; passing `-Duser.timezone=UTC` fixed it. The port 8083 startup then passed health/account/device checks, and that temporary backend process and ADB reverse were removed. The main port 8082 backend was subsequently restarted through the same script bound only to 127.0.0.1. With the renamed demo account, `python -m tests.v5_auth_e2e`, `python -m tests.v5_local_e2e`, `python -m tests.v5_push_token_e2e`, `python -m tests.v5_sequence_e2e` and real-phone UI smoke all passed. This verifies the local simulator demo, not hardware, real FCM or VPS.
- **Report work (2026-12-06):** Added `docs/FINAL_REPORT_DRAFT.md`, a six-section evidence-backed local-demo report draft. Reuse and architecture documents were corrected to reflect actual Android APK/phone and authenticated SSE tests. No new experimental hardware metrics were entered.
- **Outstanding issues:** No full browser UI test, independent VPS or production cutover, physical phone push, real GNSS/voice/LTE metrics, or complete quantitative matrix. Authenticated emulator and real Android phone flows passed with synthetic data; HTTPS deployment and real push remain untested. Report remains an evidence-backed outline, not a submitted final report. The packaged JAR has not been exercised as a deployed container.
- **Next step:** Complete remaining software tests and external-resource gates; fill measured results only after the actual experiments.
