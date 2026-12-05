# Deployment runbook — template, not a deployed service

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
