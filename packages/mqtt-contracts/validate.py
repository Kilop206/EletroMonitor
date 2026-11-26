"""Offline validation of an EletroMonitor MQTT v1 topic and its UTF-8 JSON payload."""

import argparse
from datetime import datetime
from functools import cache
import json
from math import isfinite
from pathlib import Path
import re

from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource


TOPIC = re.compile(
    r"eletromonitor/v1/([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})/"
    r"([A-Z0-9][A-Z0-9_-]{0,47})/(telemetry|status|events|config|heartbeat)"
)
RFC3339 = re.compile(r"\d{4}-\d{2}-\d{2}[Tt]\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:[Zz]|[+-](?:[01]\d|2[0-3]):[0-5]\d)")
FORMATS = FormatChecker()


@FORMATS.checks("date-time", raises=ValueError)
def check_date_time(value):
    if not isinstance(value, str):
        return True
    if not RFC3339.fullmatch(value):
        return False
    return datetime.fromisoformat(value.upper()).tzinfo is not None


@cache
def validators():
    schemas = {path.name.split(".")[0]: json.loads(path.read_text(encoding="utf-8"))
               for path in (Path(__file__).parent / "v1").glob("*.schema.json")}
    registry = Registry().with_resources((schema["$id"], Resource.from_contents(schema)) for schema in schemas.values())
    for schema in schemas.values():
        Draft202012Validator.check_schema(schema)
    return {name: Draft202012Validator(schema, registry=registry, format_checker=FORMATS) for name, schema in schemas.items()}


def strict_object(items):
    result = dict(items)
    if len(items) != len(result):
        raise ValueError("O JSON possui uma propriedade duplicada")
    return result


def invalid_constant(_):
    raise ValueError("Número JSON inválido")


def finite_float(text):
    number = float(text)
    if not isfinite(number):
        raise ValueError("Número JSON fora do intervalo finito")
    return number


def validate(topic, payload):
    match = TOPIC.fullmatch(topic)
    if not match:
        raise ValueError("Tópico MQTT v1 inválido")
    if len(payload) > 16384:
        raise ValueError("A mensagem excede 16 KiB")
    document = json.loads(payload.decode("utf-8"), object_pairs_hook=strict_object, parse_constant=invalid_constant, parse_float=finite_float)
    _, device, channel = match.groups()
    error = next(validators()[channel].iter_errors(document), None)
    if error:
        location = ".".join(map(str, error.absolute_path)) or "envelope"
        raise ValueError(f"O campo {location} não segue o contrato {channel}")
    if document["deviceId"] != device:
        raise ValueError("O dispositivo do payload difere do tópico")
    return document


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("topic")
    parser.add_argument("payload", type=Path)
    args = parser.parse_args()
    try:
        validate(args.topic, args.payload.read_bytes())
    except ValueError as error:
        parser.exit(1, f"{error}\n")
    print("Mensagem válida")
