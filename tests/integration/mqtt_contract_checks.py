"""Verify the offline MQTT schema and topic contracts."""

import json
from pathlib import Path
import sys
import unittest

CONTRACTS = Path(__file__).resolve().parents[2] / "packages" / "mqtt-contracts"
sys.path.insert(0, str(CONTRACTS))
from validate import validate  # noqa: E402

FIXTURES = json.loads((CONTRACTS / "examples" / "messages.v1.json").read_text(encoding="utf-8"))
PREFIX = "eletromonitor/v1/0192f132-72b8-7000-8000-000000000000/ESP32-001/"


def encode(data):
    return json.dumps(data).encode()


class ContractChecks(unittest.TestCase):
    def test_all_five_messages_validate(self):
        for channel, message in FIXTURES.items():
            with self.subTest(channel=channel):
                self.assertEqual(validate(PREFIX + channel, encode(message)), message)

    def test_estimated_telemetry_requires_explicit_assumptions(self):
        common = {key: FIXTURES["telemetry"][key] for key in ("schemaVersion", "messageId", "deviceId", "timestamp", "simulated")}
        measured_current = {**common, "measurementMode": "MEASURED", "current": 0.15}
        self.assertNotIn("activePower", validate(PREFIX + "telemetry", encode(measured_current)))
        estimated = {**measured_current, "measurementMode": "ESTIMATED"}
        with self.assertRaises(ValueError):
            validate(PREFIX + "telemetry", encode(estimated))
        estimated["assumptions"] = {"nominalVoltage": 127, "assumedPowerFactor": 0.91}
        self.assertEqual(validate(PREFIX + "telemetry", encode(estimated)), estimated)

    def test_bad_envelope_and_values_are_rejected(self):
        cases = [
            {"schemaVersion": 2}, {"deviceId": "OTHER"}, {"messageId": "not-a-uuid"}, {"timestamp": "2026-01-01T08:00:00"},
            {"timestamp": "2026-02-31T12:00:00Z"}, {"voltage": -1}, {"voltage": float("inf")}, {"extra": 1}, {"simulated": 1},
        ]
        for change in cases:
            with self.subTest(change=change), self.assertRaises(ValueError):
                validate(PREFIX + "telemetry", encode({**FIXTURES["telemetry"], **change}))
        valid = encode(FIXTURES["telemetry"])
        for wrong in (PREFIX.replace("/v1/", "/v2/") + "telemetry", PREFIX + "#", PREFIX.lower() + "telemetry"):
            with self.assertRaises(ValueError):
                validate(wrong, valid)
        with self.assertRaises(ValueError):
            validate(PREFIX + "telemetry", valid[:-1] + b',"voltage":45}')
        with self.assertRaises(ValueError):
            validate(PREFIX + "telemetry", valid[:-1] + b',"reactivePower":1e9999}')
        with self.assertRaises(ValueError):
            validate(PREFIX + "telemetry", valid + (b" " * 16384))

    def test_status_and_config_constraints(self):
        with self.assertRaises(ValueError):
            validate(PREFIX + "status", encode({**FIXTURES["status"], "reason": "CONNECTION_LOST"}))
        with self.assertRaises(ValueError):
            validate(PREFIX + "config", encode({**FIXTURES["config"], "samplingIntervalSeconds": 0}))


if __name__ == "__main__":
    unittest.main()
