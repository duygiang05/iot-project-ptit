# Deployment runbook — template, not a deployed service

## Final local REAL demo (separate from legacy loopback broker)

Use only a private, permitted Wi-Fi/hotspot shared by the laptop and the existing ESP32. Keep PostgreSQL and HTTP API bound to loopback. Do not change firewall rules automatically; ask the responsible network administrator if local policy blocks the explicit port. MQTT on this test LAN is not TLS and must not be exposed to the Internet.

```powershell
cd D:\IOT-PROJECT
New-Item -ItemType Directory -Force tests/.state/mqtt-demo | Out-Null
# Each command prompts interactively; never put a password on the command line or in Git.
docker run --rm -it --mount "type=bind,source=$PWD\tests\.state\mqtt-demo,target=/mosquitto/config" eclipse-mosquitto:2 mosquitto_passwd -c /mosquitto/config/passwords backend
docker run --rm -it --mount "type=bind,source=$PWD\tests\.state\mqtt-demo,target=/mosquitto/config" eclipse-mosquitto:2 mosquitto_passwd /mosquitto/config/passwords cane-connect-01
docker run --rm -it --mount "type=bind,source=$PWD\tests\.state\mqtt-demo,target=/mosquitto/config" eclipse-mosquitto:2 mosquitto_passwd /mosquitto/config/passwords acl-negative-test
$env:DEMO_LAN_IP = 'REPLACE_WITH_LAPTOP_WIFI_IPV4'
docker compose -f infra/compose.demo-lan.yaml config --quiet
docker compose -f infra/compose.demo-lan.yaml up -d broker
powershell -NoProfile -ExecutionPolicy Bypass -File tools/Provision-RealDemoDevice.ps1 -OwnerLogin 'REPLACE_WITH_DEMO_LOGIN'
```

The broker binds only `${DEMO_LAN_IP}:1884`, rejects anonymous clients, and reads the checked-in ACL. The device user can publish only `cane-connect-01` telemetry/events/status/command-acks and subscribe only its commands/event-acks. Test a cross-device publish/subscribe with `acl-negative-test` before physical use. Store passwords in `tests/.state/mqtt-demo/passwords` and private `WifiSecrets.h`; both are ignored. Pass the backend account/secret via local process environment or launcher REAL parameters. Never point the provisioning script at the original `smartcane` DB. The REAL launcher refuses to reuse an already-running backend whose broker mode it cannot verify. Stop only the project demo process after verifying its PID, then restart in REAL mode.
On Windows Docker Desktop, `mosquitto_passwd` can create the mounted password file as root with mode `600`, which makes Mosquitto's non-root runtime unable to read it. If the broker log says `Unable to open pwfile`, set the file owner/group and read permissions so the Mosquitto runtime can read it while other local users cannot, then restart this broker. The disposable loopback test used mode `644` only on random, test-only password hashes inside the Git-ignored folder. The ACL test in `tests/v5_broker_acl_e2e.py` uses these disposable credentials in `tests/.state/mqtt-demo/test-credentials.json`; regenerate private credentials with restricted permissions before connecting a physical cane. A pass on `127.0.0.1:1884` proves authentication/ACL behavior, not Wi-Fi LAN reachability.

## Local software verification

1. Use `.env.example` to create an untracked `.env` with local test values. Keep existing `.env` and database volumes untouched.
2. Start the existing local `infra/compose.yaml` services with `docker compose --env-file .env -f infra/compose.yaml up -d`. The development broker is bound to loopback in the current template.
3. Create a separate test database for simulator/E2E. Set `DB_URL`, `SERVER_PORT`, `SECURITY_ENABLED=true`, `NOTIFICATION_PROVIDER=fake`, `TELEGRAM_ENABLED=false`, `TEST_ACK_ENABLED=false` for the backend process. Do not point tests at a production or midterm database.
4. Run `cd backend; mvn test`, then `mvn spring-boot:run`; check `/api/health`. Run the simulator and E2E tests only with test-device grants. Mobile commands are in `mobile/README.md`.

## Production preparation (not yet approved/tested)

- Review the manual additive SQL migration against a restored copy of the old DB. `application-prod.yml` uses `ddl-auto: validate`; it does not apply migrations.
- Provide server domain, trusted HTTPS certificate, broker TLS certificate and per-device ACL/credentials. Verify the Java MQTT client trusts the broker certificate. `infra/compose.prod.yaml`, `mosquitto.prod.conf`, `mosquitto.acl.example` and `Caddyfile.prod` are templates only.
- Provision a bootstrap owner securely, then separate caregiver/viewer grants and real device identity. Rotate bootstrap secrets after first use. Store production credentials outside Git and use a protected secret mechanism.
- On a fresh production database, set `SECURITY_BOOTSTRAP_LOGIN`, `SECURITY_BOOTSTRAP_PASSWORD` (at least 16 characters), `SECURITY_BOOTSTRAP_DEVICE_ID` and `SECURITY_BOOTSTRAP_DEVICE_TYPE` (`REAL` or `SIM`) in the private deployment environment. After the owner is created, remove the bootstrap password from that environment.
- Configure Firebase Admin credentials only on the backend host if real push is required; use a separate Firebase Android app configuration and test phone. Set `FIREBASE_ADMIN_CREDENTIALS_FILE` to an absolute host path outside Git and add `-f infra/compose.prod.fcm.yaml` to the Compose command. That override mounts the JSON read only at `/run/secrets/firebase-admin.json` and sets `GOOGLE_APPLICATION_CREDENTIALS` for the backend. Keep `NOTIFICATION_PROVIDER=fake` without the override until test evidence exists.
- Test database backup and restore on an isolated copy, health checks, restart/reconnect, retention and logs before enabling public access. The current backend outbox/ACL/TLS still have open work; do not treat `docker compose config` as a deployment validation.
- After authorization and readiness, test from a separate network, including laptop powered off, before claiming independent operation. Record actual evidence and rollback steps for the chosen host. No VPS was contacted in this implementation.

`docker compose -f infra/compose.prod.yaml config --quiet` and the same command with `-f infra/compose.prod.fcm.yaml` were run with dummy environment values and passed syntax validation only. No production container was started.
