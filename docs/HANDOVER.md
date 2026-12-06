# Software handover

## What is ready

The current branch contains incremental backend, simulator, web, Android source, a debug APK and opt-in V5 firmware code. The midterm `cane-01` source remains. No Git push, production deployment, release APK, physical voice or LTE result is included. Test evidence and open gaps are in `IMPLEMENTATION_STATUS.md` and `TEST_PLAN_V5.md`.

## Local setup

For the prepared USB phone demo on this laptop, run `powershell -NoProfile -ExecutionPolicy Bypass -File tools/Start-LocalDemo.ps1` from the repository root with Docker Desktop open and the phone authorized for USB debugging. It starts a JAR backend on the isolated demo DB when needed, binds the API to 127.0.0.1 and checks the demo account/device grant. `docs/DEMO_SCRIPT_V5.md` lists the synthetic telemetry/SOS steps. The evidence-backed report starting text is `docs/FINAL_REPORT_DRAFT.md`.

- Java 21/Maven, Python 3, Node 24/npm, PlatformIO and Docker are used. Copy `.env.example` into a private `.env`; do not commit it. Use a separate test database and test device grant. Keep the existing database/volumes.
- Start local broker/PostgreSQL from `infra/compose.yaml`; backend config and run steps are in `DEPLOYMENT_RUNBOOK.md`. Start the simulator from `simulator/README.md` and mobile/web from `mobile/README.md` and `frontend/`.
- Run test commands in `TEST_PLAN_V5.md`. The latest Java suite passed 31/31. Offline Maven packaging with the installed user cache produced `backend/target/smartcane-backend-0.1.0-SNAPSHOT.jar`; it has not been deployed. Android SDK Platform 36 is now installed. The latest `npm run sync:android` and `assembleDebug` passed; the debug APK is `mobile/android/app/build/outputs/apk/debug/app-debug.apk`. It installed on the API 37 emulator and ZTE 8050 Android 13 phone. With `adb reverse tcp:8082 tcp:8082`, an isolated V5 test DB and the production-profile backend, authenticated phone login, overview, synthetic GNSS map, history, SOS list/ACK, geofence and settings passed. A synthetic phone ACK reached `APPLIED|SIMULATED` on the simulator. A crash on emulator logout without Firebase was fixed and retested. HTTPS endpoint and real Firebase push delivery remain untested. A release signing key is owned by the team and must stay outside Git.
- The latest mobile CSS passed web build, a 390×844 browser smoke test and Android sync. The Streamlit simulator UI also passed a Chrome Start/Stop smoke test against the local broker without sending SOS. The earlier automatic approval usage limit was resolved before the successful sync.
- For the V5 firmware software build use `pio run -d firmware -e esp32dev_v5_mock`; the default `esp32dev` stays V4-compatible. Do not upload the V5 build to a prototype until board configuration, power and supervised bench review are done.

## Required next inputs/actions

Actual board/module models and datasheets; approved power/interface review; Firebase test project/service credentials and test phone; production domain/VPS/certificates and broker identity. The actual midterm DB was found in the project Docker volume and its backup/restore plus V5 migration passed on an isolated copy; no extra legacy DB file is needed. Managed migration history and a controlled production cutover are still required. Review the production templates and security gaps before public exposure. Record each result in the test matrix; leave untested cells unclaimed.

## Data and release notes

Local test state is gitignored. The observed 24/24 aggregate software check record is `tests/results/software-20261205T111024Z.json`; later Java 31/31 and Android tests are separate runs. They do not cover hardware or deployment. Never include private GPS, tokens, service accounts or signing keys in a handoff artifact. The manual SQL draft is additive and has been applied to isolated reconstructed and actual-legacy-copy databases only; the original midterm database remains untouched. The actual backup at ignored `tests/.state/legacy_smartcane_20261206.dump` may contain location data and must remain private. The FCM outbox now stores a separate retry state for each installation, but real FCM delivery and concurrent worker recovery remain untested. This handover describes the software state as of 2026-12-06, not a production release.
# F0–F8 handover update

Use [FINAL_DEMO_QUICKSTART.md](FINAL_DEMO_QUICKSTART.md) for local SIM/REAL startup and [FINAL_ACCEPTANCE.md](FINAL_ACCEPTANCE.md) for observed versus blocked gates. REAL firmware build target is `esp32dev_v5_real`; existing V4/mock targets remain. The REAL provisioning script is idempotent and restricted to a `smartcane_*` demo DB. Broker `infra/compose.demo-lan.yaml` requires an explicit laptop Wi-Fi IPv4, password file and ACL. Backend/API remain loopback; Android uses USB reverse. Keep simulator as labeled fallback. If REAL setup fails, stop only the project demo process and return to `tools/Start-LocalDemo.ps1 -Mode SIM`; keep DB/volumes untouched. Physical board/FCM results remain pending.
