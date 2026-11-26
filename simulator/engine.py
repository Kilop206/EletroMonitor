"""Deterministic device models with an independent random stream per device."""

import hashlib
import json
import math
import random
from dataclasses import dataclass
from datetime import datetime, timedelta
from uuid import NAMESPACE_URL, uuid4, uuid5


@dataclass(frozen=True)
class Emission:
    channel: str
    payload: bytes
    retain: bool = False


@dataclass(frozen=True)
class Frame:
    instant: datetime
    emissions: tuple[Emission, ...]
    offline: bool
    reboot: bool


def emission(device_id, instant, channel, fields, message_id=None, *, retain=False):
    payload = {**fields, "schemaVersion": 1, "messageId": str(message_id or uuid4()), "deviceId": device_id,
               "timestamp": instant.isoformat().replace("+00:00", "Z"), "simulated": True}
    return Emission(channel, json.dumps(payload, allow_nan=False, separators=(",", ":")).encode("utf-8"), retain)


class Device:
    def __init__(self, scenario, organization, device_id, index, seed, start, interval):
        self.scenario = scenario
        self.device_id = device_id
        self.index = index
        self.seed = seed
        self.start = start
        self.interval = interval
        self.equipment = scenario.equipment[index % len(scenario.equipment)]
        identity = (
            f"urn:eletromonitor:simulation:{organization}:{device_id}:{index}:{scenario.fingerprint}:"
            f"{seed}:{start.isoformat()}:{interval}"
        )
        self.namespace = uuid5(NAMESPACE_URL, identity)
        self.random = random.Random(self.namespace.int)
        self.pending = {}
        self.offline_until = 0
        self.sensor_until = 0
        self.boot_step = 0
        self.total_kwh = 0
        self.previous_power = None

    def message(self, step, instant, channel, marker="", **fields):
        return emission(self.device_id, instant, channel, fields, uuid5(self.namespace, f"{step}:{channel}:{marker}"))

    def tick(self, step):
        instant = self.start + timedelta(seconds=step * self.interval)
        trigger = {rule.kind: rule.duration for rule in self.scenario.faults if rule.starts(step, self.index)}
        if "disconnect" in trigger:
            self.offline_until = step + trigger["disconnect"]
        flags = []
        reboot = "reboot" in trigger
        if step == 0 or reboot:
            self.boot_step = step
            self.total_kwh = 0
            self.previous_power = None
            flags.append(self.message(step, instant, "events", "boot", event="BOOT"))
        if "sensor" in trigger:
            self.sensor_until = step + trigger["sensor"]
            flags.append(self.message(step, instant, "events", "sensor", event="SENSOR_FAULT",
                                      sensor="energy-meter", code="SIMULATED_TIMEOUT"))
        elif self.sensor_until == step and step > 0:
            flags.append(self.message(step, instant, "events", "sensor", event="SENSOR_RECOVERED", sensor="energy-meter"))

        reading = self.reading(instant, "spike" in trigger)
        if step < self.sensor_until:
            reading = {key: reading[key] for key in ("measurementMode", "temperature", "humidity", "motionDetected", "wifiRssi")}
        flags.append(self.message(step, instant, "heartbeat", uptimeSeconds=int((step - self.boot_step) * self.interval),
                                  wifiRssi=reading["wifiRssi"]))
        telemetry = self.message(step, instant, "telemetry", **reading)
        samples = [telemetry] * (2 if "duplicate" in trigger else 1)
        if "delay" in trigger:
            self.pending.setdefault(step + trigger["delay"], []).extend(samples)
        else:
            flags.extend(samples)
        flags.extend(self.pending.pop(step, ()))
        return Frame(instant, tuple(flags), step < self.offline_until, reboot)

    def reading(self, instant, spike):
        local = instant.astimezone(self.scenario.timezone)
        hour = local.hour + local.minute / 60
        minute = local.hour * 60 + local.minute
        open_day = local.weekday() in self.scenario.weekdays
        first, last = self.scenario.hours
        operating = open_day and first <= minute < last
        pause = operating and any(start <= minute < end for start, end in self.scenario.breaks)
        equipment = self.equipment
        day = f"{self.seed}:{self.device_id}:{local.date()}"
        daily = int.from_bytes(hashlib.sha256(day.encode()).digest()[:8], "big") / 2**64
        forgotten = open_day and minute >= last and daily < equipment.forgotten
        enabled = equipment.continuous or (operating and (equipment.break_active or not pause)) or forgotten
        active = enabled and self.random.random() < equipment.duty_cycle
        watts = equipment.watts * self.random.uniform(0.97, 1.03) if active else equipment.standby
        if spike:
            watts = max(watts, equipment.watts) * 1.6
        if self.previous_power is not None:
            self.total_kwh += (self.previous_power + watts) / 2 * self.interval / 3_600_000
        self.previous_power = watts
        voltage = self.scenario.voltage * self.random.uniform(0.985, 1.015)
        apparent = watts / equipment.power_factor
        temperature = 23 + 5 * math.sin((hour - 8) * math.tau / 24) + self.random.uniform(-0.4, 0.4)
        motion_probability = 0.7 if operating and not pause else 0.15 if pause else 0.02
        return {
            "measurementMode": "MEASURED",
            "voltage": round(voltage, 3),
            "current": round(apparent / voltage, 6),
            "activePower": round(watts, 3),
            "apparentPower": round(apparent, 3),
            "reactivePower": round(math.sqrt(max(0, apparent**2 - watts**2)), 3),
            "powerFactor": equipment.power_factor if apparent else 0,
            "energyTotalKwh": round(self.total_kwh, 8),
            "frequency": round(self.scenario.frequency + self.random.uniform(-0.08, 0.08), 3),
            "temperature": round(temperature, 2),
            "humidity": round(62 - (temperature - 23) * 2 + self.random.uniform(-2, 2), 2),
            "motionDetected": self.random.random() < motion_probability,
            "wifiRssi": self.random.randint(-75, -45),
        }
