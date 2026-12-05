"""Emit one synthetic SOS through the local broker for the isolated phone demo.

Run only with the isolated test backend and fake notification provider.
"""
import argparse
import time

from simulator.virtual_cane import VirtualCane


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--hold-seconds", type=int, default=0)
    args = parser.parse_args()
    cane = VirtualCane()
    if cane.pending:
        raise RuntimeError("Simulator has pending events; inspect before demo")
    cane.start()
    try:
        time.sleep(1)
        event_id = cane.event("SOS")
        deadline = time.monotonic() + 10
        while event_id in cane.pending and time.monotonic() < deadline:
            time.sleep(0.2)
        assert event_id not in cane.pending, "Server STORED ACK missing"
        print("synthetic_sos_server_ack=PASS", flush=True)
        if args.hold_seconds:
            time.sleep(args.hold_seconds)
    finally:
        cane.stop()


if __name__ == "__main__":
    main()
