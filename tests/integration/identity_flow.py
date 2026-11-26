"""Exercise SMTP, Flyway, PostgreSQL and Spring Security through the local reverse proxy."""

import argparse
import http.cookiejar
import json
import os
from pathlib import Path
import re
import secrets
import time
import urllib.error
import urllib.request

import installation_checks


SESSION_HEADER = {"X-EletroMonitor-Session": "1"}


class Browser:
    def __init__(self, origin):
        self.origin = origin.rstrip("/")
        self.cookies = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(self.cookies)
        )
        self.token = None

    def call(self, method, path, status, body=None, *, bearer=None, headers=None):
        request_headers = {"Accept": "application/json", **(headers or {})}
        if bearer:
            request_headers["Authorization"] = f"Bearer {bearer}"
        payload = None
        if body is not None:
            payload = json.dumps(body).encode()
            request_headers["Content-Type"] = "application/json"
        request = urllib.request.Request(self.origin + path, payload, request_headers, method=method)
        try:
            response = self.opener.open(request, timeout=10)
        except urllib.error.HTTPError as exception:
            response = exception
        with response:
            assert response.status == status, f"{method} {path}: esperado {status}, recebido {response.status}"
            content = response.read()
            return json.loads(content) if content else None

    def auth(self, endpoint, status, body=None, **kwargs):
        return self.call("POST", f"/api/auth/{endpoint}", status, body, **kwargs)

    def organization(self, method, suffix, status, body=None):
        return self.call(method, "/api/organizations" + suffix, status, body, bearer=self.token)

    def login(self, email, password):
        self.token = self.auth("login", 200, {"email": email, "password": password})["accessToken"]
        return self.call("GET", "/api/auth/me", 200, bearer=self.token)

    def refresh_cookie(self):
        return next(cookie.value for cookie in self.cookies if cookie.name == "em_refresh")


def email_token(mailbox, email, page):
    for _ in range(20):
        inbox = mailbox.call("GET", "/api/v1/messages", 200)
        for message in inbox.get("messages") or []:
            if any(recipient["Address"] == email for recipient in message["To"]):
                detail = mailbox.call("GET", f"/api/v1/message/{message['ID']}", 200)
                match = re.search(rf"/{page}#([A-Za-z0-9_-]{{43}})", detail.get("Text", ""))
                if match:
                    return match.group(1)
        time.sleep(0.5)
    raise AssertionError(f"O Mailpit não recebeu a mensagem de {page}")


def register(browser, mailbox, email, display_name, password):
    browser.auth("register", 202, {"email": email})
    token = email_token(mailbox, email, "confirmar")
    confirmation = {"token": token, "displayName": display_name, "password": password}
    browser.auth("confirm", 204, confirmation)
    browser.auth("confirm", 400, confirmation)
    return browser.login(email.upper(), password)


