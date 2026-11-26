"""Measure the API result from known readings delivered through MQTT."""

import math
from datetime import UTC, datetime, timedelta
from urllib.parse import urlencode
from uuid import uuid4
from zoneinfo import ZoneInfo

from mqtt_contract_checks import encode
from telemetry_flow import await_value, timestamp


def run(owner, other, organization, other_org_devices, other_user, unit, connect, simulated):
    endpoint = organization + "/energy"
    devices = organization + "/devices"
    reference = endpoint + "/reference-meters/"
    start = datetime.now(UTC).replace(microsecond=0) - timedelta(seconds=180)

    def at(seconds):
        return timestamp(start + timedelta(seconds=seconds))

    def summary_path(**filters):
        return endpoint + "/summary?" + urlencode({"from": at(0), "to": at(120), **filters})

    def summary(**filters):
        return owner.organization("GET", summary_path(**filters), 200)

    assert summary()["total"]["energyKwh"] is None
    other.organization("GET", summary_path(), 404)
    owner.organization("GET", summary_path(maxGapSeconds=0), 400)
    owner.organization("GET", summary_path(installationId=str(uuid4()), deviceId=str(uuid4())), 400)
    owner.organization("GET", summary_path(installationId=str(uuid4())), 404)

    tariff = {"effectiveAt": at(-60), "ratePerKwh": 0.50, "currency": "BRL"}
    owner.organization("POST", endpoint + "/tariffs", 400, {**tariff, "ratePerKwh": -1})
    owner.organization("POST", endpoint + "/tariffs", 400, {**tariff, "currency": "ZZZ"})
    before = owner.organization("POST", endpoint + "/tariffs", 201, tariff)
    after = owner.organization("POST", endpoint + "/tariffs", 201, {**tariff, "effectiveAt": at(30), "ratePerKwh": 1.20})
    owner.organization("POST", endpoint + "/tariffs", 409, tariff)
    owner.organization("POST", endpoint + "/tariffs", 409, {**tariff, "effectiveAt": at(45), "currency": "USD"})
    assert [row["id"] for row in owner.organization("GET", endpoint + "/tariffs", 200)] == [after["id"], before["id"]]

    parent = unit
    for kind in ("BUILDING", "FLOOR", "SPACE", "CIRCUIT", "EQUIPMENT"):
        children = owner.organization("GET", organization + "/installations?" + urlencode({"parentId": parent}), 200)
        parent = next(child["id"] for child in children if child["type"] == kind)
        if kind == "CIRCUIT":
            circuit = parent
    equipment = parent

    def meter(installation, identity):
        device = owner.organization("POST", devices, 201, {"deviceId": identity, "name": identity, "installationId": installation})
        path = devices + "/" + device["id"]
        credentials = owner.organization("POST", path + "/credentials", 200, {"version": device["version"]})
        assert owner.organization("PUT", reference + installation, 200, {"deviceId": device["id"]})["attached"] is True
        return credentials

    main = meter(circuit, "ESP32-CIRCUIT")
    child = meter(equipment, "ESP32-LOAD")
    main_id, child_id = (item["device"]["id"] for item in (main, child))
    owner.organization("PUT", reference + circuit, 404, {"deviceId": child_id})
    foreign_path = other_org_devices.removesuffix("/devices") + "/energy"
    other.organization("GET", foreign_path + "/summary?" + urlencode({"from": at(0), "to": at(120), "deviceId": main_id}), 404)
    other.organization("PUT", foreign_path + "/reference-meters/" + circuit, 404, {"deviceId": main_id})

    membership = organization + "/members/" + other_user
    owner.organization("PUT", membership, 204, {"role": "VIEWER"})
    other.organization("GET", summary_path(), 200)
    other.organization("POST", endpoint + "/tariffs", 403, {**tariff, "effectiveAt": at(60)})
    other.organization("DELETE", reference + circuit, 403)
    owner.organization("DELETE", membership, 204)

    def publish(credentials, readings, mode):
        with connect(credentials) as source:
            assert not source.connected.get(timeout=8).is_failure
            for seconds, fields in readings:
                source.publish(credentials["topicPrefix"] + "/telemetry", encode({
                    "schemaVersion": 1, "messageId": str(uuid4()), "deviceId": credentials["device"]["deviceId"],
                    "timestamp": at(seconds), "measurementMode": mode, "simulated": simulated, **fields,
                }))

    # Publish out of order to exercise event-time ordering.
    publish(main, [(120, {"activePower": 212, "energyTotalKwh": 100.24}),
                   (0, {"activePower": 200, "energyTotalKwh": 100}),
                   (60, {"activePower": 210, "energyTotalKwh": 100.12})], "MEASURED")
    assumptions = {"nominalVoltage": 220, "assumedPowerFactor": 1}
    publish(child, [(value, {"current": 2, "assumptions": assumptions}) for value in (0, 60, 120)], "ESTIMATED")

    parent_result = await_value(lambda: summary(grouping="DAY"), lambda it: it["total"]["energyKwh"] == 0.24)
    assert [row["deviceId"] for row in parent_result["meters"]] == [main_id]
    assert (parent_result["timezone"], parent_result["simulated"], parent_result["currency"]) == ("America/Sao_Paulo", simulated, "BRL")
    total = parent_result["total"]
    assert total["counterKwh"] == 0.24 and total["integratedKwh"] == 0
    assert total["variableCost"] == 0.246 and total["unpricedEnergyKwh"] == 0
    assert total["complete"] and total["coverage"] == 1 and total["coveredMeterSeconds"] == 120
    assert [row["id"] for row in parent_result["appliedTariffs"]] == [before["id"], after["id"]]
    assert math.isclose(sum(row["result"]["energyKwh"] or 0 for row in parent_result["buckets"]), 0.24, abs_tol=1e-9)
    assert summary(installationId=circuit)["total"] == total
    assert summary(maxGapSeconds=30)["total"]["energyKwh"] is None
    calendar = ZoneInfo("America/Sao_Paulo")
    dashboard_query = urlencode({
        "from": start.astimezone(calendar).date(), "through": (start + timedelta(seconds=120)).astimezone(calendar).date(),
        "installationId": circuit, "compare": "true",
    })
    dashboard = endpoint + "/dashboard?" + dashboard_query
    other.organization("GET", dashboard, 404)
    report = owner.organization("GET", dashboard, 200)
    assert report["current"]["total"]["energyKwh"] == 0.24
    assert report["current"]["meters"][0]["electrical"]["peakActivePower"] == 212
    assert report["places"][0]["spaceId"]
    assert report["previous"]["total"]["energyKwh"] is None
    scopes = owner.organization("GET", endpoint + "/dashboard/scopes?" + urlencode({"search": "ESP32-CIRCUIT"}), 200)
    assert len(scopes["items"]) == 1 and scopes["items"][0]["id"] == main_id

    load = await_value(lambda: summary(installationId=equipment), lambda it: it["total"]["complete"])
    assert load["total"]["estimatedKwh"] == 0.014666667 and load["total"]["variableCost"] == 0.015033333
    assert load["meters"][0]["deviceId"] == child_id
    power = load["meters"][0]["latestSample"]
    assert power["activePower"] == 440 and power["apparentPower"] == 440 and power["reactivePower"] is None
    assert power["activePowerSource"] == "ESTIMATED" and power["assumptions"] == assumptions
    assert summary(deviceId=child_id)["total"] == load["total"]
    assert len(owner.organization("GET", endpoint + "/reference-meters", 200)) == 2
    owner.organization("DELETE", reference + circuit, 204)
    assert summary()["total"] == load["total"]
    print("Energia, custo por vigência, cobertura, estimação e ausência de dupla contagem confirmados.")
