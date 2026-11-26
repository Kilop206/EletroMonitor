"""JSON scenario loading and input validation."""

import hashlib
import json
import math
import re
from dataclasses import dataclass
from pathlib import Path
from zoneinfo import ZoneInfo

PRESETS = Path(__file__).with_name("scenarios")
FAULTS = {"duplicate", "delay", "disconnect", "sensor", "reboot", "spike"}


@dataclass(frozen=True)
class Equipment:
    kind: str
    area: str
    watts: float
    standby: float
    power_factor: float
    duty_cycle: float
    continuous: bool
    break_active: bool
    forgotten: float


@dataclass(frozen=True)
class Fault:
    kind: str
    every: int
    offset: int
    duration: int

    def starts(self, step, index):
        return step > 0 and (step + index * 3) % self.every == self.offset


@dataclass(frozen=True)
class Scenario:
    fingerprint: str
    timezone: ZoneInfo
    weekdays: frozenset
    hours: tuple
    breaks: tuple
    voltage: float
    frequency: float
    equipment: tuple
    faults: tuple


def load_json(path):
    with path.open(encoding="utf-8") as source:
        data = source.read(65537)
    if len(data) > 65536:
        raise ValueError("O arquivo JSON excede 64 KiB")
    try:
        return json.loads(data, object_pairs_hook=unique_object)
    except (json.JSONDecodeError, RecursionError):
        raise ValueError("Arquivo JSON inválido") from None


def unique_object(pairs):
    result = dict(pairs)
    if len(result) != len(pairs):
        raise ValueError("O arquivo JSON contém uma chave duplicada")
    return result


def fields(value, required, optional=()):
    if not isinstance(value, dict) or not set(required) <= value.keys() or value.keys() - set(required) - set(optional):
        raise ValueError("Campos inesperados ou ausentes na configuração")
    return value


def number(value, low, high):
    if type(value) not in (int, float) or not low <= value <= high or not math.isfinite(value):
        raise ValueError(f"Esperado um número entre {low} e {high}")
    return float(value)


def integer(value, low, high):
    if type(value) is not int or not low <= value <= high:
        raise ValueError(f"Esperado um inteiro entre {low} e {high}")
    return value


def label(value):
    if not isinstance(value, str) or not value.strip() or len(value) > 100 or any(ord(c) < 32 for c in value):
        raise ValueError("Nome inválido na configuração")
    return value


def option(value):
    if type(value) is not bool:
        raise ValueError("Esperado true ou false na configuração")
    return value


def sequence(value, low, high):
    if not isinstance(value, list) or not low <= len(value) <= high:
        raise ValueError(f"Esperada uma lista de {low} a {high} itens")
    return value


def minutes(value):
    if not isinstance(value, str) or not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d|24:00", value):
        raise ValueError("Use a hora HH:MM entre 00:00 e 24:00")
    hours, minutes_part = map(int, value.split(":"))
    return hours * 60 + minutes_part


def window(value):
    start, end = map(minutes, sequence(value, 2, 2))
    if start >= end:
        raise ValueError("Cada período deve começar antes de terminar no mesmo dia")
    return start, end


def load_equipment(item):
    fields(item, ("kind", "area", "watts", "standby", "powerFactor"),
           ("continuous", "breakActive", "forgotten", "dutyCycle"))
    watts = number(item["watts"], 0.1, 1_000_000)
    return Equipment(label(item["kind"]), label(item["area"]), watts, number(item["standby"], 0, watts),
                     number(item["powerFactor"], 0.1, 1), number(item.get("dutyCycle", 1), 0, 1),
                     option(item.get("continuous", False)), option(item.get("breakActive", False)),
                     number(item.get("forgotten", 0), 0, 1))


def load_fault(kind, value):
    fields(value, ("every", "offset"), ("duration",) if kind in {"delay", "disconnect", "sensor"} else ())
    every = integer(value["every"], 1, 100000)
    duration = integer(value.get("duration", 1), 1, min(every, 30))
    return Fault(kind, every, integer(value["offset"], 0, every - 1), duration)


def load_scenario(reference):
    preset = PRESETS / (reference + ".json")
    path = preset if reference in {"school", "laboratory", "industrial"} else Path(reference)
    data = fields(load_json(path), ("timezone", "weekdays", "hours", "breaks", "voltage", "frequency", "equipment", "faults"))
    if not isinstance(data["timezone"], str):
        raise TypeError("Use um identificador de fuso horário IANA")
    operating = window(data["hours"])
    pauses = tuple(window(item) for item in sequence(data["breaks"], 0, 10))
    if any(start < operating[0] or end > operating[1] for start, end in pauses):
        raise ValueError("Todos os intervalos devem estar dentro do expediente")
    fingerprint = hashlib.sha256(json.dumps(data, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
    return Scenario(fingerprint, ZoneInfo(data["timezone"]),
                    frozenset(integer(day, 0, 6) for day in sequence(data["weekdays"], 1, 7)),
                    operating, pauses, number(data["voltage"], 12, 1000), number(data["frequency"], 45, 65),
                    tuple(load_equipment(item) for item in sequence(data["equipment"], 1, 100)),
                    tuple(load_fault(kind, value) for kind, value in sorted(fields(data["faults"], (), FAULTS).items())))
