# API V5 implemented surface

Base URL: `/api`. Production requires `Authorization: Bearer <access_token>` except health and login/refresh. JSON fields in device telemetry responses are Java camelCase; MQTT input remains snake_case. A device ID is object scoped by the authenticated user's grant. Owner and caregiver can acknowledge SOS; viewer can only read. Current responses are implementation DTO/entity shapes and should be stabilized before a public client release.

| Method | Path | Purpose | Access |
|---|---|---|---|
| GET | `/health` | Database readiness (`ok`) | Public |
| POST | `/auth/login` | Username/password to access+refresh token | Public |
| POST | `/auth/refresh` | Rotate refresh token | Valid refresh token |
| POST | `/auth/logout` | Revoke session and user push installations | Authenticated |
| GET | `/auth/me` | Current user | Authenticated |
| GET | `/devices` | Granted devices and roles | Authenticated |
| GET | `/devices/{id}/status` | Online freshness, source, simulation flag | Device grant |
| GET | `/devices/{id}/telemetry/latest` | Latest sensor snapshot | Device grant |
| GET | `/devices/{id}/telemetry?limit=...` | Recent telemetry | Device grant |
| GET | `/devices/{id}/location/latest` | Current or last known location | Device grant |
| GET | `/devices/{id}/locations?limit=...` | Location history | Device grant |
| GET | `/devices/{id}/incidents` | Incident history | Device grant |
| GET | `/devices/{id}/stream` | Existing SSE telemetry/status stream | Device grant with bearer header |
| GET | `/devices/{id}/incidents/{eventId}` | Event, caregiver/device ACK details | Device grant |
| POST | `/devices/{id}/incidents/{eventId}/acknowledgments` | Idempotent caregiver ACK | Owner/caregiver |
| GET | `/devices/{id}/commands/{commandId}` | Command state and voice status | Device grant |
| GET, PUT | `/devices/{id}/geofence` | Read or set one circular fence | Read grant; owner/caregiver write |
| GET | `/me/installations` | Own push installation status, no raw token | Authenticated |
| PUT, DELETE | `/me/installations/{installationId}/push-token` | Register/disable FCM token | Authenticated |

Legacy `POST /devices/{id}/commands/cancel-sos` remains for the V4 cane and must not be presented as caregiver ACK. The existing SSE endpoint remains, but the Android client polls REST while in the foreground; the browser's native EventSource cannot attach the required bearer header and the web dashboard's old unauthenticated SSE flow is only for local development with security disabled.

Errors: unauthenticated 401, insufficient role 403, inaccessible device/event 404, malformed input 400, duplicate event ID with different content rejected. API requires HTTPS outside loopback; TLS deployment has not been tested. `simulated` comes from the server device registry, not from a trusted device payload.
# F4 phone reference (final local scope)

`GET|PUT|DELETE /api/devices/{id}/phone-reference` is available only for a registered, enabled `REAL` device. A valid bearer token is required even when dev security is disabled. Granted users may GET; only OWNER may PUT/DELETE. Missing or expired reference returns HTTP 204. PUT requires JSON `latitude`, `longitude`, `accuracy_m`, `measured_at` (UTC ISO instant), `consent:true`, `co_located:true`. Invalid, stale or future fixes return 400; older updates return 409; rapid repeat returns 429. Response source is `PHONE_LOCATION` with `measured_at`, `age_ms`, `expires_at`; server memory TTL is 45 seconds. It is not telemetry, history, geofence input or device online status. No migration is required.
