"""Synthetic local MQTT → DB → HTTP caregiver ACK → command ACK check.

Run only with TEST_ACK_ENABLED=true, Telegram disabled, and an isolated test DB.
"""
import json
import time
import urllib.request
import urllib.error
from pathlib import Path
from simulator.virtual_cane import VirtualCane

API = "http://127.0.0.1:8082"
DEVICE = "cane-connect-sim-01"
TOKEN = None


def login(login_name):
    credentials = json.loads(Path("tests/.state/auth-test.json").read_text(encoding="utf-8"))
    password = credentials.get("viewer_password", credentials["password"]) if login_name == "local_test_viewer" else credentials["password"]
    body = json.dumps({"login": login_name, "password": password}).encode()
    request = urllib.request.Request(API + "/api/auth/login", data=body, method="POST",
                                     headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=3) as response:
        return json.load(response)["accessToken"]


def get(path):
    request = urllib.request.Request(API + path, headers={"Authorization": "Bearer " + TOKEN})
    with urllib.request.urlopen(request, timeout=3) as response:
        return json.load(response)


def post(path, token=None):
    request = urllib.request.Request(API + path, data=b"{}", method="POST",
                                     headers={"Content-Type": "application/json",
                                              "Authorization": "Bearer " + (token or TOKEN)})
    with urllib.request.urlopen(request, timeout=3) as response:
        return json.load(response)


def until(predicate, seconds=15):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        value = predicate()
        if value:
            return value
        time.sleep(0.2)
    raise AssertionError("timed out")


def main():
    global TOKEN
    TOKEN = login(json.loads(Path("tests/.state/auth-test.json").read_text(encoding="utf-8"))["login"])
    viewer_token = login("local_test_viewer")
    cane = VirtualCane()
    try:
        cane.start()
        until(lambda: cane.connected, 5)
        event_id = cane.event("SOS")
        original_payload = dict(cane.pending[event_id])
        until(lambda: event_id not in cane.pending)
        cane.client.publish(f"smartcane/{DEVICE}/events", json.dumps(original_payload), qos=1)
        time.sleep(0.5)
        matches = [row for row in get(f"/api/devices/{DEVICE}/incidents?limit=100")
                   if row["eventId"] == event_id]
        assert len(matches) == 1, "duplicate MQTT delivery created extra incident"
        path = f"/api/devices/{DEVICE}/incidents/{event_id}"
        detail = get(path)
        assert detail["server_stored_at"] and detail["caregiver_acknowledged_at"] is None
        try:
            post(path + "/acknowledgments", viewer_token)
            raise AssertionError("viewer was allowed to acknowledge SOS")
        except urllib.error.HTTPError as error:
            assert error.code == 403
        first = post(path + "/acknowledgments")
        second = post(path + "/acknowledgments")
        assert first["command_id"] == second["command_id"]
        command_path = f"/api/devices/{DEVICE}/commands/{first['command_id']}"
        final = until(lambda: (value if (value := get(command_path))["state"] == "APPLIED" else None))
        assert final["voice_status"] == "SIMULATED"
        detail = get(path)
        assert detail["caregiver_acknowledged_at"] and detail["command_state"] == "APPLIED"
        print(json.dumps({"result": "PASS", "event_id": event_id, "command_id": first["command_id"],
                          "server_stored": True, "duplicate_count": len(matches),
                          "viewer_ack_forbidden": True, "caregiver_ack": True, "device_ack": True,
                          "voice_status": "SIMULATED"}))
    finally:
        cane.stop()


if __name__ == "__main__":
    main()
