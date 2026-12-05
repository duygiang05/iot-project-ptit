# Data model V5, incremental

Existing `telemetry` and `incident` JPA tables remain. Nullable V5 fields were added to both entities. The code now also contains `device`, `user_account`, `user_device_access`, `auth_session`, `device_token`, `geofence`, `incident_ack`, `device_command`, `notification_outbox` and `notification_delivery` entities. Each FCM recipient installation has its own `notification_delivery` row and retry/lease state; the event-level `notification_outbox` row tracks materialization. `backend/src/main/resources/db/manual/V5__add_contract_fields.sql` contains additive statements for the V5 entities. It passed both a reconstructed baseline rehearsal and a rehearsal on a `pg_restore` copy of the actual midterm `smartcane` database. On the actual copy, original-column hashes and original constraints matched, 50,267 telemetry and 319 incident rows remained, the SQL ran twice, and production-profile Hibernate `ddl-auto:validate` passed. The private backup is in ignored `tests/.state/`. This remains a manual SQL draft without managed Flyway history or a production cutover rehearsal. The original midterm database has not been migrated.

```mermaid
erDiagram
  DEVICE ||--o{ TELEMETRY : reports
  DEVICE ||--o{ INCIDENT : emits
  DEVICE ||--o| GEOFENCE : has
  DEVICE ||--o{ USER_DEVICE_ACCESS : grants
  USER_ACCOUNT ||--o{ USER_DEVICE_ACCESS : holds
  USER_ACCOUNT ||--o{ AUTH_SESSION : opens
  USER_ACCOUNT ||--o{ DEVICE_TOKEN : registers
  INCIDENT ||--o| INCIDENT_ACK : acknowledged
  INCIDENT ||--o{ DEVICE_COMMAND : targets
  INCIDENT ||--o| NOTIFICATION_OUTBOX : queues
  NOTIFICATION_OUTBOX ||--o{ NOTIFICATION_DELIVERY : dispatches
```

The diagram shows logical relationships between implemented entities. It does not claim database foreign keys or that a legacy database has been migrated. Keep `Instant` in UTC. One-second telemetry is about 86,400 rows per day per device; retention requires an explicit opt-in and backup, never an automatic deletion of historical data. On 2026-12-05, `smartcane_migration_agent_20261205` was created from `tests/sql/legacy_schema_repro.sql` with one baseline row in each old table. The V5 SQL ran twice in a transaction without error; both original rows were still present with the original values. A mismatch in two Hibernate column names was corrected and the production profile validated the resulting schema. This reproduction is not a restored copy of the user's legacy data.
