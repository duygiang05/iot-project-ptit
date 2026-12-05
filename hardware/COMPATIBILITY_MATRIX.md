# M9 — compatibility review

`TBD` means the part or its electrical/mechanical interface has not been verified on the actual prototype. A successful software build does not change this status.

| Module | Board/photo/version | Function | Interface | Logic/supply from datasheet | Bus/resource | Driver | Dimensions | Official document | Status | Reviewer |
|---|---|---|---|---|---|---|---|---|---|---|
| Existing ESP32 | TBD | Controller | Wi-Fi, UART, I2C, GPIO | TBD | All | Arduino ESP32 | TBD | Board datasheet TBD | TBD | TBD |
| Existing GNSS | TBD | GNSS position | UART | TBD | Existing UART2 | TinyGPSPlus | TBD | Datasheet TBD | TBD | TBD |
| Existing MPU6050 | TBD | Tilt | I2C | TBD | Existing I2C | Adafruit MPU6050 | TBD | Datasheet TBD | TBD | TBD |
| Existing distance sensors | TBD | Obstacle/ground distance | GPIO | TBD | Existing GPIO | Baseline firmware | TBD | Datasheet TBD | TBD | TBD |
| DFPlayer candidate | TBD | Offline speech playback | Serial | TBD | UART allocation TBD | `IVoicePlayer` mock pending | TBD | Datasheet TBD | TBD | TBD |
| LTE candidate | TBD | Data fallback | UART/USB TBD | TBD | UART allocation TBD | Transport adapter pending | TBD | Datasheet TBD | TBD | TBD |
| Recognition candidate | TBD | Optional spoken status commands | I2C/UART TBD | TBD | Bus allocation TBD | Disabled | TBD | Datasheet TBD | TBD | TBD |
| Fuel gauge candidate | TBD | Battery reading | I2C TBD | TBD | Bus allocation TBD | Disabled | TBD | Datasheet TBD | TBD | TBD |

Before integration, review UART sharing against the existing GNSS, I2C addresses against the IMU, boot and flash GPIO use, total simultaneous load, enclosure fit, and the prototype's power approval. The current `PinConfig.h` is a baseline proposal only. Do not assign new pins or energize new modules from this table.

Supervised evidence checklist: exact part labels and datasheets; baseline local alert regression; GNSS FIX and stale-fix logs; playback result and delay; broker reconnection and pending SOS resend; module failure behavior; photos/logs with no private location or credentials. All remain **NOT TESTED** until evidence is collected.
