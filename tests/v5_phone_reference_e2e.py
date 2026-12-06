"""Exercise the REAL phone-reference API with synthetic coordinates on the isolated demo DB."""
import json
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

API = "http://127.0.0.1:8082"
REAL = "/api/devices/cane-connect-01/phone-reference"
SIM = "/api/devices/cane-connect-sim-01/phone-reference"


def request(path, method="GET", token=None, data=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None if data is None else json.dumps(data).encode("utf-8")
    req = urllib.request.Request(API + path, method=method, data=body, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=5) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, None


def main():
    credentials = json.loads(Path("tests/.state/auth-test.json").read_text(encoding="utf-8"))
    assert request(REAL)[0] == 401
    status, auth = request("/api/auth/login", "POST", data=credentials)
    assert status == 200 and auth["accessToken"]
    token = auth["accessToken"]
    try:
        # A previous interrupted run must not influence this test.
        assert request(REAL, "DELETE", token)[0] == 204
        assert request(REAL, token=token)[0] == 204
        payload = {"latitude": 0.0, "longitude": 0.0, "accuracy_m": 25.0,
                   "measured_at": datetime.now(timezone.utc).isoformat(),
                   "consent": False, "co_located": True}
        assert request(REAL, "PUT", token, payload)[0] == 400
        payload["consent"] = True
        status, saved = request(REAL, "PUT", token, payload)
        assert status == 200 and saved["source"] == "PHONE_LOCATION"
        assert saved["device_id"] == "cane-connect-01"
        assert request(REAL, token=token)[0] == 200
        assert request(SIM, token=token)[0] == 404
        print(json.dumps({"result": "PASS", "synthetic_position": True,
                          "anonymous": 401, "without_consent": 400, "sim_device": 404,
                          "real_put_get": 200, "revoke": 204}))
    finally:
        assert request(REAL, "DELETE", token)[0] == 204
        assert request(REAL, token=token)[0] == 204
        request("/api/auth/logout", "POST", token, {})


if __name__ == "__main__":
    main()
