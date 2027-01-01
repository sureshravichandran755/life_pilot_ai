"""HTTP application. The contract is contracts/openapi/ai.yaml."""

from importlib.metadata import version
from typing import Literal

from fastapi import APIRouter, Depends, FastAPI
from pydantic import BaseModel

from lifepilot_ai.core_auth import CoreAuth
from lifepilot_ai.errors import add_error_handlers
from lifepilot_ai.request_logging import RequestLogMiddleware, configure_logging


class Health(BaseModel):
    status: Literal["UP"] = "UP"


class SystemInfo(BaseModel):
    service: Literal["ai"] = "ai"
    version: str


def create_app(core_auth: CoreAuth | None = None) -> FastAPI:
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

    # Every endpoint except the health checks belongs here.
    internal = APIRouter(
        prefix="/v1", dependencies=[Depends(core_auth or CoreAuth.from_environment())]
    )

    @internal.get("/system/info")
    async def system_info() -> SystemInfo:
        return SystemInfo(version=service_version)

    app.include_router(internal)
    return app
