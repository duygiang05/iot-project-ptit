# Firmware V5 software path

Default PlatformIO environment `esp32dev` keeps the existing midterm JSON/event flow and local safety behavior. Opt-in `esp32dev_v5_mock` enables V5 metadata, a bounded eight-slot NVS pending event queue, application `STORED` ACK matching, a command gate and fake serial voice player. It does not enable physical voice, LTE, Wi-Fi positioning, recognition or battery monitoring. No new pins were assigned.

An event is captured with ID, boot nonce, uptime and GNSS snapshot before MQTT delivery. The record is written to one NVS slot before the SafetyModule event is popped. On reboot, valid checksummed records are replayed. QoS1 broker acceptance does not remove a record; a matching V5 device/event `STORED` ACK does. Storage failure or full capacity is logged as degraded and leaves the current event in SafetyModule RAM, which is itself bounded; there is no claim of an unlimited durable queue. The fake native store exercises write/erase fault and corruption paths; physical flash power-loss behavior remains untested.

The V5 command gate accepts only a caregiver ACK for the most recently STORED SOS in RAM, with a trusted UTC clock, matching device/event, valid issue/expiry window and new command ID. Until SNTP establishes time, it rejects the command. Caregiver ACK never cancels the local SOS. Rejected/duplicate commands return an ACK; `voice_status=QUEUED` in the mock means a fake serial clip was queued, not that audio played. The last STORED SOS and command dedup cache do not survive reboot yet; this is a known limit before physical integration.

`VoiceManager` is a bounded nonblocking queue with priority, duplicate suppression and cooldown. `SerialVoicePlayer` prints `SIMULATED: CLIP_ID` only. `audio_manifest.json` names intended Vietnamese clips; `python firmware/tools/check_audio_manifest.py` validates schema, while `--files <directory>` requires actual MP3s and fails if they are absent. No MP3 or DFPlayer driver is supplied as tested hardware.

`NetworkManager` is a pure software policy for choosing and retrying a preferred link through a fake adapter in native tests. It has no modem or Wi-Fi driver connection in the firmware build, so no LTE or failover result is claimed.

Build and native test commands are in `TEST_PLAN_V5.md`. Board upload and bench testing require the actual board revision and supervised interface/power review in `hardware/COMPATIBILITY_MATRIX.md`.
# F1/F2 REAL environment update

Build `pio run -d firmware -e esp32dev_v5_real` for the unchanged midterm pin/sensor layout. This environment uses `cane-connect-01`, separate `sc-v5-real` NVS event storage, V5 ACK contract and `voice_status=UNAVAILABLE`; no LTE, audio or battery driver is enabled. V4 and V5 mock remain separate build targets. `WifiSecrets.h` is private and must hold the laptop's permitted Wi-Fi IPv4, port 1884 and the cane-specific broker username/password. Do not upload without board/version/power review and a supervised bench plan.

When NEO-6M supplies fresh valid date and time, REAL V5 telemetry includes UTC `location_timestamp` from that GNSS sample. Otherwise it is null, and backend must not infer a fresh REAL location from MQTT receipt time. A successful firmware compile is software evidence only.
