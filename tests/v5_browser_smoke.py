"""Local 390px browser smoke test using Chrome DevTools Protocol.

Requires mobile/www served on 127.0.0.1:5500, test backend on 8082, and
ignored test credentials. Captures only synthetic test-device screens.
"""
import base64
import json
import os
import subprocess
import tempfile
import time
import urllib.request
from pathlib import Path

import websocket

ROOT = Path(__file__).resolve().parents[1]
CHROME = Path(r"C:\Program Files\Google\Chrome\Application\chrome.exe")


class CDP:
    def __init__(self, url, origin="http://localhost"):
        options = {"suppress_origin": True} if origin is None else {"origin": origin}
        self.ws = websocket.create_connection(url, timeout=5, **options)
        self.number = 0

    def call(self, method, params=None):
        self.number += 1
        number = self.number
        self.ws.send(json.dumps({"id": number, "method": method, "params": params or {}}))
        while True:
            message = json.loads(self.ws.recv())
            if message.get("id") == number:
                if "error" in message:
                    raise RuntimeError(message["error"])
                return message.get("result", {})

    def eval(self, expression):
        result = self.call("Runtime.evaluate", {"expression": expression,
                 "returnByValue": True, "awaitPromise": True})
        if "exceptionDetails" in result:
            raise RuntimeError(result["exceptionDetails"].get("text"))
        return result["result"].get("value")


def main():
    assert CHROME.is_file(), "Chrome not found"
    credentials = json.loads((ROOT / "tests/.state/auth-test.json").read_text(encoding="utf-8"))
    screenshot_dir = ROOT / "tests/.state"
    screenshot_dir.mkdir(parents=True, exist_ok=True)
    profile = Path(tempfile.mkdtemp(prefix="cdp-", dir=screenshot_dir))
    process = subprocess.Popen([str(CHROME), "--headless=new", "--disable-gpu",
        "--disable-software-rasterizer", "--disable-features=Vulkan,SkiaGraphite",
        "--remote-debugging-port=0", "--remote-allow-origins=*",
        f"--user-data-dir={profile}", "about:blank"], stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL)
    cdp = None
    try:
        deadline = time.time() + 10
        active = profile / "DevToolsActivePort"
        while not active.exists() and time.time() < deadline:
            time.sleep(0.1)
        assert active.exists(), "Chrome DevTools did not start"
        port = active.read_text(encoding="ascii").splitlines()[0]
        pages = json.load(urllib.request.urlopen(f"http://127.0.0.1:{port}/json/list", timeout=5))
        page = next(item for item in pages if item["type"] == "page")
        cdp = CDP(page["webSocketDebuggerUrl"])
        cdp.call("Page.enable")
        cdp.call("Emulation.setDeviceMetricsOverride", {"width": 390, "height": 844,
                 "deviceScaleFactor": 1, "mobile": True})
        cdp.call("Page.navigate", {"url": "http://127.0.0.1:5500/"})
        deadline = time.time() + 10
        while not cdp.eval("document.querySelector('#login-button') !== null") and time.time() < deadline:
            time.sleep(0.1)
        assert cdp.eval("document.querySelector('#login-button') !== null")
        cdp.eval("document.querySelector('#api-url').value='http://127.0.0.1:8082'")
        cdp.eval("document.querySelector('#login-name').value=" + json.dumps(credentials["login"]))
        cdp.eval("document.querySelector('#password').value=" + json.dumps(credentials["password"]))
        cdp.eval("document.querySelector('#login-button').click()")
        deadline = time.time() + 12
        while cdp.eval("document.querySelector('#shell').hidden") and time.time() < deadline:
            time.sleep(0.2)
        assert not cdp.eval("document.querySelector('#shell').hidden"), (
            "login failed: " + str(cdp.eval("document.querySelector('#login-error').textContent")))
        assert cdp.eval("document.querySelector('#sim-badge').hidden === false")
        deadline = time.time() + 8
        while cdp.eval("document.querySelector('#global-status').textContent.includes('Đang tải')") and time.time() < deadline:
            time.sleep(0.2)
        assert not cdp.eval("document.querySelector('#global-status').textContent.includes('Đang tải')")
        assert cdp.eval("document.documentElement.scrollWidth <= window.innerWidth")
        overview = cdp.call("Page.captureScreenshot", {"format": "png", "fromSurface": True})
        (screenshot_dir / "mobile-overview.png").write_bytes(base64.b64decode(overview["data"]))
        cdp.eval("document.querySelector('[data-screen=map-screen]').click()")
        deadline = time.time() + 8
        while cdp.eval("document.querySelector('#location-note').textContent.includes('Đang tải')") and time.time() < deadline:
            time.sleep(0.2)
        assert cdp.eval("document.documentElement.scrollWidth <= window.innerWidth")
        note = cdp.eval("document.querySelector('#location-note').textContent")
        assert note and "undefined" not in note.lower(), note
        map_image = cdp.call("Page.captureScreenshot", {"format": "png", "fromSurface": True})
        (screenshot_dir / "mobile-map.png").write_bytes(base64.b64decode(map_image["data"]))
        print(json.dumps({"result": "PASS", "viewport": "390x844", "login": True,
                          "simulator_badge": True, "horizontal_overflow": False,
                          "map_note": note}))
    finally:
        if cdp:
            cdp.ws.close()
        process.terminate()
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()


if __name__ == "__main__":
    main()
