"""Local-only bearer auth and device ACL checks; reads ignored test credentials."""
import json
import urllib.error
import urllib.request
from pathlib import Path

API = "http://127.0.0.1:8082"
CREDENTIALS = json.loads(Path("tests/.state/auth-test.json").read_text(encoding="utf-8"))
DEVICE = "cane-connect-sim-01"


def request(path, method="GET", token=None, data=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    body = None if data is None else json.dumps(data).encode()
    req = urllib.request.Request(API + path, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=5) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, None


def login(user):
    password = CREDENTIALS.get("viewer_password", CREDENTIALS["password"]) if user == "local_test_viewer" else CREDENTIALS["password"]
    status, body = request("/api/auth/login", "POST", data={"login": user, "password": password})
    assert status == 200 and body["accessToken"] and body["refreshToken"]
    return body


def main():
    assert request(f"/api/devices/{DEVICE}/status")[0] == 401
    assert request(f"/api/devices/{DEVICE}/stream")[0] == 401
    owner = login(CREDENTIALS["login"])
    viewer = login("local_test_viewer")
    assert request(f"/api/devices/{DEVICE}/status", token=owner["accessToken"])[0] == 200
    assert request("/api/devices/unknown-device/status", token=owner["accessToken"])[0] == 404
    assert request(f"/api/devices/{DEVICE}/status", token=viewer["accessToken"])[0] == 200
    stream_request = urllib.request.Request(
        API + f"/api/devices/{DEVICE}/stream",
        headers={"Authorization": "Bearer " + owner["accessToken"], "Accept": "text/event-stream"})
    with urllib.request.urlopen(stream_request, timeout=5) as stream:
        assert stream.status == 200 and b"event:connected" in stream.read(120)
    def preflight(origin):
        req = urllib.request.Request(API + f"/api/devices/{DEVICE}/status", method="OPTIONS",
            headers={"Origin": origin, "Access-Control-Request-Method": "GET"})
        try:
            with urllib.request.urlopen(req, timeout=5) as response:
                return response.status, response.headers.get("Access-Control-Allow-Origin")
        except urllib.error.HTTPError as error:
            return error.code, error.headers.get("Access-Control-Allow-Origin")
    assert preflight("http://127.0.0.1:5500") == (200, "http://127.0.0.1:5500")
    assert preflight("https://untrusted.example")[1] is None
    assert request(f"/api/devices/{DEVICE}/geofence", "PUT", viewer["accessToken"],
                   {"centerLat": 10.8, "centerLon": 106.7, "radiusM": 100, "enabled": False, "version": 1})[0] == 403
    status, rotated = request("/api/auth/refresh", "POST", data={"refreshToken": owner["refreshToken"]})
    assert status == 200 and rotated["accessToken"] != owner["accessToken"]
    assert request(f"/api/devices/{DEVICE}/status", token=owner["accessToken"])[0] == 401
    assert request("/api/auth/logout", "POST", rotated["accessToken"], {})[0] == 200
    assert request(f"/api/devices/{DEVICE}/status", token=rotated["accessToken"])[0] == 401
    print(json.dumps({"result": "PASS", "unauthenticated": 401, "cross_device": 404,
                      "viewer_write": 403, "sse_auth": True, "cors": True,
                      "refresh_rotation": True, "logout_revokes": True}))


if __name__ == "__main__":
    main()
