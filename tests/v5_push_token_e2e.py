"""Fake-only local push token registration/rotation/revocation. No FCM call."""
import json
import secrets
from tests.v5_auth_e2e import login, request, DEVICE, CREDENTIALS


def main():
    owner = login(CREDENTIALS["login"])["accessToken"]
    viewer = login("local_test_viewer")["accessToken"]
    installation = "test-install-" + secrets.token_hex(8)
    path = f"/api/me/installations/{installation}/push-token"
    first = "fake-test-token-" + secrets.token_urlsafe(28)
    second = "fake-test-token-" + secrets.token_urlsafe(28)
    assert request(path, "PUT", owner, {"token": first})[0] == 200
    assert request(path, "PUT", owner, {"token": second})[0] == 200
    assert request(path, "DELETE", viewer)[0] == 404
    assert request(path, "DELETE", owner)[0] == 200
    assert request(path, "PUT", owner, {"token": second})[0] == 200
    assert request("/api/auth/logout", "POST", owner, {})[0] == 200
    assert request(path, "PUT", owner, {"token": second})[0] == 401
    owner_again = login(CREDENTIALS["login"])["accessToken"]
    status, installations = request("/api/me/installations", token=owner_again)
    assert status == 200
    assert next(row for row in installations if row["installationId"] == installation)["enabled"] is False
    print(json.dumps({"result": "PASS", "registration": True, "rotation": True,
                      "cross_user_delete": 404, "logout_revokes_access": True,
                      "logout_revokes_installation": True,
                      "provider": "FAKE"}))


if __name__ == "__main__":
    main()
