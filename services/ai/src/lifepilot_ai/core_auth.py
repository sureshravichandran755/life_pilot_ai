"""Accepts calls from core only. Core signs a token that lasts 60 seconds (ADR 0003)."""

import logging
import os
from http import HTTPStatus

import jwt
from fastapi import HTTPException, Request
from jwt import PyJWKClient

log = logging.getLogger(__name__)

ISSUER = "lifepilot-core"
AUDIENCE = "lifepilot-ai"


class CoreAuth:
    """Use as a dependency. Not async, so fetching the keys does not block other requests."""

    def __init__(self, keys: PyJWKClient) -> None:
        self._keys = keys

    @classmethod
    def from_environment(cls) -> "CoreAuth":
        url = os.environ.get(
            "LIFEPILOT_CORE_KEYS_URL", "http://localhost:8080/api/v1/system/service-keys"
        )
        # Keys are cached. An unknown key ID triggers a new fetch, for example after core restarts.
        return cls(PyJWKClient(url, timeout=1.5))

    def __call__(self, request: Request) -> None:
        scheme, _, token = request.headers.get("authorization", "").partition(" ")
        if scheme.lower() != "bearer":
            raise HTTPException(HTTPStatus.UNAUTHORIZED)
        try:
            jwt.decode(
                token,
                self._keys.get_signing_key_from_jwt(token),
                algorithms=["ES256"],
                audience=AUDIENCE,
                issuer=ISSUER,
                options={"require": ["exp", "iat", "iss", "aud"]},
                leeway=5,
            )
        except jwt.PyJWTError as error:
            # The message could repeat parts of the token, so only the type is logged.
            log.warning("core token refused: %s", type(error).__name__)
            raise HTTPException(HTTPStatus.UNAUTHORIZED) from None
