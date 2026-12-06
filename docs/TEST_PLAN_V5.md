# V5 test matrix and evidence rules

`PASS` requires an actual command, exit code and observed result. `PARTIAL` means only a subset was exercised. `NOT RUN` means no evidence. Tests use synthetic `cane-connect-sim-01` and an isolated PostgreSQL database. Never run the E2E scripts against an existing user database.

| ID group | Current verification | Result / gap |
|---|---|---|
| B01–B03 | Java MessageService tests, V4 compatibility and V5 validation; same-boot sequence E2E | Unit and sequence E2E PASS; malformed topic E2E and cross-boot ordering remain |
| S01–S02 | 60 second simulator CLI, API online during stream, offline after freshness interval; Streamlit Chrome UI Start/Stop against local broker | Local E2E and UI smoke PASS; reconnect fault injection remains |
| S03–S04 | No-fix API behavior, synthetic Wi-Fi position and same-boot sequence E2E | PARTIAL; stale/last-known browser smoke and sequence E2E passed, forced reconnect remains |
| L01–L02 | Backend location mapping; no firmware GNSS quality native test or Wi-Fi provider | PARTIAL |
| G01–G02 | Geofence math unit, uncertain boundary after confirmed exit, return inside then a new exit, and isolated DB outside alert with no duplicate | PARTIAL; broader accuracy matrix and real GNSS pending |
| A01–A05 | Local MQTT→DB→STORED→HTTP caregiver ACK→command ACK script; real Android phone displayed and ACKed a synthetic SOS while simulator command reached APPLIED/SIMULATED; native persistent queue test; fake outbox retry/backoff; per-installation FCM retry/lease and invalid-token unit tests | PARTIAL; real FCM, concurrent DB workers, process restart and rollback E2E pending |
| A06–A07 | Command and CANCEL flows | PARTIAL; expiry/physical cancel separation E2E pending |
| SEC01–SEC03 | Isolated auth E2E for 401/403/404, refresh rotation/logout, authenticated SSE and CORS; role check in ACK E2E | PARTIAL; broker ACL/TLS and expiry timing pending |
| N01–N03 | Fake provider unit; push-token registration/logout E2E; Android emulator missing-Firebase guard displayed without crash; mocked FCM worker invalid-token conditional disable | PARTIAL; real FCM/phone and invalid-token provider response untested |
| UI01–UI03 | Mobile JS check/build, latest Capacitor sync, 390×844 Chrome smoke, Gradle debug APK build/install; authenticated API 37 emulator flows; ZTE 8050 Android 13 physical-phone login, overview, synthetic GNSS map, history, SOS list/ACK, geofence and settings over USB ADB reverse | PARTIAL; HTTPS, real push and accessibility audit untested |
| F01–F03 | Native SafetyModule, queue, command, UTC, fake voice and fake network tests; both PlatformIO builds; audio manifest schema | PARTIAL; real voice/network and board timing pending |
| H01–H03 | Hardware experiments | NOT RUN |
| D01–D02 | Compose template syntax; reconstructed baseline rehearsal; actual midterm DB `pg_dump -Fc` → `pg_restore --exit-on-error` to an isolated copy; V5 SQL applied twice in transactions; original-column hashes, constraints and 50,267/319 row counts match; production-profile `ddl-auto:validate` startup and HTTP 200 health | PARTIAL; managed migration, production cutover and VPS remain untested |

Commands from project root (Windows PowerShell):

```powershell
python tests/run_software_checks.py --e2e

$env:MAVEN_OPTS='-Duser.home=D:\IOT-PROJECT'
cd backend; mvn '-Dmaven.repo.local=D:\IOT-PROJECT\.m2\repository' test; cd ..
python -m unittest discover -s simulator/tests -v
python -m streamlit run simulator/app.py --server.headless true --server.address 127.0.0.1 --server.port 18501
# In a second terminal: python -m tests.v5_simulator_ui_smoke
g++ -std=c++17 -Ifirmware/include tests/SafetyModuleTest.cpp firmware/src/SafetyModule.cpp -o tests/safety-test.exe
.\tests\safety-test.exe
g++ -std=c++17 -Ifirmware/include tests/OfflineEventQueueTest.cpp firmware/src/OfflineEventQueue.cpp -o tests/offline-event-queue-test.exe
.\tests\offline-event-queue-test.exe
$env:PLATFORMIO_CORE_DIR='D:\IOT-PROJECT\.platformio-core'
pio run -d firmware -e esp32dev
pio run -d firmware -e esp32dev_v5_mock
cd mobile; npm ci; npm run check; npm run build; npm run sync:android
```

`tests/v5_local_e2e.py`, `v5_auth_e2e.py`, `v5_push_token_e2e.py` and `v5_sequence_e2e.py` require the isolated local broker, security-enabled backend, and ignored test credentials. Their assertions fail with a nonzero exit code. The 2026-12-05 aggregate run recorded 24/24 checks PASS at `tests/results/software-20261205T111024Z.json`; this is software evidence only. A later separate Java run passed 28/28 after two outbox retry tests and two geofence state tests were added; the latest Java run passed 31/31 on 2026-12-06 after three per-installation FCM worker tests. A separate `tests/v5_browser_smoke.py` headless Chrome check passed at 390×844 after the navigation CSS fix. Authenticated API 37 emulator screenshots are in ignored `tests/.state/android-*.png`; they include map/history/SOS/geofence and a successful logout after the Firebase crash fix. The latest production-profile startup with the additive delivery table returned HTTP 200 health and preserved the two baseline sentinel rows. An offline backend JAR package succeeded with the installed user Maven cache; the JAR was not deployed. Record future runs under `tests/results/` with `test_id,run_id,device_id,is_simulated,scenario,timestamp_utc,expected,actual,pass,latency_ms,error_note`. Do not fill unmeasured latency or GNSS accuracy with estimates. The quantitative experiment design is in the master plan §14.2; it needs a supervised test protocol and actual devices before results can be entered.
# F0–F8 final gate addition

The 22 acceptance case IDs R01–R22 are tracked in `tests/results/final_completion_*.json` and summarized in [FINAL_ACCEPTANCE.md](FINAL_ACCEPTANCE.md). Run `python tests/run_software_checks.py` for software checks only; `--e2e` requires confirming isolated DB, fake provider and test device first. Include `esp32dev_v5_real` in firmware regression. Physical board, phone location fix, handset TTS and FCM receipt must each be separately observed; a build or simulator result is not a substitute. Keep private GPS, credentials and phone screenshots in ignored `tests/.state/`.
