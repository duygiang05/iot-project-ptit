# Smart Cane backend

Spring Boot 3.3, Java 21, MQTT event/telemetry consumer, PostgreSQL, REST read API, and optional Telegram alerts.

## Local run

Start Mosquitto and PostgreSQL from the project root:

```powershell
docker compose --env-file .env -f infra/compose.yaml up -d
```

From the `backend` directory, the app automatically loads the project-root `.env`
for PostgreSQL and Telegram credentials. Environment variables still override
values from that file. Then run:

```powershell
mvn test
mvn spring-boot:run
```

Telegram variables are optional. If absent, events are still saved and Telegram is skipped. Keep real credentials in the untracked `.env` or in the process environment; never commit them. Use a test bot/chat while running notification integration cases.

The backend notifies for committed SOS and `CANE_FALL_ALERT` incidents, includes a Maps URL only for validated GPS coordinates, and ignores duplicate `event_id` values. `CANCEL` and `CANE_FALL_SUSPECTED` are stored without Telegram notifications.

Read API: `/api/devices/{deviceId}/incidents?limit=20` and `/api/devices/{deviceId}/telemetry/latest`.
