"""Bounded MQTT 5 transport with one TLS identity per simulated device."""

import logging
import re
import socket
from collections import deque
from dataclasses import dataclass, field
from datetime import UTC, datetime
from threading import Event
from uuid import UUID

from paho.mqtt import client as mqtt

from .engine import emission
from .scenario import load_json, sequence

LOG = logging.getLogger(__name__)
QUEUE_LIMIT = 120


@dataclass(frozen=True)
class Credential:
    organization: str
    device_id: str
    topic_prefix: str
    username: str
    client_id: str
    password: str = field(repr=False)


def load_credentials(path):
    credentials = []
    for entry in sequence(load_json(path), 1, 100):
        if not isinstance(entry, dict):
            raise TypeError("Credencial MQTT inválida")
        prefix = entry.get("topicPrefix")
        match = isinstance(prefix, str) and re.fullmatch(
            r"eletromonitor/v1/([a-f0-9-]{36})/([A-Z0-9][A-Z0-9_-]{0,47})", prefix)
        if not match:
            raise ValueError("Prefixo inválido na credencial MQTT")
        org, device_id = match.groups()
        if str(UUID(org)) != org:
            raise ValueError("Identificador inválido na credencial MQTT")
        identity = f"{org}--{device_id}"
        if entry.get("username") != identity or entry.get("clientId") != identity:
            raise ValueError("Identidade MQTT incompatível com o prefixo")
        password = entry.get("password")
        if not isinstance(password, str) or not re.fullmatch(r"[A-Za-z0-9_-]{43}", password):
            raise ValueError("Senha ausente ou inválida no manifesto MQTT")
        credentials.append(Credential(org, device_id, prefix, identity, identity, password))
    if len({item.organization for item in credentials}) != 1 or len({item.device_id for item in credentials}) != len(credentials):
        raise ValueError("Use dispositivos únicos de uma única organização de demonstração")
    return credentials


class Transport:
    def __init__(self, credential, host, port, context):
        self.credential = credential
        self.host = host
        self.port = port
        self.context = context
        self.client = None
        self.connected = Event()
        self.disconnected = Event()
        self.denied = Event()
        self.wakeup = Event()
        self.buffer = deque()
        self.unsent = deque()
        self.discarded = 0

    def status(self, state, reason):
        return emission(self.credential.device_id, datetime.now(UTC), "status",
                        {"state": state, "reason": reason}, retain=True)

    def start(self):
        client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=self.credential.client_id, protocol=mqtt.MQTTv5,
                             reconnect_on_failure=False)
        client.username_pw_set(self.credential.username, self.credential.password)
        client.tls_set_context(self.context)
        client.max_queued_messages_set(QUEUE_LIMIT)
        client.reconnect_delay_set(min_delay=1, max_delay=15)
        client.connect_timeout = 3
        client.on_connect = self.on_connect
        client.on_disconnect = self.on_disconnect
        client.on_publish = self.on_publish
        will = self.status("OFFLINE", "CONNECTION_LOST")
        client.will_set(self.topic(will.channel), will.payload, qos=1, retain=True)
        self.client = client
        client.connect_async(self.host, self.port, keepalive=15)
        client.loop_start()

    def on_connect(self, client, _userdata, _flags, reason, _properties):
        if reason.is_failure:
            self.denied.set()
        else:
            online = self.status("ONLINE", "CONNECTED")
            client.publish(self.topic(online.channel), online.payload, qos=1, retain=True)
            self.connected.set()
        self.wakeup.set()

    def on_disconnect(self, _client, _userdata, _flags, _reason, _properties):
        self.connected.clear()
        self.disconnected.set()

    def on_publish(self, _client, _userdata, _message_id, reason, _properties):
        if reason.is_failure:
            self.denied.set()

    def topic(self, channel):
        return f"{self.credential.topic_prefix}/{channel}"

    def check_access(self):
        if self.denied.is_set():
            raise ValueError(f"O broker recusou a conexão ou publicação de {self.credential.device_id}")

    def send(self, message):
        result = self.client.publish(self.topic(message.channel), message.payload, qos=1, retain=message.retain)
        if result.rc == mqtt.MQTT_ERR_SUCCESS:
            self.unsent.append((message, result))
            return True
        return False

    def queue(self, message):
        if len(self.buffer) == QUEUE_LIMIT:
            self.buffer.popleft()
            self.discarded += 1
        self.buffer.append(message)

    def update(self, frame):
        self.check_access()
        if frame.offline or self.disconnected.is_set():
            self.close(graceful=False)
        elif frame.reboot:
            self.close()
        if not frame.offline and self.client is None:
            self.start()
        for message in frame.emissions:
            self.queue(message)
        self.flush()

    def flush(self):
        while self.unsent and self.unsent[0][1].is_published():
            self.unsent.popleft()
        while self.buffer and self.connected.is_set() and len(self.unsent) < QUEUE_LIMIT:
            if not self.send(self.buffer[0]):
                break
            self.buffer.popleft()

    def close(self, *, graceful=True):
        if self.client is None:
            return
        if graceful and self.connected.is_set():
            offline = self.status("OFFLINE", "SHUTDOWN")
            result = self.client.publish(self.topic(offline.channel), offline.payload, qos=1, retain=True)
            try:
                result.wait_for_publish(timeout=0.5)
            except (RuntimeError, ValueError):
                pass
            self.client.disconnect()
        else:
            connection = self.client.socket()
            if connection is not None:
                try:
                    connection.shutdown(socket.SHUT_RDWR)
                except OSError:
                    pass
        self.client.loop_stop()
        self.client.disconnect()
        self.client = None
        self.connected.clear()
        self.disconnected.clear()
        self.wakeup.clear()
        for message, result in self.unsent:
            if not result.is_published():
                self.queue(message)
        self.unsent.clear()

    def report(self):
        missed = len(self.buffer) + self.discarded
        if missed:
            LOG.warning("%s encerrou com %s mensagens não entregues", self.credential.device_id, missed)
