# Midterm reuse matrix

Baseline commit: `081f1176` on `final/connect-pro`. No percentage is assigned because block weights and attribution have not been agreed by the group.

| Function | Midterm source | Disposition | V5 work | Evidence | Owner |
|---|---|---|---|---|---|
| Local SOS/tilt/cancel | `firmware/include/SafetyModule.h`, `firmware/src/SafetyModule.cpp` | Kept | Native regression updated | 3 native cases pass | Team attribution TBD |
| Local sensors/buzzer/motor | `firmware/src/main.cpp`, `PinConfig.h` | Kept | Opt-in V5 path around unchanged safety loop | PlatformIO builds; no board run | TBD |
| Wi-Fi/MQTT/GNSS | `firmware/src/main.cpp` | Extended | V5 ID, queue, ACK, GNSS quality fields | V5 mock build/native queue | TBD |
| MQTT ingestion | `backend` MQTT and message service | Extended | V5 schema validation, dedup, ACK, command | Java tests and local E2E | TBD |
| Database/REST | Existing JPA/read API | Extended | Location, geofence, incident and auth entities | Java/local E2E | TBD |
| Web dashboard | `frontend/index.html`, `app.js` | Extended | Shared mapper/config, no fake live GPS/battery | Node check | TBD |
| Telegram | Existing service | Retained but disabled by default | Simulation skip | Java tests | TBD |
| Virtual cane | None | New | MQTT simulator and UI | Python unit and 60s run | TBD |
| Android app | None | New | Capacitor UI over same REST schema | Debug APK built and installed on emulator and ZTE 8050; authenticated phone screens and synthetic SOS ACK passed | TBD |
| Push/auth/deployment | None | New | Fake/FCM adapter, bearer grants, templates | Auth and fake push-token E2E passed; real FCM receipt and VPS deployment untested | TBD |

Once the team agrees on functional block weights, compute `sum(weights of retained or extended blocks) / sum(all weights)` and state the weighting method. Do not use line count as a proxy for functional reuse without justification. Giang/Tùng contributions should be filled by the group from actual commits and work records.
