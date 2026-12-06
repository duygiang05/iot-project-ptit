# M9 — compatibility review

**F0–F8 scope update:** only existing midterm parts need physical review. DFPlayer/LTE/recognition/fuel-gauge candidates from the old plan are withdrawn from the final demo. No purchase, new wiring or power modification is required. Existing ESP32/GNSS/MPU6050/distance sensors and local alerts remain PENDING actual supervised inspection.

`TBD` means the part or its electrical/mechanical interface has not been verified on the actual prototype. A successful software build does not change this status.

| Module | Board/photo/version | Function | Interface | Logic/supply from datasheet | Bus/resource | Driver | Dimensions | Official document | Status | Reviewer |
|---|---|---|---|---|---|---|---|---|---|---|
| Existing ESP32 | TBD | Controller | Wi-Fi, UART, I2C, GPIO | TBD | All | Arduino ESP32 | TBD | Board datasheet TBD | TBD | TBD |
| Existing GNSS | TBD | GNSS position | UART | TBD | Existing UART2 | TinyGPSPlus | TBD | Datasheet TBD | TBD | TBD |
| Existing MPU6050 | TBD | Tilt | I2C | TBD | Existing I2C | Adafruit MPU6050 | TBD | Datasheet TBD | TBD | TBD |
| Existing distance sensors | TBD | Obstacle/ground distance | GPIO | TBD | Existing GPIO | Baseline firmware | TBD | Datasheet TBD | TBD | TBD |

Before physical verification, review the existing midterm wiring, enclosure and approved supply with the responsible person. Keep `PinConfig.h` unchanged; do not assign new pins or connect new modules from this table.

Supervised evidence checklist: exact existing part labels, local alert regression, GNSS FIX and stale-fix state, broker reconnection and pending SOS resend. All remain **NOT TESTED** until evidence is collected; no private location or credentials in photos/logs.
