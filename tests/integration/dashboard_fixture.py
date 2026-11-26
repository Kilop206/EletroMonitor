"""Publish data for browser tests in a disposable demonstration stack."""

import argparse
import json
import os
from datetime import UTC, datetime, time, timedelta
from pathlib import Path
from urllib.parse import urlencode
from uuid import uuid4
from zoneinfo import ZoneInfo

from identity_flow import Browser
from mqtt_contract_checks import encode
from mqtt_flow import device_client
from telemetry_flow import await_value, timestamp


def run(origin, tls, port, destination):
    browser = Browser(origin)
    browser.login(os.environ["AUTH_BOOTSTRAP_EMAIL"], os.environ["AUTH_BOOTSTRAP_PASSWORD"])
    zone = ZoneInfo("America/Sao_Paulo")
    organization = browser.organization("POST", "", 201, {"name": "Painel de teste " + uuid4().hex, "timezone": zone.key})
    path = "/" + organization["id"]
    installations = path + "/installations"
    parent = None
    hierarchy = (("UNIT", "Escola do painel"), ("BUILDING", "Prédio principal"),
                 ("SPACE", "Laboratório do painel"), ("EQUIPMENT", "Computador do painel"))
    for kind, name in hierarchy:
        details = {"name": name, **({"unitKind": "SCHOOL"} if kind == "UNIT" else {})}
        parent = browser.organization("POST", installations, 201, {"type": kind, "parentId": parent, "details": details})["node"]["id"]
    device_path = path + "/devices"
    mqtt_id = "ESP32-DASHBOARD"
    device = browser.organization("POST", device_path, 201, {"deviceId": mqtt_id, "name": "Medidor principal", "installationId": parent})
    endpoint = device_path + "/" + device["id"]
    credential = browser.organization("POST", endpoint + "/credentials", 200, {"version": device["version"]})
    today = datetime.now(zone).date()
    day = today - timedelta(days=1)
    start = datetime.combine(day, time(12), zone).astimezone(UTC)

    def envelope(instant):
        return {"schemaVersion": 1, "messageId": str(uuid4()), "deviceId": mqtt_id, "timestamp": timestamp(instant), "simulated": True}

    prior = start - timedelta(days=1)
    minute = timedelta(seconds=60)
    with device_client(port, tls / "ca.crt", credential) as source:
        assert not source.connected.get(timeout=8).is_failure
        for instant, counter in ((prior, 5.12), (prior + minute, 5.20), (start, 6.20), (start + minute, 6.35)):
            reading = {**envelope(instant), "measurementMode": "MEASURED", "voltage": 220, "current": 5,
                       "powerFactor": 0.9, "activePower": 990, "energyTotalKwh": counter}
            source.publish(credential["topicPrefix"] + "/telemetry", encode(reading))
        source.publish(credential["topicPrefix"] + "/heartbeat", encode({**envelope(datetime.now(UTC)), "uptimeSeconds": 15}))
        query = urlencode({"from": timestamp(start - timedelta(days=2)), "to": timestamp(datetime.now(UTC) + timedelta(minutes=1))})
        await_value(lambda: browser.organization("GET", endpoint + "/telemetry?" + query, 200), lambda page: len(page["items"]) == 4)
    destination.write_text(json.dumps({
        "organization": organization["id"], "date": day.isoformat(), "meter": device["id"],
        "tariffDate": (start - timedelta(days=2)).strftime("%Y-%m-%dT%H:%M"),
    }), encoding="utf8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--origin", default="http://127.0.0.1:8080")
    parser.add_argument("--tls", type=Path, default=Path(".mqtt-local"))
    parser.add_argument("--port", type=int, default=8883)
    parser.add_argument("--output", type=Path, required=True)
    arguments = parser.parse_args()
    run(arguments.origin, arguments.tls, arguments.port, arguments.output)
