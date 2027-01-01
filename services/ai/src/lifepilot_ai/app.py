"""HTTP application. The contract is contracts/openapi/ai.yaml."""

from importlib.metadata import version
from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel

from lifepilot_ai.errors import add_error_handlers
from lifepilot_ai.request_logging import RequestLogMiddleware, configure_logging


class Health(BaseModel):
    status: Literal["UP"] = "UP"


class SystemInfo(BaseModel):
    service: Literal["ai"] = "ai"
    version: str


def create_app() -> FastAPI:
    configure_logging()
    service_version = version("lifepilot-ai")
    # The contract file is the source of truth, so no generated docs are served.
    app = FastAPI(title="LifePilot AI service API", version=service_version, openapi_url=None)
    add_error_handlers(app)
    app.add_middleware(RequestLogMiddleware)

    @app.get("/health/live")
    async def live() -> Health:
        return Health()

    @app.get("/health/ready")
    async def ready() -> Health:
        return Health()

    @app.get("/v1/system/info")
    async def system_info() -> SystemInfo:
        return SystemInfo(version=service_version)

    return app
