"""Exercise the MQTT TLS listener and device credentials against the disposable Compose stack."""

from contextlib import ExitStack
from datetime import datetime, timezone
import json
from queue import Queue
import secrets
import socket
import ssl
from threading import Event
from uuid import uuid4

from paho.mqtt import client as mqtt

from mqtt_contract_checks import FIXTURES, encode, validate
import simulator_flow
import telemetry_flow
import energy_flow

CONTROL = "$CONTROL/dynamic-security/v1"


class Client:
    def __init__(self, port, ca, username=None, password=None, client_id=None, will=None):
        self.port = port
        self.client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=client_id or str(uuid4()),
                                  protocol=mqtt.MQTTv5, reconnect_on_failure=False)
        self.client.tls_set_context(ssl.create_default_context(cafile=str(ca)))
        if username is not None:
            self.client.username_pw_set(username, password)
        if will:
            self.client.will_set(will[0], will[1], qos=1, retain=True)
        self.connected = Queue()
        self.published = Queue()
        self.subscribed = Queue()
        self.messages = Queue()
        self.disconnected = Event()
        self.client.on_connect = lambda _client, _data, _flags, result, _properties: self.connected.put(result)
        self.client.on_disconnect = lambda *_args: self.disconnected.set()
        self.client.on_publish = lambda _client, _data, mid, result, _properties: self.published.put((mid, result))
        self.client.on_subscribe = lambda _client, _data, mid, results, _properties: self.subscribed.put((mid, results[0]))
        self.client.on_message = lambda _client, _data, message: self.messages.put(message)

    def __enter__(self):
        self.client.connect("127.0.0.1", self.port, keepalive=15)
        self.client.loop_start()
        return self

    def __exit__(self, *_args):
        self.client.disconnect()
        self.client.loop_stop()

    def subscribe(self, topic, allowed=True):
        result, expected = self.client.subscribe(topic, qos=1)
        assert result == mqtt.MQTT_ERR_SUCCESS
        mid, reason = self.subscribed.get(timeout=8)
        assert mid == expected and reason.is_failure != allowed, f"SUBACK inesperado para {topic}: {reason}"

    def publish(self, topic, payload, allowed=True, retain=False):
        request = self.client.publish(topic, payload, qos=1, retain=retain)
        assert request.rc == mqtt.MQTT_ERR_SUCCESS
        mid, reason = self.published.get(timeout=8)
        assert mid == request.mid and reason.is_failure != allowed, f"PUBACK inesperado para {topic}: {reason}"

    def abrupt_disconnect(self):
        self.client.socket().shutdown(socket.SHUT_RDWR)
        self.client.loop_stop()


def device_client(port, ca, credential, **kwargs):
    return Client(port, ca, credential["username"], credential["password"],
                  kwargs.pop("client_id", credential["clientId"]), **kwargs)


def message(channel, device_id, **fields):
    return encode({**FIXTURES[channel], "messageId": str(uuid4()), "deviceId": device_id,
                   "timestamp": datetime.now(timezone.utc).isoformat().replace("+00:00", "Z"), **fields})


def command(admin, commands):
    correlation = str(uuid4())
    admin.publish(CONTROL, encode({"commands": [{**item, "correlationData": correlation} for item in commands]}))
    while True:
        response = json.loads(admin.messages.get(timeout=8).payload)["responses"]
        if response and response[0].get("correlationData") == correlation:
            assert len(response) == len(commands)
            assert all("error" not in item for item in response), "Falha no provisionamento do observador de teste"
            return


