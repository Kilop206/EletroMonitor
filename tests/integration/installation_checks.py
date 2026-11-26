"""Installation API checks using the identity flow's already-authenticated fixtures."""

from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlencode


def run(owner, other, organization_path, other_user_id, organization_settings):
    endpoint = organization_path + "/installations"

    def call(client, method, path, status, body=None):
        return client.organization(method, endpoint + path, status, body)

    def create(kind, name, parent=None, **metadata):
        return call(owner, "POST", "", 201, {
            "type": kind, "parentId": parent, "details": {"name": name, **metadata},
        })["node"]

    def child(parent):
        return "/" + parent["id"]

    def status(node, at):
        query = urlencode({"at": at})
        return call(owner, "GET", child(node) + "/schedule-status?" + query, 200)

    assert call(owner, "GET", "", 200) == []
    call(owner, "POST", "", 400, {"type": "SPACE", "details": {"name": "Ambiente sem nível superior"}})
    call(owner, "POST", "", 400, {"type": "UNIT", "details": {"name": "Unidade sem categoria"}})
    unit = create("UNIT", "Escola de integração", unitKind="SCHOOL", occupancyCapacity=240, areaM2=1240.25)
    building = create("BUILDING", "Prédio principal", unit["id"])
    floor = create("FLOOR", "Térreo", building["id"])
    room = create("SPACE", "Sala de integração", floor["id"], occupancyCapacity=28, areaM2=52.50)
    circuit = create("CIRCUIT", "Iluminação", room["id"], capacityWatts=840)
    equipment = create("EQUIPMENT", "Luminária", circuit["id"], capacityWatts=18.125)
    assert equipment["capacityWatts"] == 18.125 and unit["areaM2"] == 1240.25
    assert call(owner, "GET", "?" + urlencode({"parentId": room["id"]}), 200) == [circuit]
    call(owner, "POST", "", 400, {"type": "CIRCUIT", "parentId": building["id"], "details": {"name": "Inválido"}})
    call(owner, "POST", "", 400, {"type": "SPACE", "parentId": floor["id"], "details": {"name": "Inválido", "areaM2": 0}})

    foreign_org = other.organization("POST", "", 201, {**organization_settings, "name": "Outra organização"})
    foreign = "/" + foreign_org["id"] + "/installations"
    other.organization("POST", foreign, 404, {"type": "BUILDING", "parentId": unit["id"], "details": {"name": "Intruso"}})
    other.organization("GET", foreign + child(unit), 404)
    other.organization("GET", foreign + "?" + urlencode({"parentId": room["id"]}), 404)
    call(other, "GET", child(unit), 404)

    membership = organization_path + "/members/" + other_user_id
    owner.organization("PUT", membership, 204, {"role": "VIEWER"})
    call(other, "GET", child(equipment), 200)
    call(other, "GET", child(equipment) + "/history", 403)
    updated = {"version": equipment["version"], "details": {"name": "Luminária atualizada", "capacityWatts": 20}}
    call(other, "PUT", child(equipment), 403, updated)
    owner.organization("PUT", membership, 204, {"role": "ENERGY_MANAGER"})
    result = call(other, "PUT", child(equipment), 200, updated)["node"]
    assert result["version"] == equipment["version"] + 1
    call(owner, "PUT", child(equipment), 409, updated)
    history = call(owner, "GET", child(equipment) + "/history", 200)
    assert [(entry["action"], entry["current"]["capacity_watts"]) for entry in history] == [("UPDATED", 20), ("CREATED", 18.125)]
    assert history[0]["previous"]["name"] == "Luminária" and history[0]["actorId"] == other_user_id

    tuesday_early = "2026-12-01T04:00:00Z"  # 01:00 in São Paulo
    assert status(equipment, tuesday_early)["state"] == "UNCONFIGURED"
    weekly = [{"day": "MONDAY", "opensAt": "22:00", "closesAt": "02:00"}]
    closed = {"date": "2026-12-01", "closed": True}
    schedule_path = child(unit) + "/schedule"
    call(owner, "PUT", schedule_path, 400, {"version": unit["version"], "schedule": {"weekly": weekly, "exceptions": [closed, closed]}})
    unit = call(owner, "PUT", schedule_path, 200, {"version": unit["version"], "schedule": {"weekly": weekly, "exceptions": []}})["node"]
    inherited = status(equipment, tuesday_early)
    assert (inherited["state"], inherited["sourceId"], inherited["timezone"]) == ("OPEN", unit["id"], "America/Sao_Paulo")
    assert status(equipment, "2026-12-01T05:00:00Z")["state"] == "CLOSED"
    call(owner, "PUT", schedule_path, 200, {"version": unit["version"], "schedule": {"weekly": weekly, "exceptions": [closed]}})
    assert status(equipment, tuesday_early)["state"] == "CLOSED"
    override = {"date": "2026-12-01", "closed": False, "opensAt": "00:00", "closesAt": "03:00"}
    room = call(owner, "PUT", child(room) + "/schedule", 200, {
        "version": room["version"], "schedule": {"weekly": [], "exceptions": [override]},
    })["node"]
    assert status(equipment, tuesday_early)["sourceId"] == room["id"]
    assert status(equipment, tuesday_early)["state"] == "OPEN"
    call(owner, "PUT", child(room) + "/schedule", 200, {"version": room["version"], "schedule": None})
    assert status(equipment, tuesday_early)["sourceId"] == unit["id"]

    call(owner, "DELETE", child(circuit) + f"?version={circuit['version']}", 409)
    archived = call(owner, "DELETE", child(result) + f"?version={result['version']}", 200)["node"]
    assert archived["archivedAt"]
    list_query = "?" + urlencode({"parentId": circuit["id"]})
    assert call(owner, "GET", list_query, 200) == []
    assert call(owner, "GET", list_query + "&includeArchived=true", 200) == [archived]
    archived_circuit = call(owner, "DELETE", child(circuit) + f"?version={circuit['version']}", 200)["node"]
    call(owner, "POST", child(archived) + f"/restore?version={archived['version']}", 409)
    call(owner, "POST", child(archived_circuit) + f"/restore?version={archived_circuit['version']}", 200)
    restored = call(owner, "POST", child(archived) + f"/restore?version={archived['version']}", 200)["node"]
    assert restored["id"] == equipment["id"] and restored["archivedAt"] is None

    def concurrent_update(client, name):
        try:
            call(client, "PUT", child(restored), 200, {"version": restored["version"], "details": {"name": name}})
        except AssertionError as error:
            if not str(error).endswith("recebido 409"):
                raise
            return False
        return True

    with ThreadPoolExecutor(max_workers=2) as executor:
        attempts = [executor.submit(concurrent_update, owner, "Revisão A"), executor.submit(concurrent_update, other, "Revisão B")]
        assert sum(attempt.result() for attempt in attempts) == 1
    print("Hierarquia, permissões, revisões concorrentes, horários e arquivamento verificados.")
