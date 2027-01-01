"""End-to-end test of the running stack. Needs Docker and Python 3.12 or later.

python infra/smoke/smoke.py

It starts the stack if needed, then stops and restarts single services to test failures.
It creates its own test users. Apart from them, it never deletes data.
"""

import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from collections.abc import Callable
from pathlib import Path

from user import User

ROOT = Path(__file__).parents[2]
CORE = "http://127.0.0.1:8080"
TIMEOUT_SECONDS = 180


def compose(*args: str, check: bool = True) -> str:
    result = subprocess.run(
        ["docker", "compose", *args], cwd=ROOT, capture_output=True, text=True, encoding="utf-8"
    )
    if check and result.returncode:
        raise AssertionError(f"docker compose {' '.join(args)} failed:\n{result.stderr[-2000:]}")
    return result.stdout


def get(path: str, headers: dict[str, str] | None = None) -> tuple[int, str]:
    return send("GET", path, headers)


def send(
    method: str, path: str, headers: dict[str, str] | None = None, body: object = None
) -> tuple[int, str]:
    request = urllib.request.Request(
        CORE + path,
        method=method,
        data=None if body is None else json.dumps(body).encode(),
        headers={"Content-Type": "application/json"} | (headers or {}),
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode()


def call(user: User, method: str, path: str, body: object = None) -> tuple[int, dict]:
    headers = {"Authorization": f"Bearer {user.tokens['access_token']}"}
    status, text = send(method, path, headers, body)
    return status, json.loads(text)


def sql(database: str, query: str) -> str:
    return compose(
        "exec", "-T", "postgres", "psql", "-U", "postgres", "-d", database, "-Atc", query
    ).strip()


def components() -> dict[str, str]:
    status, body = get("/api/v1/system/info")
    assert status == 200, f"system info returned {status}"
    return json.loads(body)["components"]


def eventually(description: str, condition: Callable[[], bool]) -> None:
    deadline = time.monotonic() + TIMEOUT_SECONDS
    while time.monotonic() < deadline:
        try:
            if condition():
                return
        except (OSError, AssertionError):
            pass
        time.sleep(0.5)
    raise AssertionError(f"timed out waiting until {description}")


def everything_is_up() -> None:
    eventually("all components are up", lambda: components() == {"database": "up", "ai": "up"})
    eventually("Keycloak is up", keycloak_is_up)


def keycloak_is_up() -> bool:
    url = "http://localhost:8081/realms/lifepilot/.well-known/openid-configuration"
    with urllib.request.urlopen(url, timeout=5) as response:
        return response.status == 200


def ai_cannot_reach_the_database() -> None:
    address = compose("exec", "-T", "postgres", "hostname", "-i").split()[0]
    probe = """
import socket, sys
for target in sys.argv[1:]:
    host, port = target.rsplit(":", 1)
    try:
        socket.create_connection((host, int(port)), timeout=3).close()
        print("REACHED", target)
    except OSError:
        print("blocked", target)
"""
    # core:8080 is a positive control: it proves that the probe can connect at all.
    targets = ["core:8080", "postgres:5432", f"{address}:5432", "host.docker.internal:5432"]
    output = compose("exec", "-T", "ai", "python", "-c", probe, *targets).splitlines()
    assert output == [f"REACHED {targets[0]}", *(f"blocked {t}" for t in targets[1:])], output
    # Nothing that the AI service can reach may accept it as a user or as core.
    variables = compose("exec", "-T", "ai", "env")
    assert "PASSWORD" not in variables and "DB_URL" not in variables, "AI has database settings"


def one_trace_id_in_both_logs() -> None:
    trace_id = uuid.uuid4().hex
    get("/api/v1/system/info", {"traceparent": f"00-{trace_id}-00f067aa0ba902b7-01"})
    for service in ("core", "ai"):
        eventually(
            f"{service} logs trace {trace_id}",
            lambda service=service: trace_id in compose("logs", "--no-log-prefix", service),
        )


def secrets_stay_out_of_logs() -> None:
    canary = f"canary-{uuid.uuid4().hex}"
    request = urllib.request.Request(
        f"{CORE}/api/v1/{canary}?token={canary}",
        data=json.dumps({"note": canary}).encode(),
        headers={"Authorization": f"Bearer {canary}", "Content-Type": "application/json"},
    )
    try:
        urllib.request.urlopen(request, timeout=10)
    except urllib.error.HTTPError as error:
        assert error.code == 401, error.code
    # A later request reaching the log proves that the canary request was written too.
    one_trace_id_in_both_logs()
    assert canary not in compose("logs"), "a secret reached the logs"


def ai_outage_leaves_core_ready() -> None:
    compose("stop", "--timeout", "5", "ai")
    try:
        assert components() == {"database": "up", "ai": "down"}, components()
        assert get("/health/ready")[0] == 200
    finally:
        compose("start", "ai")
    everything_is_up()


def database_outage_makes_core_unready() -> None:
    compose("stop", "--timeout", "10", "postgres")
    try:
        eventually("core is not ready", lambda: get("/health/ready")[0] == 503)
        assert components()["database"] == "down"
        assert get("/health/live")[0] == 200
    finally:
        compose("start", "postgres")
    eventually("core is ready again", lambda: get("/health/ready")[0] == 200)


def ai_accepts_only_core() -> None:
    probe = """
import urllib.error, urllib.request
for path in ("/health/ready", "/v1/system/info"):
    try:
        print(urllib.request.urlopen("http://127.0.0.1:8000" + path, timeout=3).status)
    except urllib.error.HTTPError as error:
        print(error.code)
"""
    statuses = compose("exec", "-T", "ai", "python", "-c", probe).split()
    assert statuses == ["200", "401"], statuses
    # Core reports the AI service as up only if its signed call was accepted.
    assert components()["ai"] == "up"


def a_user_signs_up_exports_and_deletes() -> None:
    user = User()
    user.open_sign_up()
    user.submit_sign_up()
    assert not user.tokens, "signed in without a verified email"
    verified = f"SELECT email_verified FROM user_entity WHERE email = '{user.email}'"
    assert sql("keycloak", verified) == "f", "the account was not created as unverified"
    user.follow_verification_link()
    user.choose_password("password1234")
    assert user.page_says("password is not allowed"), "a common password was accepted"
    user.choose_password()
    assert user.tokens, "no tokens after verification"

    status, problem = call(user, "GET", "/api/v1/me")
    assert (status, problem["type"]) == (403, "urn:lifepilot:problem:registration-required")
    notice = json.loads(get("/api/v1/privacy/notices")[1])["notices"][0]
    registration = {"adultConfirmed": True, "noticeVersion": notice["version"], "language": "en"}
    status, account = call(user, "POST", "/api/v1/registration", registration)
    assert status == 201, (status, account)

    status, export = call(user, "POST", "/api/v1/me/export")
    assert status == 200, (status, export)
    assert export["data"]["account"]["email"] == user.email
    events = {entry["event"] for entry in export["data"]["sign-in-history"]}
    assert {"REGISTER", "VERIFY_EMAIL", "OPEN_SESSION"} <= events, events

    used = user.tokens["refresh_token"]
    assert user.refresh(used) == 200
    renewed = user.tokens["refresh_token"]
    assert user.refresh(used) == 400, "a refresh token worked twice"

    # Reusing a token may end the session, so sign in again as the app would.
    user.open_sign_in()
    user.submit_sign_in()
    secrets_used = [user.email, user.password, used, renewed, *user.tokens.values()]

    compose("stop", "--timeout", "10", "keycloak")
    try:
        status, deletion = call(user, "POST", "/api/v1/me/deletion", {"confirmed": True})
        assert status == 202, (status, deletion)
        assert call(user, "GET", "/api/v1/me")[0] == 401, "the account was not locked at once"
        job = f"SELECT count(*) FROM jobs WHERE user_id = '{account['id']}' AND attempts > 0"
        eventually("the deletion job was tried", lambda: sql("lifepilot", job) == "1")
    finally:
        compose("start", "keycloak")
    eventually("Keycloak is up again", keycloak_is_up)

    remaining = f"SELECT count(*) FROM jobs WHERE user_id = '{account['id']}'"
    eventually("the deletion is finished", lambda: sql("lifepilot", remaining) == "0")
    assert sql("keycloak", f"SELECT count(*) FROM user_entity WHERE email = '{user.email}'") == "0"
    for table, column in (
        ("users", "id"),
        ("consent_events", "user_id"),
        ("audit_events", "user_id"),
    ):
        rows = sql("lifepilot", f"SELECT count(*) FROM {table} WHERE {column} = '{account['id']}'")
        assert rows == "0", f"{table} still has data"
    copies = sql(
        "lifepilot",
        "SELECT string_agg(data_type, ',' ORDER BY data_type) FROM retained_records"
        f" WHERE user_id = '{account['id']}' AND erase_after > now() + interval '363 days'",
    )
    assert copies == "account,activity,consents", copies

    logs = compose("logs", "core", "ai", "keycloak")
    for secret in secrets_used:
        assert str(secret) not in logs or len(str(secret)) < 12, "personal data reached the logs"

    user.tokens = {}
    user.open_sign_in()
    user.submit_sign_in()
    assert not user.tokens, "signed in to a deleted account"


def main() -> int:
    compose("up", "--build", "--detach")
    failures = 0
    for check in (
        everything_is_up,
        ai_cannot_reach_the_database,
        one_trace_id_in_both_logs,
        secrets_stay_out_of_logs,
        ai_accepts_only_core,
        a_user_signs_up_exports_and_deletes,
        ai_outage_leaves_core_ready,
        database_outage_makes_core_unready,
    ):
        name = check.__name__.replace("_", " ")
        start = time.monotonic()
        try:
            check()
            print(f"PASS  {name} ({time.monotonic() - start:.1f}s)", flush=True)
        except Exception as error:
            failures += 1
            print(f"FAIL  {name}: {error}", flush=True)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
