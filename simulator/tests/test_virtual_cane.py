import tempfile
import unittest
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import Mock

from simulator.virtual_cane import VirtualCane


class VirtualCaneTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.cane = VirtualCane(queue_path=Path(self.temp.name) / "queue.json")

    def tearDown(self):
        self.temp.cleanup()

    def test_sos_is_persisted_and_reloaded_with_same_id(self):
        event_id = self.cane.event("SOS")
        restarted = VirtualCane(queue_path=self.cane.queue_path)
        self.assertIn(event_id, restarted.pending)
        self.assertTrue(restarted.pending[event_id]["simulated"])

    def test_stored_ack_clears_only_matching_event(self):
        event_id = self.cane.event("SOS")
        message = Mock(topic=f"smartcane/{self.cane.device_id}/event-acks")
        message.payload = b'{"device_id":"wrong","event_id":"%s","status":"STORED"}' % event_id.encode()
        self.cane._on_message(Mock(), None, message)
        self.assertIn(event_id, self.cane.pending)
        message.payload = b'{"device_id":"cane-connect-sim-01","event_id":"%s","status":"STORED"}' % event_id.encode()
        self.cane._on_message(Mock(), None, message)
        self.assertNotIn(event_id, self.cane.pending)

    def test_no_location_is_not_fake_gps(self):
        row = self.cane.snapshot()
        self.assertIsNone(row["latitude"])
        self.assertEqual("NONE", row["location_source"])
        self.cane.set_scenario("gps_fix")
        self.assertTrue(self.cane.snapshot()["gps_valid"])

    def test_gps_lost_requires_prior_fix_and_preserves_measurement_time(self):
        self.cane.set_scenario("gps_lost")
        self.assertEqual("NONE", self.cane.snapshot()["location_source"])
        self.cane.set_scenario("gps_fix")
        fixed = self.cane.snapshot()
        self.cane.set_scenario("gps_lost")
        lost = self.cane.snapshot()
        self.assertEqual("LAST_KNOWN", lost["location_source"])
        self.assertEqual(fixed["location_timestamp"], lost["location_timestamp"])
        self.assertEqual(fixed["latitude"], lost["latitude"])

    def test_wifi_position_is_labeled_synthetic_with_accuracy(self):
        self.cane.set_scenario("wifi_position")
        row = self.cane.snapshot()
        self.assertEqual("WIFI", row["location_source"])
        self.assertFalse(row["gps_valid"])
        self.assertEqual(120.0, row["location_accuracy_m"])
        self.assertTrue(row["simulated"])

    def test_command_needs_stored_sos_and_valid_time(self):
        client = Mock()
        event_id = self.cane.event("SOS")
        now = datetime.now(timezone.utc)
        command = {"device_id": self.cane.device_id, "command_id": "cmd-1",
                   "target_event_id": event_id, "type": "CAREGIVER_ACK",
                   "issued_at": (now - timedelta(seconds=1)).isoformat(),
                   "expires_at": (now + timedelta(minutes=1)).isoformat()}
        message = Mock(topic=f"smartcane/{self.cane.device_id}/commands",
                       payload=json.dumps(command).encode())
        self.cane._on_message(client, None, message)
        self.assertEqual("REJECTED", json.loads(client.publish.call_args.args[1])["status"])
        ack = Mock(topic=f"smartcane/{self.cane.device_id}/event-acks",
                   payload=json.dumps({"device_id": self.cane.device_id,
                                       "event_id": event_id, "status": "STORED"}).encode())
        self.cane._on_message(client, None, ack)
        self.cane._on_message(client, None, message)
        self.assertEqual("APPLIED", json.loads(client.publish.call_args.args[1])["status"])
        self.cane._on_message(client, None, message)
        self.assertEqual(1, len(self.cane.processed_commands))
        expired = dict(command, command_id="cmd-2",
                       expires_at=(now - timedelta(seconds=1)).isoformat())
        message.payload = json.dumps(expired).encode()
        self.cane._on_message(client, None, message)
        result = json.loads(client.publish.call_args.args[1])
        self.assertEqual("REJECTED", result["status"])
        self.assertEqual("UNAVAILABLE", result["voice_status"])


if __name__ == "__main__":
    unittest.main()
