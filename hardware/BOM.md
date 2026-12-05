# M9 — proposed parts inventory (not a purchase order)

All items below are **TBD** until the actual board revision, module datasheet, enclosure and power arrangement are checked by the instructor or qualified technician. The current firmware pin map is a proposal from the midterm build, not a verified final schematic. No new hardware was connected or tested for this implementation.

| Block | Candidate | Qty | Current evidence | Decision |
|---|---|---:|---|---|
| Controller | Existing ESP32 DevKit compatible board | 1 | PlatformIO target `esp32dev`; physical revision unknown | Keep existing board for baseline |
| Distance | Existing HC-SR04 front/down | 2 | Baseline firmware sensor logic | Keep; bench regression pending |
| Motion | Existing MPU6050 | 1 | Baseline firmware safety module | Keep; bench regression pending |
| Environment | Existing water sensor and LDR | 1 each | Baseline firmware | Keep; recalibrate if replaced |
| Local alerts | Existing buzzer, vibration motor, LED and SOS button | 1 each | Baseline firmware | Keep local safety independent of cloud |
| GNSS | Existing NEO-6M and suitable antenna | 1 | TinyGPSPlus parser builds; no measured FIX data | Test baseline before replacement |
| Offline playback | DFPlayer Mini, compatible speaker, microSD | 1 each | Interface/manifest only | Select after board/power review |
| Voice recognition | Offline Vietnamese-capable module candidate | 1 | No verified accuracy | P1; decide after supervised test |
| Cellular | A7670/A7680/SIM7600 class evaluation board, antenna, data SIM | 1 set | No verified model, carrier or firmware | Evaluate after datasheet and power review |
| Power measurement | Fuel gauge matched to approved power system | 1 | Battery value remains null | P1 |
| Enclosure | Measured housing and fasteners | 1 | No physical dimensions supplied | Mechanical review pending |
| Power | Protected commercial supply suitable for verified modules | 1 | No power design approved | Instructor/technician approval required |

There is no automatic ordering. The final selection must record model, board revision, datasheet, owner and review result in `COMPATIBILITY_MATRIX.md`.
