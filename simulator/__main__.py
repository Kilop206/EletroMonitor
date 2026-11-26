"""Run a repeatable, explicitly synthetic energy scenario."""

import argparse
import json
import logging
import math
import ssl
import sys
import time
from datetime import UTC, datetime
from pathlib import Path
from zoneinfo import ZoneInfoNotFoundError

from . import DEMO_DIRECTORY
from .engine import Device
from .scenario import load_scenario

DRY_ORGANIZATION = "00000000-0000-4000-8000-000000000001"
DRY_START = datetime(2026, 11, 23, 10, tzinfo=UTC)
LOG = logging.getLogger(__name__)


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--scenario", default="school", help="school, laboratory, industrial ou caminho JSON")
    parser.add_argument("--devices", type=int, help="Quantidade de dispositivos, de 1 a 100")
    parser.add_argument("--interval", type=float, default=5, help="Segundos entre amostras no cenário")
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--start", help="Início do cenário em ISO 8601 com fuso")
    parser.add_argument("--steps", type=int, help="Quantidade de rodadas antes de encerrar")
    parser.add_argument("--speed", type=float, default=1, help="Aceleração do relógio do cenário")
    parser.add_argument("--broker", default="localhost", help="Host do broker dedicado à demonstração")
    parser.add_argument("--port", type=int, default=18885)
    parser.add_argument("--ca", type=Path, default=DEMO_DIRECTORY / "tls" / "ca.crt")
    parser.add_argument("--credentials", type=Path, default=DEMO_DIRECTORY / "devices.json")
    parser.add_argument("--dry-run", action="store_true", help="Gerar JSON Lines localmente, sem conectar a um broker")
    args = parser.parse_args()
    try:
        args.start = datetime.fromisoformat(args.start) if args.start else (
            DRY_START if args.dry_run else datetime.now(UTC).replace(microsecond=0))
        if args.start.utcoffset() is None:
            raise ValueError()
        args.start = args.start.astimezone(UTC)
        if not 2000 <= args.start.year <= 2100:
            raise ValueError()
    except (ValueError, OverflowError):
        parser.error("--start exige uma data com fuso entre os anos 2000 e 2100")
    if args.devices is not None and not 1 <= args.devices <= 100:
        parser.error("--devices deve estar entre 1 e 100")
    if not math.isfinite(args.interval) or not 1 <= args.interval <= 3600:
        parser.error("--interval deve estar entre 1 e 3600 segundos")
    if not math.isfinite(args.speed) or not 0.1 <= args.speed <= 100:
        parser.error("--speed deve estar entre 0,1 e 100")
    if args.steps is not None and not 1 <= args.steps <= 1_000_000:
        parser.error("--steps deve estar entre 1 e 1000000")
    if args.dry_run and args.steps is None:
        parser.error("--dry-run exige --steps")
    if not 1 <= args.port <= 65535:
        parser.error("--port inválida")
    if not -(2**63) <= args.seed < 2**63:
        parser.error("--seed fora do intervalo de 64 bits")
    return args


def dry_run(args, scenario):
    devices = [Device(scenario, DRY_ORGANIZATION, f"SIM-{index + 1:03}", index, args.seed, args.start, args.interval)
               for index in range(args.devices or 1)]
    for step in range(args.steps):
        for device in devices:
            frame = device.tick(step)
            for message in frame.emissions:
                record = {"topic": f"eletromonitor/v1/{DRY_ORGANIZATION}/{device.device_id}/{message.channel}",
                          "offline": frame.offline, "reboot": frame.reboot, "payload": json.loads(message.payload)}
                print(json.dumps(record, separators=(",", ":")))


def live(args, scenario):
    from .mqtt import Transport, load_credentials

    credentials = load_credentials(args.credentials)
    count = args.devices or len(credentials)
    if count > len(credentials):
        raise ValueError("Cadastre uma credencial individual para cada dispositivo solicitado")
    context = ssl.create_default_context(cafile=str(args.ca))
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    devices = [Device(scenario, item.organization, item.device_id, index, args.seed, args.start, args.interval)
               for index, item in enumerate(credentials[:count])]
    transports = [Transport(item, args.broker, args.port, context) for item in credentials[:count]]
    try:
        for device, transport in zip(devices, transports):
            LOG.info("%s · %s · %s", device.device_id, device.equipment.area, device.equipment.kind)
            transport.start()
        deadline = time.monotonic() + 10
        for transport in transports:
            transport.wakeup.wait(timeout=max(0, deadline - time.monotonic()))
            transport.check_access()
            if not transport.connected.is_set():
                raise ValueError(f"{transport.credential.device_id} não conectou. Confira o broker e o certificado TLS")
        step = 0
        pace = args.interval / args.speed
        while args.steps is None or step < args.steps:
            started = time.monotonic()
            for device, transport in zip(devices, transports):
                transport.update(device.tick(step))
            step += 1
            if args.steps is None or step < args.steps:
                time.sleep(max(0, started + pace - time.monotonic()))
        deadline = time.monotonic() + 4
        while any(transport.client is not None and (transport.buffer or transport.unsent)
                  for transport in transports) and time.monotonic() < deadline:
            for transport in transports:
                transport.check_access()
                transport.flush()
            time.sleep(0.02)
        for transport in transports:
            transport.check_access()
    finally:
        for transport in transports:
            transport.close()
            transport.report()


def main():
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    args = arguments()
    try:
        scenario = load_scenario(args.scenario)
        if args.dry_run:
            dry_run(args, scenario)
        else:
            live(args, scenario)
    except KeyboardInterrupt:
        return 130
    except ModuleNotFoundError:
        LOG.error("Instale as dependências de simulator/requirements.txt para conectar por MQTT")
        return 1
    except (TypeError, ValueError, OSError, ZoneInfoNotFoundError) as error:
        LOG.error("%s", error)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
