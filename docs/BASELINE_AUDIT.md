# M0 baseline audit (2026-12-05, local)

- Branch: `final/connect-pro`, HEAD `081f1176` (`done all, prepare to final`). The branch already existed. No fetch, reset, merge, commit or push was performed.
- Existing local changes before implementation: `backend/pom.xml` timezone workaround; untracked `SMART_CANE_CONNECT_PRO_AGENT_MASTER_PLAN.md`. Both were preserved.
- Environment: Java 21, Maven 3.9.11, Python 3.12, Node, PlatformIO and MinGW g++ available. Maven needed `MAVEN_OPTS=-Duser.home=D:\IOT-PROJECT` and a workspace local repository due sandbox permissions. PlatformIO needed `PLATFORMIO_CORE_DIR=D:\IOT-PROJECT\.platformio-core`.
- `.env` was inspected for variable **names only**: `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`. Values were not read or printed.
- Baseline tests: Maven 15/15 pass; `node --check frontend/app.js` passes. Baseline PlatformIO firmware build passes with workspace cache. Old native `tests/SafetyModuleTest.cpp` did not compile because its call signature and event enum predated current `SafetyModule`; test was updated to current API, then 3/3 native cases passed.
- Docker engine access was denied by the environment; backend HTTP API was not running. No MQTT→DB→API end-to-end result is claimed. No volume or database was touched.
- Baseline limitations observed in source: fixed `cane-01` device in firmware/command API, no durable firmware SOS queue or server event ACK, stale mock coordinates/pin in dashboard, anonymous development broker on all interfaces, Telegram credential path enabled whenever present. The implementation addresses some of these and tracks the rest in `IMPLEMENTATION_STATUS.md`.
