"""Verify committed history and delivery recovery in a disposable Compose stack."""

import re
import subprocess
import time
from contextlib import contextmanager
from datetime import UTC, datetime, timedelta
from urllib.parse import urlencode
from uuid import uuid4

from mqtt_contract_checks import FIXTURES, encode


def timestamp(instant):
    return instant.isoformat().replace("+00:00", "Z")


def payload(channel, device_id, instant, simulated, **values):
    return {
        **FIXTURES[channel], "messageId": str(uuid4()), "deviceId": device_id,
        "timestamp": timestamp(instant), "simulated": simulated, **values,
    }


def await_value(read, predicate):
    deadline = time.monotonic() + 18
    while time.monotonic() < deadline:
        value = read()
        if predicate(value):
            return value
        time.sleep(0.15)
    raise AssertionError("A API não refletiu a ingestão no tempo esperado")


def verify_simulator_history(owner, device_path, readings, simulated):
    times = [datetime.fromisoformat(row["timestamp"]) for row in readings]
    query = urlencode({"from": timestamp(min(times)), "to": timestamp(max(times) + timedelta(seconds=1))})
    path = device_path + "/telemetry?" + query
    expected = {row["messageId"] for row in readings}
    if simulated:
        result = await_value(lambda: owner.organization("GET", path, 200),
                             lambda page: expected <= {row["messageId"] for row in page["items"]})
        assert all(row["simulated"] is True for row in result["items"])
    else:
        assert owner.organization("GET", path, 200)["items"] == []


@contextmanager
def blocked_database(container):
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.-]*", container):
        raise ValueError("Nome inválido para o contêiner descartável de PostgreSQL")
    cli = ["docker", "exec", "-i", container, "sh", "-c",
           'exec psql -X -qAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"']
    with subprocess.Popen(cli, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as session:
        try:
            session.stdin.write("SET lock_timeout = '4s';\nBEGIN;\nLOCK TABLE device_messages IN ACCESS EXCLUSIVE MODE;\nSELECT 'HELD';\n")
            session.stdin.flush()
            assert session.stdout.readline().strip() == "HELD"
            yield
        finally:
            session.stdin.close()
            assert session.wait(timeout=10) == 0


def run(owner, other, organization, other_device_path, installation_id, connect, simulated, fault_container):
    devices = organization + "/devices"
    identity = "ESP32-HISTORY"
    device = owner.organization("POST", devices, 201, {"deviceId": identity, "name": "Medidor de histórico",
                                                       "installationId": installation_id})
    device_path = devices + "/" + device["id"]
    credentials = owner.organization("POST", device_path + "/credentials", 200, {"version": device["version"]})
    prefix = credentials["topicPrefix"]
    presence = device_path + "/presence"
    history = device_path + "/telemetry"
    now = datetime.now(UTC)
    span = {"from": timestamp(now - timedelta(days=10)), "to": timestamp(now + timedelta(minutes=1))}

    def read(**filters):
        return owner.organization("GET", history + "?" + urlencode({**span, **filters}), 200)

    def state():
        return owner.organization("GET", presence, 200)

    def expect_message(message):
        return await_value(read, lambda page: any(item["messageId"] == message["messageId"] for item in page["items"]))

    assert state()["state"] == "UNKNOWN"
    other.organization("GET", presence, 404)
    other.organization("GET", history + "?" + urlencode(span), 404)
    other.organization("GET", other_device_path + "/" + device["id"] + "/telemetry?" + urlencode(span), 404)
    for bad in ({"before": "invalid"}, {"limit": 101}, {"channel": "config"}, {"from": timestamp(now - timedelta(days=32))}):
        owner.organization("GET", history + "?" + urlencode({**span, **bad}), 400)

    will = payload("status", identity, now - timedelta(days=8), simulated, state="OFFLINE", reason="CONNECTION_LOST")
    first = payload("telemetry", identity, now - timedelta(seconds=4), simulated, activePower=41.5)
    parallel_time = payload("telemetry", identity, now - timedelta(seconds=4), simulated, activePower=53.8)
    past = payload("telemetry", identity, now - timedelta(hours=1), simulated, activePower=12.0)
    rejected = [
        payload("telemetry", identity, now, not simulated),
        payload("telemetry", "WRONG", now, simulated),
        payload("telemetry", identity, now + timedelta(minutes=3), simulated),
        payload("telemetry", identity, now - timedelta(days=8), simulated),
        payload("telemetry", identity, now, simulated, measurementMode="ESTIMATED"),
    ]
    with connect(credentials, will=(prefix + "/status", encode(will))) as source:
        assert not source.connected.get(timeout=8).is_failure
        for sample in rejected:
            source.publish(prefix + "/telemetry", encode(sample))
        source.publish(prefix + "/telemetry", b'{"schemaVersion":1,"schemaVersion":1}')
        for sample in (first, {**first, "activePower": 999}, parallel_time, past):
            source.publish(prefix + "/telemetry", encode(sample))
        expect_message(past)
        initial = await_value(state, lambda view: view["state"] == "ONLINE")
        assert initial["simulated"] == simulated
        assert datetime.fromisoformat(initial["lastContactEventAt"]) == now - timedelta(seconds=4)
        page = read(limit=1)
        gathered = list(page["items"])
        while page["nextCursor"]:
            page = read(limit=1, before=page["nextCursor"])
            gathered.extend(page["items"])
            assert len(gathered) <= 3
        assert {sample["messageId"] for sample in gathered} == {first["messageId"], parallel_time["messageId"], past["messageId"]}
        assert gathered[-1]["messageId"] == past["messageId"]
        assert all(sample["simulated"] == simulated and sample["installationId"] == installation_id for sample in gathered)
        assert next(sample for sample in gathered if sample["messageId"] == first["messageId"])["payload"]["activePower"] == 41.5
        source.abrupt_disconnect()
        fell = await_value(state, lambda view: view["state"] == "OFFLINE")
        assert fell["lastContactAt"] == initial["lastContactAt"]
        status = read(channel="status")["items"]
        assert len(status) == 1 and status[0]["payload"]["reason"] == "CONNECTION_LOST"
        assert status[0]["eventAt"] != status[0]["receivedAt"]

    with connect(credentials) as source:
        assert not source.connected.get(timeout=8).is_failure
        delayed = payload("telemetry", identity, now - timedelta(seconds=1), simulated)
        source.publish(prefix + "/telemetry", encode(delayed))
        expect_message(delayed)
        assert state() == fell
        pulse = payload("heartbeat", identity, datetime.now(UTC), simulated, uptimeSeconds=400)
        source.publish(prefix + "/heartbeat", encode(pulse))
        await_value(state, lambda view: view["state"] == "ONLINE")
        assert read(channel="heartbeat")["items"][0]["messageId"] == pulse["messageId"]
        if fault_container:
            recovering = payload("telemetry", identity, datetime.now(UTC), simulated)
            with blocked_database(fault_container):
                source.publish(prefix + "/telemetry", encode(recovering))
                time.sleep(4)
            recovered = expect_message(recovering)
            assert sum(sample["messageId"] == recovering["messageId"] for sample in recovered["items"]) == 1
            print("PostgreSQL bloqueado temporariamente e mensagem reentregue após recuperação.")

    current = credentials["device"]["version"]
    owner.organization("DELETE", device_path + "/credentials?version=" + str(current), 200)
    assert state()["state"] == "OFFLINE"
    origin = "simulado" if simulated else "medido"
    print(f"Histórico {origin}, deduplicação, relógio, paginação, presença e isolamento verificados.")
