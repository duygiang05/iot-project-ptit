# Security and privacy status

The production profile enables bearer authentication and database schema validation. Accounts, device grants and session hashes are stored in PostgreSQL. Access/refresh tokens are random opaque values; only their hashes are persisted. Passwords use BCrypt. Refresh rotates the session; logout revokes the session and disables that user's push installations. The Android shell keeps tokens only in memory and requires login after restart. API origin is configured through `SMARTCANE_CORS_ORIGINS`.

Telemetry, incidents and location are scoped to a registered device grant. The app labels simulator devices from the registry. No default coordinate or battery percentage is shown as live data. Server FCM payloads omit coordinates and are skipped for simulated incidents. The fake notification provider is the default. Telegram is disabled by default. Raw test credentials and test state are gitignored.

Current limits: no production TLS/ACL broker test, rate limiter, durable FCM per-recipient lease, retention/deletion policy, independent security audit, or HTTPS/VPS verification. The dev profile can disable authentication for local work; it must not be exposed publicly. Production compose is a template and needs real TLS certificates, broker credentials/ACL, migration review, backups and secret management before deployment. A server-side Firebase service account must never be copied into the Android project.

Only synthetic coordinates were used in automated tests. A future physical/location test needs consent, test IDs, a bounded retention period and anonymized evidence. Do not commit private GPS traces, passwords, access tokens, service-account files, Android signing keys or real contact lists.
