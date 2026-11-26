"""Register simulated device identities on a local demonstration API."""

import argparse
import json
import os
import re
import sys
import tempfile
from getpass import getpass
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import ProxyHandler, Request, build_opener
from uuid import UUID

from . import DEMO_DIRECTORY


def provision(port, organization, installation, count, prefix, email, password, output):
    opener = build_opener(ProxyHandler({}))
    origin = f"http://127.0.0.1:{port}"

    def call(path, document, token=None):
        headers = {"Content-Type": "application/json", "Accept": "application/json"}
        if token:
            headers["Authorization"] = f"Bearer {token}"
        request = Request(origin + path, headers=headers, data=json.dumps(document).encode("utf-8"))
        try:
            with opener.open(request, timeout=12) as response:
                return json.load(response)
        except HTTPError as error:
            raise ValueError(f"A API recusou {path} (HTTP {error.code})") from None

    output.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    descriptor = os.open(output, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    os.close(descriptor)
    records = []
    try:
        token = call("/api/auth/login", {"email": email, "password": password})["accessToken"]
        path = f"/api/organizations/{organization}/devices"
        for index in range(1, count + 1):
            device_id = f"{prefix}-{index:03}"
            device = call(path, {"deviceId": device_id, "name": f"Demonstração {device_id}",
                                 "installationId": installation}, token)
            credential = call(f"{path}/{device['id']}/credentials", {"version": device["version"]}, token)
            records.append({key: credential[key] for key in ("topicPrefix", "username", "clientId", "password")})
            store(output, records)
    finally:
        if not records:
            output.unlink(missing_ok=True)
    return len(records)


def store(output, records):
    temporary_path = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=output.parent, delete=False) as destination:
            temporary_path = Path(destination.name)
            json.dump(records, destination, indent=2)
            destination.write("\n")
        temporary_path.replace(output)
    finally:
        if temporary_path is not None:
            temporary_path.unlink(missing_ok=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--organization", type=UUID, required=True)
    parser.add_argument("--installation", type=UUID)
    parser.add_argument("--devices", type=int, required=True)
    parser.add_argument("--email", required=True)
    parser.add_argument("--port", type=int, default=18085)
    parser.add_argument("--prefix", default="SIM")
    parser.add_argument("--output", type=Path, default=DEMO_DIRECTORY / "devices.json")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535 or not 1 <= args.devices <= 100:
        parser.error("Porta inválida ou quantidade de dispositivos fora do intervalo de 1 a 100")
    if not re.fullmatch(r"[A-Z0-9][A-Z0-9_-]{0,43}", args.prefix):
        parser.error("Prefixo de dispositivo inválido")
    if not sys.stdin.isatty():
        parser.error("Execute em um terminal interativo para digitar a senha sem exibi-la")
    try:
        count = provision(args.port, str(args.organization), str(args.installation) if args.installation else None,
                          args.devices, args.prefix, args.email, getpass("Senha da conta de demonstração: "), args.output)
    except FileExistsError:
        parser.exit(1, "O manifesto já existe. Use outro prefixo e arquivo para um novo lote.\n")
    except (OSError, ValueError, KeyError) as error:
        parser.exit(1, f"Provisionamento interrompido. {error}\n")
    print(f"{count} credenciais salvas em {args.output}. O arquivo contém segredos.")


if __name__ == "__main__":
    main()
