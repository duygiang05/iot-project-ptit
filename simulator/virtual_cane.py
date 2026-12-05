"""Local-only V5 MQTT cane simulator. All locations and actions are synthetic TEST data."""
from __future__ import annotations

import argparse
import json
import os
import tempfile
import threading
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

import paho.mqtt.client as mqtt


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


SCENARIOS = {
    "normal": {"gps_valid": False, "location_source": "NONE"},
    "gps_fix": {"gps_valid": True, "location_source": "GNSS", "latitude": 10.8000, "longitude": 106.7000, "gps_satellites": 9, "gps_hdop": 1.3, "gps_fix_age_ms": 500},
    "gps_lost": {"gps_valid": False, "location_source": "LAST_KNOWN"},
    "wifi_position": {"gps_valid": False, "location_source": "WIFI", "latitude": 10.8010,
                      "longitude": 106.7010, "location_accuracy_m": 120.0},
    "wet": {"water_detected": True, "water_adc": 250},
    "obstacle": {"distance_cm": 35.0, "motor_on": True},
    "sensor_null": {"distance_cm": None, "distance_down_cm": None, "water_detected": None, "water_adc": None},
    "lte_label": {"network_type": "LTE"},
}


class VirtualCane:
    """One MQTT client, bounded local pending-event journal and a single worker."""

    def __init__(self, device_id="cane-connect-sim-01", broker="127.0.0.1", port=1883,
                 interval=1.0, queue_path=None):
        if not __import__("re").fullmatch(r"[A-Za-z0-9_-]{1,64}", device_id):
            raise ValueError("invalid device ID")
        if broker not in ("127.0.0.1", "localhost", "::1"):
            raise ValueError("simulator only connects to a local broker")
        if not (0.2 <= interval <= 60) or not (1 <= port <= 65535):
            raise ValueError("invalid interval or port")
        self.device_id, self.broker, self.port, self.interval = device_id, broker, port, interval
        self.queue_path = Path(queue_path or Path(__file__).parent / ".state" / f"{device_id}-queue.json")
        self.lock = threading.RLock()
        self.pending = self._load_queue()
        self.processed_commands = set()
        self.stored_sos = set()
        self.log = []
        self.connected = False
        self.running = False
        self.stop_event = threading.Event()
        self.thread = None
        self.client = None
        self.boot_id = "sim-" + uuid.uuid4().hex[:12]
        self.seq = 0
        self.state = {
            "distance_cm": 120.0, "distance_down_cm": 20.0, "tilt_angle": 5.0,
            "water_detected": False, "water_adc": 50, "light_level": 1200,
            "led_on": False, "motor_on": False, "fall_warning": False,
            "fall_warning_remaining_ms": 0, "sos_active": False,
            "latitude": None, "longitude": None, "gps_valid": False,
            "gps_satellites": None, "gps_hdop": None, "gps_fix_age_ms": None,
            "location_source": "NONE", "location_timestamp": None,
            "location_accuracy_m": None, "network_type": "WIFI",
            "battery_voltage": None, "battery_percent": None, "voice_state": "UNAVAILABLE",
        }

    def _load_queue(self):
        if not self.queue_path.exists():
            return {}
        data = json.loads(self.queue_path.read_text(encoding="utf-8"))
        if not isinstance(data, dict) or len(data) > 100:
            raise ValueError("invalid simulator queue")
        return data

    def _save_queue(self):
        self.queue_path.parent.mkdir(parents=True, exist_ok=True)
        descriptor, temp_name = tempfile.mkstemp(dir=self.queue_path.parent, prefix="queue-", suffix=".tmp")
        try:
            with os.fdopen(descriptor, "w", encoding="utf-8") as file:
                json.dump(self.pending, file, ensure_ascii=False)
                file.flush()
                os.fsync(file.fileno())
            os.replace(temp_name, self.queue_path)
        finally:
            if os.path.exists(temp_name):
                os.unlink(temp_name)

    def _note(self, message):
        with self.lock:
            self.log.append(f"{utc_now()} {message}")
            self.log = self.log[-100:]

    def set_scenario(self, scenario):
        if scenario not in SCENARIOS:
            raise ValueError("unknown scenario")
        with self.lock:
            had_location = (self.state["latitude"] is not None and
                            self.state["longitude"] is not None and
                            self.state["location_timestamp"] is not None)
            self.state.update(SCENARIOS[scenario])
            if scenario == "gps_fix":
                self.state.update(location_timestamp=utc_now(), location_accuracy_m=None)
            elif scenario == "gps_lost":
                if not had_location:
                    self.state.update(latitude=None, longitude=None,
                                      location_source="NONE", location_timestamp=None)
                self.state.update(gps_satellites=None, gps_hdop=None, gps_fix_age_ms=None)
            elif scenario == "wifi_position":
                self.state.update(location_timestamp=utc_now(), gps_satellites=None,
                                  gps_hdop=None, gps_fix_age_ms=None)
            elif scenario == "normal":
                self.state.update(latitude=None, longitude=None, location_timestamp=None,
                                  gps_satellites=None, gps_hdop=None, gps_fix_age_ms=None,
                                  location_accuracy_m=None)
            self._note("scenario=" + scenario + " (SIMULATION)")

    def update(self, **changes):
        allowed = set(self.state) - {"location_timestamp"}
        if set(changes) - allowed:
            raise ValueError("unknown state field")
        with self.lock:
            self.state.update(changes)

    def snapshot(self):
        with self.lock:
            self.seq += 1
            if self.state["location_source"] == "GNSS" and self.state["gps_valid"]:
                self.state["location_timestamp"] = utc_now()
            return {"schema_version": 5, "device_id": self.device_id, "simulated": True,
                    "timestamp": utc_now(), "boot_id": self.boot_id, "seq": self.seq,
                    **self.state.copy()}

    def event(self, event_type):
        if event_type not in ("SOS", "CANCEL", "CANE_FALL_ALERT"):
            raise ValueError("unsupported event")
        with self.lock:
            if len(self.pending) >= 100:
                raise RuntimeError("test event queue full; SOS was not discarded")
            event_id = f"{self.device_id}-{uuid.uuid4().hex}"
            if event_type == "SOS":
                self.state["sos_active"] = True
            elif event_type == "CANCEL":
                self.state["sos_active"] = False
            payload = {"schema_version": 5, "device_id": self.device_id, "simulated": True,
                       "event_id": event_id, "type": event_type, "timestamp": utc_now(),
                       **{key: self.state[key] for key in ("latitude", "longitude", "gps_valid",
                                                           "location_source", "location_timestamp")}}
            self.pending[event_id] = payload
            self._save_queue()
            self._note(f"LOCAL {event_type} event_id={event_id}")
            return event_id

    def _on_connect(self, client, userdata, flags, reason_code, properties):
        if reason_code.is_failure:
            self._note(f"MQTT connect failed: {reason_code}")
            return
        self.connected = True
        prefix = f"smartcane/{self.device_id}"
        client.subscribe([(prefix + "/event-acks", 1), (prefix + "/commands", 1)])
        client.publish(prefix + "/status", "online", qos=1, retain=True)
        self._note("MQTT connected")

    def _on_disconnect(self, client, userdata, disconnect_flags, reason_code, properties):
        self.connected = False
        self._note("MQTT disconnected")

    def _on_message(self, client, userdata, message):
        try:
            data = json.loads(message.payload.decode("utf-8"))
            if not isinstance(data, dict) or data.get("device_id") != self.device_id:
                return
            if message.topic.endswith("/event-acks"):
                event_id = data.get("event_id")
                if data.get("status") == "STORED":
                    with self.lock:
                        if event_id in self.pending:
                            if self.pending[event_id].get("type") == "SOS":
                                self.stored_sos.add(event_id)
                            del self.pending[event_id]
                            self._save_queue()
                            self._note(f"SERVER STORED event_id={event_id}")
            elif message.topic.endswith("/commands"):
                command_id = data.get("command_id")
                if not isinstance(command_id, str) or len(command_id) > 120:
                    return
                with self.lock:
                    if command_id in self.processed_commands:
                        status = "APPLIED"
                    else:
                        status = "REJECTED"
                        if (data.get("type") == "CAREGIVER_ACK"
                                and isinstance(data.get("target_event_id"), str)
                                and data.get("target_event_id") in self.stored_sos
                                and isinstance(data.get("issued_at"), str)
                                and isinstance(data.get("expires_at"), str)):
                            issued = datetime.fromisoformat(data["issued_at"].replace("Z", "+00:00"))
                            expires = datetime.fromisoformat(data["expires_at"].replace("Z", "+00:00"))
                            now = datetime.now(timezone.utc)
                            if (issued.tzinfo is not None and expires.tzinfo is not None
                                    and issued <= now < expires and issued < expires):
                                self.processed_commands.add(command_id)
                                status = "APPLIED"
                                self._note(f"CAREGIVER_ACK command_id={command_id} voice=SIMULATED")
                ack = {"schema_version": 5, "device_id": self.device_id,
                       "command_id": command_id, "target_event_id": data.get("target_event_id"),
                       "status": status, "voice_status": "SIMULATED" if status == "APPLIED" else "UNAVAILABLE",
                       "timestamp": utc_now()}
                client.publish(f"smartcane/{self.device_id}/command-acks", json.dumps(ack), qos=1)
        except (ValueError, UnicodeDecodeError, OSError) as exc:
            self._note(f"invalid inbound MQTT: {type(exc).__name__}")

    def _work(self):
        next_send = time.monotonic()
        while not self.stop_event.wait(max(0, next_send - time.monotonic())):
            next_send = time.monotonic() + self.interval
            if not self.connected:
                continue
            prefix = f"smartcane/{self.device_id}"
            self.client.publish(prefix + "/telemetry", json.dumps(self.snapshot()), qos=0)
            with self.lock:
                events = list(self.pending.values())
            for event in events:
                self.client.publish(prefix + "/events", json.dumps(event), qos=1)

    def start(self):
        if self.running:
            return
        client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2,
                             client_id=f"{self.device_id}-{uuid.uuid4().hex[:8]}")
        client.will_set(f"smartcane/{self.device_id}/status", "offline", qos=1, retain=True)
        client.on_connect, client.on_disconnect, client.on_message = self._on_connect, self._on_disconnect, self._on_message
        self.client = client
        self.stop_event.clear()
        client.connect(self.broker, self.port, keepalive=30)
        client.loop_start()
        self.running = True
        self.thread = threading.Thread(target=self._work, name="virtual-cane", daemon=True)
        self.thread.start()

    def stop(self):
        if not self.running:
            return
        self.stop_event.set()
        self.thread.join(timeout=3)
        if self.connected:
            self.client.publish(f"smartcane/{self.device_id}/status", "offline", qos=1, retain=True).wait_for_publish(timeout=2)
        self.client.disconnect()
        self.client.loop_stop()
        self.running = False
        self.connected = False


def main():
    parser = argparse.ArgumentParser(description="Local TEST cane simulator; no SOS sent by default")
    parser.add_argument("--broker", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=1883)
    parser.add_argument("--device-id", default="cane-connect-sim-01")
    parser.add_argument("--interval", type=float, default=1.0)
    parser.add_argument("--scenario", choices=SCENARIOS, default="normal")
    parser.add_argument("--duration", type=float, default=60)
    parser.add_argument("--seed", type=int, default=1)
    args = parser.parse_args()
    cane = VirtualCane(args.device_id, args.broker, args.port, args.interval)
    cane.set_scenario(args.scenario)
    try:
        cane.start()
        time.sleep(args.duration)
    finally:
        cane.stop()
    print(f"SIMULATION complete: telemetry_seq={cane.seq}, pending={len(cane.pending)}, connected={cane.connected}")


if __name__ == "__main__":
    main()
