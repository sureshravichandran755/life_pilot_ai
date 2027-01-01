import json
import logging
from collections.abc import Iterator
from pathlib import Path

import pytest
import yaml
from fastapi import FastAPI
from fastapi.testclient import TestClient
from openapi_spec_validator import validate

from lifepilot_ai.app import create_app
from lifepilot_ai.request_logging import JsonFormatter

CONTRACTS = Path(__file__).parents[3] / "contracts" / "openapi"
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"


class LogLines(logging.Handler):
    def __init__(self) -> None:
        super().__init__()
        self.setFormatter(JsonFormatter())
        self.lines: list[str] = []

    def emit(self, record: logging.LogRecord) -> None:
        self.lines.append(self.format(record))


@pytest.fixture
def app() -> FastAPI:
    return create_app()


@pytest.fixture
def client(app: FastAPI) -> TestClient:
    return TestClient(app)


@pytest.fixture
def logs(app: FastAPI) -> Iterator[LogLines]:
    handler = LogLines()
    logger = logging.getLogger("lifepilot_ai")
    logger.addHandler(handler)
    yield handler
    logger.removeHandler(handler)


@pytest.mark.parametrize("name", ["core.yaml", "ai.yaml"])
def test_contracts_are_valid_openapi(name: str) -> None:
    validate(yaml.safe_load((CONTRACTS / name).read_text(encoding="utf-8")))


def test_endpoints_match_the_contract(app: FastAPI) -> None:
    contract = yaml.safe_load((CONTRACTS / "ai.yaml").read_text(encoding="utf-8"))
    in_contract = {(path, method) for path, ops in contract["paths"].items() for method in ops}
    in_code = {(path, method) for path, ops in app.openapi()["paths"].items() for method in ops}
    assert in_code == in_contract


@pytest.mark.parametrize("path", ["/health/live", "/health/ready"])
def test_health(client: TestClient, path: str) -> None:
    response = client.get(path)
    assert (response.status_code, response.json()) == (200, {"status": "UP"})


def test_system_info(client: TestClient) -> None:
    assert client.get("/v1/system/info").json() == {"service": "ai", "version": "0.1.0"}


def test_request_log_uses_the_callers_trace_id(client: TestClient, logs: LogLines) -> None:
    client.get("/v1/system/info", headers={"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"})
    (line,) = [json.loads(entry) for entry in logs.lines]
    assert line["traceId"] == TRACE_ID
    assert (line["route"], line["status"]) == ("/v1/system/info", 200)


def test_logs_never_contain_request_data(client: TestClient, logs: LogLines) -> None:
    client.post(
        "/v1/canary-path?token=canary-query",
        headers={"Authorization": "Bearer canary-header"},
        json={"note": "canary-body"},
    )
    assert logs.lines
    assert "canary" not in "".join(logs.lines)


def test_unknown_path_returns_problem_details(client: TestClient) -> None:
    response = client.get("/missing")
    assert response.status_code == 404
    assert response.headers["content-type"] == "application/problem+json"


def test_unexpected_errors_hide_their_message(app: FastAPI, logs: LogLines) -> None:
    @app.get("/boom")
    async def boom() -> None:
        raise ValueError("canary-message")

    response = TestClient(app).get("/boom")
    assert response.status_code == 500
    assert response.headers["content-type"] == "application/problem+json"
    assert "canary" not in response.text + "".join(logs.lines)


def test_validation_errors_do_not_repeat_the_input(app: FastAPI) -> None:
    @app.get("/number")
    async def number(value: int) -> int:
        return value

    response = TestClient(app).get("/number", params={"value": "canary"})
    assert response.status_code == 422
    assert "canary" not in response.text
