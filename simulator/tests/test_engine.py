import json
import subprocess
import sys
from dataclasses import replace
from datetime import datetime
from pathlib import Path

import pytest

from simulator.engine import Device
from simulator.scenario import Fault, load_scenario

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "packages" / "mqtt-contracts"))
from validate import validate

ORGANIZATION = "369e6cdc-3e14-4d20-8d66-c1a752907dc7"
MONDAY = "2026-11-23T10:00:00+00:00"


def model(scenario=None, start=MONDAY, seed=17, device_id="SIM-001", interval=5):
    return Device(scenario or load_scenario("school"), ORGANIZATION, device_id, 0, seed,
                  datetime.fromisoformat(start), interval)


def payloads(frame, channel, device_id="SIM-001"):
    topic = f"eletromonitor/v1/{ORGANIZATION}/{device_id}/{channel}"
    return [validate(topic, item.payload) for item in frame.emissions if item.channel == channel]


@pytest.mark.parametrize("preset", ["school", "laboratory", "industrial"])
def test_presets_validate_all_generated_channels(preset):
    scenario = load_scenario(preset)
    for index in range(len(scenario.equipment)):
        device = Device(scenario, ORGANIZATION, "SIM-001", index, 2, datetime.fromisoformat(MONDAY), 5)
        for step in range(150):
            frame = device.tick(step)
            for channel in ("telemetry", "heartbeat", "events"):
                for payload in payloads(frame, channel):
                    assert payload["simulated"] is True


def test_school_patterns_standby_breaks_weekend_and_forgotten():
    original = load_scenario("school")
    computer = replace(original.equipment[3], forgotten=1)
    scenario = replace(original, equipment=(computer,))
    for when, active in (
        ("2026-11-23T12:00:00+00:00", True),  # Monday, 09:00 in São Paulo
        ("2026-11-23T12:45:00+00:00", False),
        ("2026-11-23T22:00:00+00:00", True),
        ("2026-11-29T12:00:00+00:00", False),
    ):
        payload = payloads(model(scenario, when).tick(0), "telemetry")[0]
        if active:
            assert payload["activePower"] > computer.standby
        else:
            assert payload["activePower"] == computer.standby


def test_energy_integration_and_counter_reset():
    scenario = replace(load_scenario("school"), faults=(Fault("reboot", 9, 2, 1),))
    device = model(scenario, interval=60)
    initial = payloads(device.tick(0), "telemetry")[0]
    reading = payloads(device.tick(1), "telemetry")[0]
    assert initial["energyTotalKwh"] == 0
    assert reading["apparentPower"] == pytest.approx(reading["voltage"] * reading["current"], abs=0.002)
    assert reading["activePower"] == pytest.approx(reading["apparentPower"] * reading["powerFactor"], abs=0.002)
    assert reading["energyTotalKwh"] == pytest.approx(
        (initial["activePower"] + reading["activePower"]) / 2 * 60 / 3_600_000, abs=0.00000002)
    reboot = device.tick(2)
    assert reboot.reboot
    assert payloads(reboot, "telemetry")[0]["energyTotalKwh"] == 0
    assert payloads(reboot, "heartbeat")[0]["uptimeSeconds"] == 0


def test_anomalies_preserve_duplicate_ids_and_original_timestamp():
    scenario = replace(load_scenario("school"), faults=(
        Fault("duplicate", 19, 1, 1), Fault("delay", 19, 2, 2), Fault("disconnect", 19, 2, 2),
        Fault("sensor", 19, 3, 1), Fault("spike", 19, 5, 1)))
    device = model(scenario)
    frames = [device.tick(step) for step in range(6)]
    samples = payloads(frames[1], "telemetry")
    assert len(samples) == 2 and samples[0] == samples[1]
    assert not payloads(frames[2], "telemetry")
    assert frames[2].offline and frames[3].offline and not frames[4].offline
    assert "activePower" not in payloads(frames[3], "telemetry")[0]
    assert payloads(frames[3], "events")[0]["event"] == "SENSOR_FAULT"
    assert payloads(frames[4], "events")[0]["event"] == "SENSOR_RECOVERED"
    current, delayed = payloads(frames[4], "telemetry")
    assert delayed["timestamp"] == "2026-11-23T10:00:10Z" < current["timestamp"]
    assert payloads(frames[5], "telemetry")[0]["activePower"] > scenario.equipment[0].watts * 1.5


def test_dry_run_is_reproducible_without_a_broker():
    invocation = [sys.executable, "-m", "simulator", "--dry-run", "--steps", "8", "--devices", "2"]
    first = subprocess.check_output(invocation)
    assert first == subprocess.check_output(invocation)
    assert first != subprocess.check_output(invocation + ["--seed", "2"])
    for line in first.splitlines():
        record = json.loads(line)
        assert validate(record["topic"], json.dumps(record["payload"]).encode())["simulated"] is True


def test_invalid_scenario_files_are_rejected(tmp_path):
    source = Path(__file__).resolve().parents[1] / "scenarios" / "school.json"
    scenario = json.loads(source.read_text(encoding="utf-8"))
    for field, invalid in (
        ("hours", ["18:00", "07:00"]), ("hours", ["19:00", "20:00"]),
        ("weekdays", [False]), ("voltage", float("nan")), ("faults", {"unknown": {}}),
    ):
        destination = tmp_path / "bad.json"
        destination.write_text(json.dumps({**scenario, field: invalid}), encoding="utf-8")
        with pytest.raises(ValueError):
            load_scenario(str(destination))
