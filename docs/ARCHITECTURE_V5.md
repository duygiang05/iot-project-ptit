# Connect Pro V5 software architecture

```mermaid
flowchart LR
  S[Existing ESP32 safety loop] -->|local buzzer and motor| L[Local alert]
  S -->|V4 or opt-in V5 MQTT| B[Broker]
  V[Virtual cane, test ID] -->|V5 MQTT| B
  B <--> A[Spring Boot backend]
  A <--> D[(PostgreSQL)]
  M[Capacitor Android or web] <-->|HTTPS REST and bearer token| A
  A -->|fake by default, FCM when configured| N[Notification provider]
```

The local safety loop keeps the midterm SOS button, tilt logic, buzzer and vibration response. It does not depend on backend/network response. The V5 firmware build is opt-in; pending events have a stable ID and persisted payload. The simulator sends the same V5 contract with a separate synthetic ID. The backend validates topic/device, stores telemetry/incidents, computes geofence transitions, publishes application `STORED` ACK after commit and queues caregiver commands. The app polls the authenticated REST API. Authenticated SSE connection passed the isolated local E2E test; the phone UI uses polling. Real FCM, LTE and playback hardware are not verified.

```mermaid
sequenceDiagram
  participant C as Cane/simulator
  participant B as Broker
  participant A as Backend
  participant D as PostgreSQL
  participant U as App
  C->>B: SOS event with stable ID and snapshot
  B->>A: events
  A->>D: commit incident and outbox
  A->>B: event-acks STORED
  B->>C: STORED (remove pending event)
  U->>A: authenticated caregiver acknowledgment
  A->>D: commit acknowledgment and command
  A->>B: CAREGIVER_ACK command
  C->>B: command-acks (simulator: SIMULATED)
  B->>A: command-acks
  A->>D: update command state
```

Location flow: GNSS FIX with coordinates → latest/history → geofence Haversine+dwell/hysteresis → transition alert. Stale/no fix has `NONE` or explicit last known; it never creates a fresh map point. Wi-Fi positioning provider is pending. Online status currently uses telemetry freshness, not full MQTT LWT status. The data model is described in `DATA_MODEL_V5.md`; actual entity relationships should be converted to an ERD after the migration is tested on a restored legacy database.
# Final local scope addition

REAL data path: midterm ESP32 (`cane-connect-01`) → authenticated LAN Mosquitto (`1884`, explicit laptop IPv4) → Spring Boot and isolated PostgreSQL → Android through loopback API/ADB reverse. Caregiver ACK returns through backend MQTT commands to the same REAL topic; `APPLIED` means firmware accepted the command, with cane voice `UNAVAILABLE`. SIM (`cane-connect-sim-01`) remains separate in registry, grants and test evidence. Phone reference is a separate short-lived API/memory cache, never telemetry, incident location, geofence input or online state. Android TTS is opt-in foreground feedback, not a speaker on the cane.
