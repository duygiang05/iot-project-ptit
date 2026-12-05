"""Local Android phone login smoke via an ADB-forwarded debug WebView.

Run only with an isolated test backend, ignored test credentials and an authorized
USB phone. Forwards WebView DevTools to localhost:9223 before running this file.
"""
import base64
import json
import time
import urllib.request
from pathlib import Path

from tests.v5_browser_smoke import CDP, ROOT


def main():
    credentials = json.loads((ROOT / "tests/.state/auth-test.json").read_text(encoding="utf-8"))
    pages = json.load(urllib.request.urlopen("http://127.0.0.1:9223/json/list", timeout=5))
    page = next(p for p in pages if p["type"] == "page" and p["url"].startswith("https://localhost"))
    cdp = CDP(page["webSocketDebuggerUrl"], origin=None)
    try:
        cdp.call("Page.enable")
        assert cdp.eval("document.querySelector('#login-button') !== null")
        if cdp.eval("document.querySelector('#shell').hidden"):
            cdp.eval("document.querySelector('#api-url').value='http://127.0.0.1:8082'")
            cdp.eval("document.querySelector('#login-name').value=" + json.dumps(credentials["login"]))
            cdp.eval("document.querySelector('#password').value=" + json.dumps(credentials["password"]))
            cdp.eval("document.querySelector('#login-button').click()")
        deadline = time.monotonic() + 20
        while cdp.eval("document.querySelector('#shell').hidden") and time.monotonic() < deadline:
            time.sleep(0.25)
        error = cdp.eval("document.querySelector('#login-error').textContent")
        assert not cdp.eval("document.querySelector('#shell').hidden"), f"phone login failed: {error}"
        assert cdp.eval("document.querySelector('#sim-badge').hidden === false")
        while cdp.eval("document.querySelector('#global-status').textContent.includes('Đang tải')") and time.monotonic() < deadline:
            time.sleep(0.25)
        assert cdp.eval("document.querySelector('#global-status').textContent") != "Đang tải…"
        screenshot = cdp.call("Page.captureScreenshot", {"format": "png", "fromSurface": True})
        (ROOT / "tests/.state/phone-overview.png").write_bytes(base64.b64decode(screenshot["data"]))
        results = {}
        for screen, marker in (("map-screen", "location-note"), ("history", "history-state"),
                               ("sos", "incident-list"), ("geofence", "fence-state"),
                               ("settings", "account")):
            cdp.eval("document.querySelector('nav [data-screen=" + json.dumps(screen) + "]').click()")
            assert cdp.eval("document.querySelector('#" + screen + "').hidden === false")
            deadline = time.monotonic() + 12
            while cdp.eval("document.querySelector('#" + marker + "').textContent.includes('Đang tải')") and time.monotonic() < deadline:
                time.sleep(0.25)
            results[screen] = bool(cdp.eval("document.querySelector('#" + marker + "').textContent.trim()"))
            if screen in ("map-screen", "sos"):
                screenshot = cdp.call("Page.captureScreenshot", {"format": "png", "fromSurface": True})
                (ROOT / f"tests/.state/phone-{screen}.png").write_bytes(base64.b64decode(screenshot["data"]))
        assert all(results.values()), results
        cdp.eval("document.querySelector('nav [data-screen=overview]').click()")
        print(json.dumps({"result": "PASS", "phone_webview_login": True,
                          "simulator_badge": True, "screens": results, "screenshots_saved": True}))
    finally:
        cdp.ws.close()


if __name__ == "__main__":
    main()
