"""Create disposable development TLS materials and a broker administration password."""

import argparse
import os
from pathlib import Path
import secrets
import subprocess
import tempfile


def openssl(directory, *arguments):
    result = subprocess.run(["openssl", *arguments], cwd=directory, capture_output=True, text=True, check=False,
                            env={**os.environ, "OPENSSL_CONF": str(directory / "openssl.cnf")})
    if result.returncode:
        raise SystemExit(result.stderr.strip() or "OpenSSL não conseguiu gerar os certificados de desenvolvimento")


def generate(destination):
    destination = destination.resolve()
    if destination.exists():
        raise SystemExit("O diretório de destino já existe. Escolha um diretório novo para outra CA.")
    with tempfile.TemporaryDirectory(prefix="eletromonitor-tls-") as temp:
        directory = Path(temp)
        (directory / "openssl.cnf").write_text("[ req ]\ndistinguished_name = dn\n[ dn ]\n", encoding="ascii")
        openssl(directory, "req", "-new", "-x509", "-nodes", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256",
                "-days", "60", "-sha256", "-subj", "/CN=EletroMonitor Development CA",
                "-addext", "basicConstraints=critical,CA:TRUE,pathlen:0", "-addext", "keyUsage=critical,keyCertSign,cRLSign",
                "-addext", "subjectKeyIdentifier=hash",
                "-keyout", "ca.key", "-out", "ca.crt")
        openssl(directory, "req", "-new", "-nodes", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256",
                "-subj", "/CN=broker", "-keyout", "server.key", "-out", "server.csr")
        (directory / "server.ext").write_text(
            "basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature\nextendedKeyUsage=serverAuth\n"
            "subjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid:always\n"
            "subjectAltName=DNS:broker,DNS:localhost,IP:127.0.0.1\n", encoding="ascii"
        )
        openssl(directory, "x509", "-req", "-in", "server.csr", "-CA", "ca.crt", "-CAkey", "ca.key", "-CAcreateserial",
                "-days", "30", "-sha256", "-extfile", "server.ext", "-out", "server.crt")
        destination.mkdir(mode=0o700, parents=True)
        for file in ("ca.crt", "server.crt", "server.key"):
            output = destination / file
            output.write_bytes((directory / file).read_bytes())
            output.chmod(0o600 if file == "server.key" else 0o644)
        write_password(destination / "admin-password")
        write_password(destination / "ingestion-password")


def write_password(path):
    # The host directory is private. Bind mounts expose only this file to the API UID.
    with path.open("x", encoding="ascii") as output:
        output.write(secrets.token_urlsafe(32) + "\n")
    path.chmod(0o644)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, default=Path(".mqtt-local"))
    parser.add_argument("--add-ingestion-password", action="store_true")
    args = parser.parse_args()
    if args.add_ingestion_password:
        try:
            write_password(args.directory / "ingestion-password")
        except (FileExistsError, FileNotFoundError):
            parser.exit(1, "Use um diretório TLS existente e sem senha de ingestão.\n")
    else:
        generate(args.directory)
