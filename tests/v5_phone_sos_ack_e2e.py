"""Observe a synthetic SOS and caregiver ACK through the connected Android WebView."""
import json
import time
import urllib.request
from pathlib import Path

from simulator.virtual_cane import VirtualCane
from tests.v5_browser_smoke import CDP

ROOT = Path(__file__).resolve().parents[1]


def until(predicate, seconds=15):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if predicate():
            return True
        time.sleep(0.25)
    return False


def main():
    creds = json.loads((ROOT / "tests/.state/auth-test.json").read_text(encoding="utf-8"))
    pages = json.load(urllib.request.urlopen("http://127.0.0.1:9223/json/list", timeout=5))
    page = next(item for item in pages if item["type"] == "page" and item["url"].startswith("https://localhost"))
    cdp = CDP(page["webSocketDebuggerUrl"], origin=None)
    cane = VirtualCane()
    try:
        if cdp.eval("document.querySelector('#shell').hidden"):
            cdp.eval("document.querySelector('#api-url').value='http://127.0.0.1:8082'")
            cdp.eval("document.querySelector('#login-name').value=" + json.dumps(creds["login"]))
            cdp.eval("document.querySelector('#password').value=" + json.dumps(creds["password"]))
            cdp.eval("document.querySelector('#login-button').click()")
        assert until(lambda: not cdp.eval("document.querySelector('#shell').hidden")), "Android login failed"
        cdp.eval("document.querySelector('#device-select').value='cane-connect-sim-01'; document.querySelector('#device-select').dispatchEvent(new Event('change'))")
        assert until(lambda: not cdp.eval("document.querySelector('#sim-badge').hidden"))
        cane.start()
        assert until(lambda: cane.connected, 5), "simulator did not connect"
        event_id = cane.event("SOS")
        assert until(lambda: event_id not in cane.pending), "STORED ACK missing"
        cdp.eval("document.querySelector('nav [data-screen=sos]').click()")

        def open_event():
            cdp.eval("document.querySelector('#incidents-load').click()")
            if not until(lambda: cdp.eval("document.querySelector('#incident-list .incident button') !== null"), 5):
                return False
            cdp.eval("document.querySelector('#incident-list .incident button').click()")
            return until(lambda: event_id in (cdp.eval("document.querySelector('#incident-detail').textContent") or ""), 5)

        assert open_event(), "new SOS was not shown in Android incident details"
        assert cdp.eval("document.querySelector('#incident-detail').textContent.includes('Máy chủ đã lưu')")
        assert cdp.eval("Array.from(document.querySelectorAll('#incident-detail button')).some(button => button.textContent.includes('Xác nhận'))")
        cdp.eval("Array.from(document.querySelectorAll('#incident-detail button')).find(button => button.textContent.includes('Xác nhận')).click()")
        def acknowledged():
            cdp.eval("document.querySelector('#incident-list .incident button').click()")
            time.sleep(0.2)
            return cdp.eval("document.querySelector('#incident-detail').textContent.includes('Đã ghi nhận lệnh')")
        assert until(acknowledged), json.dumps(
            cdp.eval("document.querySelector('#incident-detail').textContent"), ensure_ascii=True)
        print(json.dumps({"result": "PASS", "phone_sos_visible": True,
                          "phone_caregiver_ack": True, "device_command_ack": True,
                          "simulated": True}))
    finally:
        cane.stop()
        cdp.ws.close()


if __name__ == "__main__":
    main()
