"""Exercise the local Streamlit simulator UI with Chrome DevTools Protocol.

Start `python -m streamlit run simulator/app.py --server.headless true
--server.address 127.0.0.1 --server.port 18501` and the local test broker first.
Only synthetic simulator telemetry is emitted; this script never presses SOS.
"""
import json
import subprocess
import tempfile
import time
import urllib.request
from pathlib import Path

from tests.v5_browser_smoke import CDP, CHROME, ROOT


def wait_for(cdp, expression, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if cdp.eval(expression):
                return
        except RuntimeError:
            pass  # The document may still be navigating.
        time.sleep(0.25)
    raise AssertionError(f"UI condition timed out: {expression}")


def click_button(cdp, label):
    script = """(() => {
      const button = [...document.querySelectorAll('button')]
        .find(node => node.innerText.trim() === LABEL);
      if (!button || button.disabled) return false;
      button.click(); return true;
    })()""".replace("LABEL", json.dumps(label))
    assert cdp.eval(script), f"button unavailable: {label}"


def main():
    assert CHROME.is_file(), "Chrome not found"
    with urllib.request.urlopen("http://127.0.0.1:18501/_stcore/health", timeout=5) as reply:
        assert reply.status == 200
    profile = Path(tempfile.mkdtemp(prefix="sim-ui-cdp-", dir=ROOT / "tests/.state"))
    process = subprocess.Popen([str(CHROME), "--headless=new", "--disable-gpu",
        "--remote-debugging-port=0", "--remote-allow-origins=*",
        f"--user-data-dir={profile}", "about:blank"], stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL)
    cdp = None
    try:
        active = profile / "DevToolsActivePort"
        deadline = time.monotonic() + 12
        while not active.exists() and time.monotonic() < deadline:
            time.sleep(0.1)
        assert active.exists(), "Chrome did not start"
        port = active.read_text(encoding="ascii").splitlines()[0]
        pages = json.load(urllib.request.urlopen(f"http://127.0.0.1:{port}/json/list", timeout=5))
        page = next(item for item in pages if item["type"] == "page")
        cdp = CDP(page["webSocketDebuggerUrl"])
        cdp.call("Page.enable")
        cdp.call("Page.navigate", {"url": "http://127.0.0.1:18501"})
        wait_for(cdp, "document.body.innerText.includes('Smart Cane Connect Pro')")
        wait_for(cdp, "document.body.innerText.includes('TEST SOS')")
        assert "SIMULATOR" in cdp.eval("document.body.innerText")
        click_button(cdp, "Start")
        wait_for(cdp, "document.body.innerText.includes('MQTT: connected')")
        click_button(cdp, "Stop")
        wait_for(cdp, "document.body.innerText.includes('MQTT: offline')")
        print(json.dumps({"result": "PASS", "title": True, "controls": True,
                          "mqtt_start_stop": True, "sos_triggered": False}))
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
