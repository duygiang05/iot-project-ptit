"""Loopback-only authenticated MQTT5 ACL check with ignored test credentials."""
import json
import threading
import time
from pathlib import Path

import paho.mqtt.client as mqtt

CREDS = json.loads(Path("tests/.state/mqtt-demo/test-credentials.json").read_text(encoding="utf-8-sig"))
HOST, PORT = "127.0.0.1", 1884


def connected(user=None):
    ready = threading.Event()
    result = {}
    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, protocol=mqtt.MQTTv5)
    if user:
        client.username_pw_set(user, CREDS[user])

    def on_connect(_client, _userdata, _flags, reason_code, _properties):
        result["code"] = int(reason_code.value)
        ready.set()

    client.on_connect = on_connect
    client.connect(HOST, PORT, keepalive=10)
    client.loop_start()
    assert ready.wait(5), "MQTT CONNECT timed out"
    return client, result["code"]


def suback(client, topic):
    done = threading.Event()
    reasons = []

    def on_subscribe(_client, _userdata, _mid, reason_codes, _properties):
        reasons.extend(int(code.value) for code in reason_codes)
        done.set()

    client.on_subscribe = on_subscribe
    result, _ = client.subscribe(topic, qos=1)
    assert result == mqtt.MQTT_ERR_SUCCESS and done.wait(5), "SUBACK timed out"
    return reasons


def puback(client, topic):
    done = threading.Event()
    reasons = []

    def on_publish(_client, _userdata, _mid, reason_code, _properties):
        reasons.append(int(reason_code.value))
        done.set()

    client.on_publish = on_publish
    message = client.publish(topic, payload="acl-test", qos=1)
    assert message.rc == mqtt.MQTT_ERR_SUCCESS and done.wait(5), "PUBACK timed out"
    return reasons


def main():
    clients = []
    try:
        anonymous, code = connected()
        clients.append(anonymous)
        assert code in (134, 135), f"anonymous CONNECT returned {code}"
        cane, code = connected("cane-connect-01")
        clients.append(cane)
        assert code == 0
        backend, code = connected("backend")
        clients.append(backend)
        assert code == 0
        messages = []
        received = threading.Event()

        def on_message(_client, _userdata, message):
            messages.append(message.topic)
            received.set()

        cane.on_message = on_message
        assert suback(cane, "smartcane/cane-connect-01/commands") == [1]
        # Mosquitto can return a successful SUBACK yet filter each delivery.
        assert suback(cane, "smartcane/cane-connect-sim-01/commands") in ([1], [135])
        assert suback(backend, "smartcane/+/events") == [1]
        assert puback(backend, "smartcane/cane-connect-01/commands") == [0]
        assert received.wait(5) and "smartcane/cane-connect-01/commands" in messages
        received.clear()
        assert puback(backend, "smartcane/cane-connect-sim-01/commands") == [0]
        time.sleep(0.5)
        assert "smartcane/cane-connect-sim-01/commands" not in messages
        own_publish = puback(cane, "smartcane/cane-connect-01/telemetry")
        other_publish = puback(cane, "smartcane/cane-connect-sim-01/telemetry")
        backend_publish = puback(backend, "smartcane/cane-connect-01/telemetry")
        assert own_publish in ([0], [16]), own_publish  # 16 = no matching subscribers
        assert other_publish == [135], other_publish
        assert backend_publish == [135], backend_publish
        print(json.dumps({"result": "PASS", "anonymous_rejected": True,
                          "own_topic": True, "other_device_rejected": True,
                          "backend_read_only_telemetry": True}))
    finally:
        for client in clients:
            client.disconnect()
            client.loop_stop()


if __name__ == "__main__":
    main()