def run(owner, other, organization, other_id, organization_settings, directory, port, ingest_mode, fault_container):
    ca = directory / "ca.crt"
    admin_password = (directory / "admin-password").read_text(encoding="ascii").strip()
    path = organization + "/devices"
    assert owner.organization("GET", path + "/settings", 200) == {"brokerEnabled": True, "canManage": True}
    unit = owner.organization("GET", organization + "/installations", 200)[0]
    assert unit["id"] in {target["id"] for target in owner.organization("GET", path + "/installation-options?search=Escola", 200)}
    device = {"deviceId": "ESP32-PROBE", "name": "Dispositivo de integração", "installationId": unit["id"]}
    owner.organization("POST", path, 400, {**device, "deviceId": "ESP32/+/TEST"})
    first = owner.organization("POST", path, 201, device)
    owner.organization("POST", path, 409, device)
    first_path = path + "/" + first["id"]
    assert first["credentialState"] == "PENDING" and first["installationId"] == unit["id"]
    owner.organization("PUT", organization + "/members/" + other_id, 204, {"role": "VIEWER"})
    other.organization("GET", first_path, 200)
    other.organization("POST", first_path + "/credentials", 403, {"version": first["version"]})
    owner.organization("DELETE", organization + "/members/" + other_id, 204)
    other.organization("POST", first_path + "/credentials", 404, {"version": first["version"]})
    second_org = other.organization("POST", "", 201, {**organization_settings, "name": "Outra instalação MQTT"})
    second_path = "/" + second_org["id"] + "/devices"
    other.organization("POST", second_path, 404, device)
    second_installations = "/" + second_org["id"] + "/installations"
    second_unit = other.organization("POST", second_installations, 201, {
        "type": "UNIT", "details": {"name": "Laboratório MQTT", "unitKind": "LABORATORY"},
    })["node"]
    second = other.organization("POST", second_path, 201, {**device, "installationId": second_unit["id"]})
    second_unit_path = second_installations + "/" + second_unit["id"] + "?version=" + str(second_unit["version"])
    other.organization("DELETE", second_unit_path, 409)
    other.organization("GET", second_path + "/" + first["id"], 404)

    a = owner.organization("POST", first_path + "/credentials", 200, {"version": first["version"]})
    b = other.organization("POST", second_path + "/" + second["id"] + "/credentials", 200, {"version": second["version"]})
    assert a["topicPrefix"] != b["topicPrefix"] and a["username"] != b["username"] and a["password"] != b["password"]
    assert a["device"]["credentialState"] == "ACTIVE"
    owner.organization("POST", first_path + "/credentials", 409, {"version": first["version"]})
    assert "password" not in owner.organization("GET", first_path, 200)

    context = ssl.create_default_context(cafile=str(ca))
    with socket.create_connection(("127.0.0.1", port), timeout=5) as transport:
        try:
            context.wrap_socket(transport, server_hostname="wrong-host.invalid")
        except ssl.SSLCertVerificationError:
            pass
        else:
            raise AssertionError("TLS aceitou um nome ausente do certificado")
    with Client(port, ca) as anonymous:
        assert anonymous.connected.get(timeout=8).is_failure
    with device_client(port, ca, a, client_id="unbound-client-id") as mismatch:
        assert mismatch.connected.get(timeout=8).is_failure

    status_topic = a["topicPrefix"] + "/status"
    config_topic = a["topicPrefix"] + "/config"
    observer_name = "test-observer-" + uuid4().hex
    observer_password = secrets.token_urlsafe(32)
    observations = [(kind, f"{a['topicPrefix']}/{channel}")
                    for channel in simulator_flow.CHANNELS for kind in ("subscribeLiteral", "publishClientReceive")]
    observations.append(("publishClientSend", config_topic))
    with Client(port, ca, "admin", admin_password) as admin:
        assert not admin.connected.get(timeout=8).is_failure
        admin.subscribe(CONTROL + "/response")
        command(admin, [{"command": "createRole", "rolename": observer_name, "acls": [
            {"acltype": kind, "topic": topic, "allow": True} for kind, topic in observations
            ]}, {"command": "createClient", "username": observer_name, "password": observer_password,
                  "roles": [{"rolename": observer_name}]}])
        try:
            with ExitStack() as clients:
                observer = clients.enter_context(Client(port, ca, observer_name, observer_password))
                assert not observer.connected.get(timeout=8).is_failure
                observer.subscribe(status_topic)
                will = message("status", device["deviceId"], state="OFFLINE", reason="CONNECTION_LOST")
                probe = clients.enter_context(device_client(port, ca, a, will=(status_topic, will)))
                assert not probe.connected.get(timeout=8).is_failure
                assert owner.organization("GET", first_path + "/connection", 200)["state"] == "ONLINE"
                probe.subscribe(config_topic)
                probe.subscribe(b["topicPrefix"] + "/config", allowed=False)
                probe.subscribe("eletromonitor/v1/#", allowed=False)
                probe.subscribe(a["topicPrefix"] + "/telemetry", allowed=False)
                observer.publish(config_topic, message("config", device["deviceId"]))
                config = probe.messages.get(timeout=8)
                assert validate(config.topic, config.payload)["configurationVersion"] == 1
                probe.publish(config_topic, encode({}), allowed=False)
                probe.publish(b["topicPrefix"] + "/telemetry", message("telemetry", device["deviceId"]), allowed=False)
                probe.publish(a["topicPrefix"] + "/telemetry", message("telemetry", device["deviceId"]))
                probe.publish(a["topicPrefix"] + "/events", message("events", device["deviceId"]))
                probe.publish(a["topicPrefix"] + "/heartbeat", message("heartbeat", device["deviceId"]))
                probe.publish(status_topic, message("status", device["deviceId"]), retain=True)
                assert validate(status_topic, observer.messages.get(timeout=8).payload)["state"] == "ONLINE"
                probe.abrupt_disconnect()
                assert validate(status_topic, observer.messages.get(timeout=8).payload)["reason"] == "CONNECTION_LOST"
                assert owner.organization("GET", first_path + "/connection", 200)["state"] == "OFFLINE"
                readings = simulator_flow.run(observer, a, ca, port)
                telemetry_flow.verify_simulator_history(owner, first_path, readings, ingest_mode == "demo")
        finally:
            command(admin, [{"command": "deleteClient", "username": observer_name}, {"command": "deleteRole", "rolename": observer_name}])

    with device_client(port, ca, a) as old:
        assert not old.connected.get(timeout=8).is_failure
        latest = owner.organization("POST", first_path + "/credentials", 200, {"version": a["device"]["version"]})
        assert old.disconnected.wait(8) and latest["password"] != a["password"]
    with device_client(port, ca, a) as rejected:
        assert rejected.connected.get(timeout=8).is_failure
    with device_client(port, ca, latest) as online:
        assert not online.connected.get(timeout=8).is_failure
        revoked = owner.organization("DELETE", first_path + "/credentials?version=" + str(latest["device"]["version"]), 200)
        assert online.disconnected.wait(8) and revoked["credentialState"] == "REVOKED"
    with device_client(port, ca, latest) as rejected:
        assert rejected.connected.get(timeout=8).is_failure
    telemetry_flow.run(owner, other, organization, second_path, unit["id"],
                       lambda credential, **kwargs: device_client(port, ca, credential, **kwargs),
                       ingest_mode == "demo", fault_container)
    energy_flow.run(owner, other, organization, second_path, other_id, unit["id"],
                    lambda credential: device_client(port, ca, credential), ingest_mode == "demo")
    owner.organization("PUT", first_path, 200, {"version": revoked["version"], "name": first["name"], "installationId": None})
    second_device_path = second_path + "/" + second["id"]
    other.organization("PUT", second_device_path, 200, {"version": b["device"]["version"], "name": second["name"], "installationId": None})
    other.organization("DELETE", second_unit_path, 200)
    print("TLS, escopo dos tópicos, mensagens QoS 1, LWT, conexão, rotação e revogação MQTT verificados.")
