"""Synthetic same-boot MQTT reorder check against the isolated test DB."""
import json
import secrets
import time
from datetime import datetime, timezone
import paho.mqtt.client as mqtt
from tests.v5_auth_e2e import DEVICE, login, request, CREDENTIALS


def main():
    token = login(CREDENTIALS["login"])["accessToken"]
    boot = "seqtest-" + secrets.token_hex(6)
    measured = datetime.now(timezone.utc).isoformat().replace("+00:00", "Z")
    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id="sequence-e2e-" + secrets.token_hex(4))
    client.connect("127.0.0.1", 1883, 10)
    client.loop_start()
    def publish(seq, latitude):
        payload = {"schema_version": 5, "device_id": DEVICE, "boot_id": boot, "seq": seq,
                   "simulated": True, "gps_valid": True, "location_source": "GNSS",
                   "latitude": latitude, "longitude": 106.7, "location_timestamp": measured}
        client.publish(f"smartcane/{DEVICE}/telemetry", json.dumps(payload), qos=1).wait_for_publish()
    try:
        publish(100, 10.81)
        deadline = time.time() + 5
        while time.time() < deadline:
            status, latest = request(f"/api/devices/{DEVICE}/telemetry/latest", token=token)
            if status == 200 and latest and latest.get("bootId") == boot:
                break
            time.sleep(0.1)
        assert latest["seq"] == 100 and latest["latitude"] == 10.81, latest
        publish(99, 10.9)
        publish(100, 10.9)
        time.sleep(0.5)
        status, latest = request(f"/api/devices/{DEVICE}/telemetry/latest", token=token)
        assert status == 200 and latest["seq"] == 100 and latest["latitude"] == 10.81, latest
        status, location = request(f"/api/devices/{DEVICE}/location/latest", token=token)
        assert status == 200 and location["latitude"] == 10.81, location
        print(json.dumps({"result": "PASS", "same_boot_reorder": True,
                          "duplicate": True, "location_not_regressed": True}))
    finally:
        client.loop_stop()
        client.disconnect()


if __name__ == "__main__":
    main()