def run(origin, mail_origin, mqtt_directory=None, mqtt_port=8883, ingest_mode="production", fault_container=None):
    anonymous = Browser(origin)
    alice = Browser(origin)
    beatriz = Browser(origin)
    mailbox = Browser(mail_origin)
    suffix = secrets.token_hex(5)
    first_email = f"alice-{suffix}@eletromonitor.test"
    second_email = f"beatriz-{suffix}@eletromonitor.test"
    password = secrets.token_urlsafe(24)
    new_password = secrets.token_urlsafe(24)

    assert anonymous.call("GET", "/api/health", 200) == {"status": "UP"}
    anonymous.organization("GET", "", 401)
    anonymous.auth("refresh", 403)
    anonymous.auth("logout", 403)
    anonymous.auth("refresh", 204, headers=SESSION_HEADER)
    anonymous.auth("login", 400, {"email": "invalid", "password": ""})

    first = register(alice, mailbox, first_email, "Alice de integração", password)
    second = register(beatriz, mailbox, second_email, "Beatriz de integração", password)
    assert first["email"] == first_email and first["superAdmin"] is False
    bad_token = alice.token.split(".")
    bad_token[2] = ("B" if bad_token[2].startswith("A") else "A") + bad_token[2][1:]
    anonymous.call("GET", "/api/auth/me", 401, bearer=".".join(bad_token))

    settings = {"name": "Escola de integração " + suffix, "timezone": "America/Sao_Paulo"}
    assert not alice.organization("GET", "", 200)
    alice.organization("POST", "", 400, {**settings, "timezone": "NAO/EXISTE"})
    org = alice.organization("POST", "", 201, settings)
    assert org["role"] == "ORGANIZATION_ADMIN"
    path = "/" + org["id"]
    alice.organization("GET", "?limit=101", 400)
    assert not beatriz.organization("GET", "", 200)
    beatriz.organization("GET", path, 404)
    beatriz.organization("PUT", path, 404, settings)
    beatriz.organization("GET", path + "/activity", 404)
    alice.organization("DELETE", path + "/members/" + first["id"], 409)
    member_path = path + "/members/" + second["id"]
    alice.organization("PUT", member_path, 400, {"role": 0})
    alice.organization("PUT", member_path, 204, {"role": "TEACHER"})
    assert beatriz.organization("GET", path, 200)["role"] == "TEACHER"
    beatriz.organization("GET", path + "/members", 403)
    beatriz.organization("PUT", path, 403, settings)
    beatriz.organization("PUT", member_path, 403, {"role": "ORGANIZATION_ADMIN"})
    assert alice.organization("PUT", path, 200, {**settings, "name": "Escola atualizada"})["name"] == "Escola atualizada"
    assert len(alice.organization("GET", path + "/members", 200)) == 2
    alice.organization("DELETE", member_path, 204)
    beatriz.organization("GET", path, 404)
    actions = {entry["action"] for entry in alice.organization("GET", path + "/activity", 200)}
    assert actions == {"ORGANIZATION_CREATED", "ORGANIZATION_UPDATED", "MEMBER_ROLE_TEACHER", "MEMBER_REMOVED"}
    installation_checks.run(alice, beatriz, path, second["id"], settings)
    if mqtt_directory is not None:
        import mqtt_flow
        mqtt_flow.run(alice, beatriz, path, second["id"], settings, mqtt_directory, mqtt_port, ingest_mode, fault_container)

    bootstrap_password = os.environ.get("AUTH_BOOTSTRAP_PASSWORD")
    if bootstrap_password:
        admin = Browser(origin)
        profile = admin.login(os.environ["AUTH_BOOTSTRAP_EMAIL"], bootstrap_password)
        assert profile["superAdmin"]
        assert admin.organization("GET", path, 200)["role"] == "SUPER_ADMIN"

    old_refresh = alice.refresh_cookie()
    alice.token = alice.auth("refresh", 200, headers=SESSION_HEADER)["accessToken"]
    assert old_refresh != alice.refresh_cookie()
    alice.call("GET", "/api/auth/me", 200, bearer=alice.token)
    anonymous.auth("refresh", 401, headers={**SESSION_HEADER, "Cookie": f"em_refresh={old_refresh}"})
    alice.auth("logout", 204, headers=SESSION_HEADER)
    alice.call("GET", "/api/auth/me", 401, bearer=alice.token)
    alice.auth("refresh", 204, headers=SESSION_HEADER)

    anonymous.auth("forgot-password", 202, {"email": second_email})
    reset = {"token": email_token(mailbox, second_email, "nova-senha"), "password": new_password}
    anonymous.auth("reset-password", 204, reset)
    anonymous.auth("reset-password", 400, reset)
    beatriz.call("GET", "/api/auth/me", 401, bearer=beatriz.token)
    beatriz.auth("refresh", 401, headers=SESSION_HEADER)
    beatriz.auth("login", 401, {"email": second_email, "password": password})
    assert beatriz.login(second_email, new_password)["id"] == second["id"]
    print("Cadastro, recuperação de senha, sessões, papéis, isolamento e auditoria verificados.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--origin", default="http://127.0.0.1:8080")
    parser.add_argument("--mailpit", default="http://127.0.0.1:8025")
    parser.add_argument("--mqtt-dir", type=Path)
    parser.add_argument("--mqtt-port", type=int, default=8883)
    parser.add_argument("--ingest-mode", choices=("production", "demo"), default="production")
    parser.add_argument("--fault-container", help="Contêiner PostgreSQL descartável para testar reentrega")
    options = parser.parse_args()
    run(options.origin, options.mailpit, options.mqtt_dir, options.mqtt_port, options.ingest_mode, options.fault_container)
