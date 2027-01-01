"""End-to-end test of the running stack. Needs Docker and Python 3.12 or later.

python infra/smoke/smoke.py

It starts the stack if needed, then stops and restarts single services to test failures.
It never deletes data.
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

ROOT = Path(__file__).parents[2]
CORE = "http://127.0.0.1:8080"
TIMEOUT_SECONDS = 90


def compose(*args: str, check: bool = True) -> str:
    result = subprocess.run(
        ["docker", "compose", *args], cwd=ROOT, capture_output=True, text=True, encoding="utf-8"
    )
    if check and result.returncode:
        raise AssertionError(f"docker compose {' '.join(args)} failed:\n{result.stderr[-2000:]}")
    return result.stdout


def get(path: str, headers: dict[str, str] | None = None) -> tuple[int, str]:
    request = urllib.request.Request(CORE + path, headers=headers or {})
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            return response.status, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode()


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
        assert error.code == 404, error.code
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


def main() -> int:
    compose("up", "--build", "--detach")
    failures = 0
    for check in (
        everything_is_up,
        ai_cannot_reach_the_database,
        one_trace_id_in_both_logs,
        secrets_stay_out_of_logs,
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
