# MQTT Contract V5 (software contract)

Namespace: `smartcane/{device_id}/...`, where ID matches `[A-Za-z0-9_-]{1,64}`. Topic ID and JSON `device_id` must match. `cane-01` remains V4 baseline; `cane-connect-sim-01` is synthetic test data; `cane-connect-01` is reserved for a real registered device. The `simulated` payload flag is informational and must never grant access.

| Suffix | Direction | QoS | Retained | Meaning |
|---|---|---:|---|---|
| `telemetry` | device → server | 0 | no | periodic snapshot |
| `events` | device → server | 1 | no | SOS, fall, CANCEL |
| `status` | device → server | 1 | yes | online/offline/LWT |
| `event-acks` | server → device | 1 | no | event stored after DB commit |
| `commands` | server → device | 1 | no | caregiver action |
| `command-acks` | device → server | 1 | no | command result |

See `tests/v5.telemetry.json` and `tests/v5.event.json` for fixtures. V5 adds `schema_version`, `boot_id`, `seq`, location quality/source/time, network type, battery percent and voice state. Missing V5 fields remain valid V4; Java API returns camelCase entities for legacy endpoints. Integer ADC fields reject floating point and string. Coordinates must be paired; GNSS FIX requires them; WIFI and LAST_KNOWN also require a measurement timestamp; NONE forbids coordinates. `gps_hdop` is unitless and is not meters. Battery is null until measured. `simulated=true` always means test data.

An MQTT QoS1 PUBACK only confirms broker receipt. Device may remove a pending event only after `event-acks` JSON with matching device/event and `status=STORED`. Retrying must use the original ID and location snapshot. CAREGIVER_ACK is distinct from CANCEL_SOS and from physical playback confirmation. The existing firmware string `CANCEL_SOS` path remains legacy only for `cane-01`.

The current backend processes telemetry/events but the full event-acks/commands lifecycle is still tracked in `IMPLEMENTATION_STATUS.md`. This document states the target contract and which portions were tested are recorded there.
# Final local REAL identity

REAL firmware topics are `smartcane/cane-connect-01/{telemetry,events,status,event-acks,commands,command-acks}`; simulator remains `cane-connect-sim-01` and V4/mock firmware remains `cane-01`. REAL events and command/application ACK use QoS 1. The LAN demo broker is separate from loopback dev broker and requires password/ACL; see `infra/compose.demo-lan.yaml`. REAL reports `voice_status=UNAVAILABLE` for caregiver command ACK because the existing cane has no speaker. Plain `CANCEL_SOS` command is legacy V4 only; local cancellation on the cane remains independent.
