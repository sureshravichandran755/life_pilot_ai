import json
import logging
from collections.abc import Iterator
from datetime import UTC, datetime, timedelta
from pathlib import Path

import jwt
import pytest
import yaml
from cryptography.hazmat.primitives.asymmetric import ec
from fastapi import FastAPI
from fastapi.testclient import TestClient
from jwt import PyJWK, PyJWKClient
from jwt.algorithms import ECAlgorithm
from openapi_spec_validator import validate

from lifepilot_ai.app import create_app
from lifepilot_ai.core_auth import CoreAuth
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


class CoreKeys(PyJWKClient):
    """Returns core's public key without a network call."""

    def __init__(self) -> None:
        super().__init__("http://core.test/keys")
        self.private = ec.generate_private_key(ec.SECP256R1())

    def get_signing_key_from_jwt(self, token: str | bytes) -> PyJWK:
        jwt.get_unverified_header(token)
        public = ECAlgorithm.to_jwk(self.private.public_key(), as_dict=True)
        return PyJWK.from_dict(public, algorithm="ES256")


CORE_KEYS = CoreKeys()


def core_token(
    key: ec.EllipticCurvePrivateKey = CORE_KEYS.private, **changes: object
) -> dict[str, str]:
    now = datetime.now(UTC)
    claims: dict[str, object] = {
        "iss": "lifepilot-core",
        "aud": "lifepilot-ai",
        "iat": now,
        "exp": now + timedelta(seconds=60),
    }
    claims = {name: value for name, value in (claims | changes).items() if value is not None}
    return {"Authorization": "Bearer " + jwt.encode(claims, key, algorithm="ES256")}


@pytest.fixture
def app() -> FastAPI:
    return create_app(CoreAuth(CORE_KEYS))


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
    response = client.get("/v1/system/info", headers=core_token())
    assert response.json() == {"service": "ai", "version": "0.1.0"}


@pytest.mark.parametrize(
    "headers",
    [
        {},
        {"Authorization": "Basic canary"},
        {"Authorization": "Bearer canary"},
        core_token(key=ec.generate_private_key(ec.SECP256R1())),
        core_token(iss="someone-else"),
        core_token(aud="lifepilot-api"),
        core_token(aud=None),
        core_token(exp=datetime.now(UTC) - timedelta(seconds=10)),
        core_token(exp=None),
    ],
    ids=[
        "no token",
        "wrong scheme",
        "not a token",
        "wrong key",
        "wrong issuer",
        "wrong audience",
        "no audience",
        "expired",
        "no expiry",
    ],
)
def test_calls_without_a_valid_core_token_are_refused(
    client: TestClient, logs: LogLines, headers: dict[str, str]
) -> None:
    response = client.get("/v1/system/info", headers=headers)
    assert response.status_code == 401
    assert response.headers["content-type"] == "application/problem+json"
    assert "canary" not in response.text + "".join(logs.lines)


def test_every_endpoint_except_health_needs_a_core_token(app: FastAPI) -> None:
    client = TestClient(app)
    for path, operations in app.openapi()["paths"].items():
        for method in operations:
            status = client.request(method, path).status_code
            assert status == (200 if path.startswith("/health/") else 401), path


def test_request_log_uses_the_callers_trace_id(client: TestClient, logs: LogLines) -> None:
    trace = {"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"}
    client.get("/v1/system/info", headers=trace | core_token())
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
