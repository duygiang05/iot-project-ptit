"""Run secret-free local software checks and write observed JSON evidence.

Use --e2e only with the isolated test DB/backend/broker described in docs.
"""
import argparse
import json
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--e2e", action="store_true", help="Run local MQTT/API tests with test credentials")
    args = parser.parse_args()
    run_id = datetime.now(timezone.utc).strftime("software-%Y%m%dT%H%M%SZ")
    env = os.environ.copy()
    env["MAVEN_OPTS"] = f"-Duser.home={ROOT}"
    env["PLATFORMIO_CORE_DIR"] = str(ROOT / ".platformio-core")
    env["DEBUG"] = "false"
    checks = [
        ("JAVA", ["mvn", f"-Dmaven.repo.local={ROOT / '.m2' / 'repository'}", "-o", "test", "-q"], ROOT / "backend"),
        ("SIM_UNIT", [sys.executable, "-m", "unittest", "discover", "-s", "simulator/tests", "-v"], ROOT),
        ("WEB_SYNTAX", ["node", "--check", "frontend/app.js"], ROOT),
        ("MOBILE_CHECK", ["npm", "run", "check"], ROOT / "mobile"),
        ("MOBILE_BUILD", ["npm", "run", "build"], ROOT / "mobile"),
        ("FIRMWARE_V4", ["pio", "run", "-d", "firmware", "-e", "esp32dev", "-s"], ROOT),
        ("FIRMWARE_V5_MOCK", ["pio", "run", "-d", "firmware", "-e", "esp32dev_v5_mock", "-s"], ROOT),
        ("FIRMWARE_V5_REAL", ["pio", "run", "-d", "firmware", "-e", "esp32dev_v5_real", "-s"], ROOT),
        ("AUDIO_MANIFEST", [sys.executable, "firmware/tools/check_audio_manifest.py"], ROOT),
    ]
    native = [
        ("SAFETY_NATIVE", "SafetyModuleTest.cpp", ["firmware/src/SafetyModule.cpp"]),
        ("QUEUE_NATIVE", "OfflineEventQueueTest.cpp", ["firmware/src/OfflineEventQueue.cpp"]),
        ("COMMAND_NATIVE", "CommandGateTest.cpp", []),
        ("UTC_NATIVE", "UtcTimeTest.cpp", []),
        ("VOICE_NATIVE", "VoiceManagerTest.cpp", ["firmware/src/VoiceManager.cpp"]),
        ("NETWORK_NATIVE", "NetworkManagerTest.cpp", ["firmware/src/NetworkManager.cpp"]),
    ]
    for test_id, source, extras in native:
        binary = ROOT / "tests" / (test_id.lower() + ".exe")
        checks.append((test_id, ["g++", "-std=c++17", "-Ifirmware/include", "tests/" + source,
                                 *extras, "-o", str(binary)], ROOT))
        checks.append((test_id + "_RUN", [str(binary)], ROOT))
    if args.e2e:
        for name in ("v5_auth_e2e", "v5_local_e2e", "v5_push_token_e2e", "v5_sequence_e2e",
                     "v5_phone_reference_e2e"):
            checks.append((name.upper(), [sys.executable, "-m", "tests." + name], ROOT))
    results = []
    for test_id, command, cwd in checks:
        started = time.monotonic()
        try:
            executable = shutil.which(command[0]) or command[0]
            process = subprocess.run([executable, *command[1:]], cwd=cwd, env=env, capture_output=True,
                                     text=True, errors="replace", timeout=240)
            passed = process.returncode == 0
            reason = "" if passed else f"exit_code={process.returncode}"
        except (OSError, subprocess.TimeoutExpired) as error:
            passed = False
            reason = type(error).__name__
        elapsed_ms = round((time.monotonic() - started) * 1000)
        results.append({"test_id": test_id, "run_id": run_id,
                        "device_id": "cane-connect-sim-01" if "E2E" in test_id else None,
                        "is_simulated": True if "E2E" in test_id else None,
                        "scenario": "local software", "timestamp_utc": datetime.now(timezone.utc).isoformat(),
                        "expected": "exit_code=0", "actual": "exit_code=0" if passed else reason,
                        "pass": passed, "latency_ms": None, "duration_ms": elapsed_ms,
                        "error_note": reason})
        print(f"{test_id}: {'PASS' if passed else 'FAIL'} ({elapsed_ms} ms)", flush=True)
    output = ROOT / "tests" / "results" / (run_id + ".json")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(results, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Evidence: {output.relative_to(ROOT)}")
    return 0 if all(row["pass"] for row in results) else 1


if __name__ == "__main__":
    raise SystemExit(main())
