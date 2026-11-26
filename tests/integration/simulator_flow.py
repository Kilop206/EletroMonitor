"""Verify actual simulator output over MQTT against an observer in the disposable stack."""

import json
import os
import subprocess
import sys
from collections import Counter
from datetime import UTC, datetime, timedelta
from pathlib import Path
from queue import Empty
from tempfile import TemporaryDirectory

from mqtt_contract_checks import validate

ROOT = Path(__file__).resolve().parents[2]
CHANNELS = ("status", "telemetry", "heartbeat", "events")


def run(observer, credential, ca, port):
    for channel in CHANNELS[1:]:
        observer.subscribe(f"{credential['topicPrefix']}/{channel}")
    with TemporaryDirectory(prefix="eletromonitor-simulator-test-") as directory:
        directory = Path(directory)
        path = directory / "devices.json"
        path.write_text(json.dumps([credential]), encoding="utf-8")
        scenario = json.loads((ROOT / "simulator/scenarios/school.json").read_text(encoding="utf-8"))
        scenario["faults"] = {
            "duplicate": {"every": 25, "offset": 1},
            "delay": {"every": 25, "offset": 2, "duration": 3},
            "disconnect": {"every": 25, "offset": 3, "duration": 1},
            "sensor": {"every": 25, "offset": 4},
            "reboot": {"every": 25, "offset": 6},
        }
        scenario_path = directory / "scenario.json"
        scenario_path.write_text(json.dumps(scenario), encoding="utf-8")
        start = (datetime.now(UTC) - timedelta(seconds=40)).isoformat()
        process = subprocess.run(
            [sys.executable, "-m", "simulator", "--scenario", str(scenario_path), "--devices", "1",
             "--interval", "1", "--steps", "10", "--start", start,
             "--broker", "127.0.0.1", "--ca", str(ca.resolve()), "--port", str(port), "--credentials", str(path)],
            check=False, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=25,
            env={**os.environ, "PYTHONUTF8": "1"},
        )
        assert process.returncode == 0, process.stderr
    messages = {channel: [] for channel in CHANNELS}
    try:
        while True:
            record = observer.messages.get(timeout=0.5)
            assert record.qos == 1
            payload = validate(record.topic, record.payload)
            assert payload["simulated"] is True
            messages[record.topic.rsplit("/", 1)[1]].append(payload)
    except Empty:
        pass
    reasons = [item["reason"] for item in messages["status"]]
    assert reasons == [
        "CONNECTED", "CONNECTION_LOST", "CONNECTED", "SHUTDOWN", "CONNECTED", "SHUTDOWN",
    ], {channel: len(items) for channel, items in messages.items()} | {"reasons": reasons, "simulator": process.stderr}
    readings = messages["telemetry"]
    assert len(readings) == 11 and max(Counter(item["messageId"] for item in readings).values()) == 2
    assert [item["timestamp"] for item in readings] != sorted(item["timestamp"] for item in readings)
    assert [item["event"] for item in messages["events"]] == ["BOOT", "SENSOR_FAULT", "SENSOR_RECOVERED", "BOOT"]
    assert sum(item["uptimeSeconds"] == 0 for item in messages["heartbeat"]) == 2
    assert sum(item.get("energyTotalKwh") == 0 for item in readings) == 2
    print("Simulador MQTT publicou cenários com queda, retorno, duplicação, atraso, falha e reinicialização.")
    return readings
