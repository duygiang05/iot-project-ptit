"""ACK the newest synthetic SOS from an already logged-in USB phone.

Run only with an isolated test backend and a simulator still running after
receiving STORED for the same event. Uses local WebView DevTools port 9223.
"""
import json
import time
import urllib.request

from tests.v5_browser_smoke import CDP


def main():
    pages = json.load(urllib.request.urlopen("http://127.0.0.1:9223/json/list", timeout=5))
    page = next(p for p in pages if p["type"] == "page" and p["url"].startswith("https://localhost"))
    cdp = CDP(page["webSocketDebuggerUrl"], origin=None)
    try:
        assert not cdp.eval("document.querySelector('#shell').hidden"), "Phone is not logged in"
        cdp.eval("document.querySelector('nav [data-screen=sos]').click()")
        deadline = time.monotonic() + 10
        while not cdp.eval("document.querySelector('#incident-list .incident button') !== null") and time.monotonic() < deadline:
            time.sleep(0.2)
        assert cdp.eval("document.querySelector('#incident-list .incident strong').textContent.startsWith('SOS')")
        cdp.eval("document.querySelector('#incident-list .incident button').click()")
        while not cdp.eval("document.querySelector('#incident-detail button') !== null") and time.monotonic() < deadline:
            time.sleep(0.2)
        assert cdp.eval("document.querySelector('#incident-detail button').textContent.includes('Xác nhận')")
        cdp.eval("document.querySelector('#incident-detail button').click()")
        deadline = time.monotonic() + 10
        while cdp.eval("document.querySelector('#incident-detail button') !== null") and time.monotonic() < deadline:
            time.sleep(0.2)
        assert cdp.eval("document.querySelector('#incident-detail').textContent.includes('Người thân đã xác nhận')")
        assert not cdp.eval("document.querySelector('#incident-detail button') !== null")
        print("phone_sos_ack=PASS")
    finally:
        cdp.ws.close()


if __name__ == "__main__":
    main()
