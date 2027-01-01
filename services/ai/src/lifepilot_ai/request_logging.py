"""JSON logs, one line per request, with the trace ID received from core."""

import json
import logging
import time
import traceback
from datetime import UTC, datetime

from fastapi.responses import JSONResponse
from opentelemetry import trace
from opentelemetry.propagate import extract
from opentelemetry.sdk.trace import TracerProvider
from starlette.types import ASGIApp, Message, Receive, Scope, Send

log = logging.getLogger(__name__)
# Spans are only used for trace IDs until a monitoring backend is chosen.
_tracer = TracerProvider().get_tracer(__name__)


class JsonFormatter(logging.Formatter):
    """Field names match core's logs."""

    def format(self, record: logging.LogRecord) -> str:
        line: dict[str, object] = {
            "@timestamp": datetime.fromtimestamp(record.created, UTC).isoformat(),
            "level": record.levelname,
            "logger_name": record.name,
            "message": record.getMessage(),
        }
        context = trace.get_current_span().get_span_context()
        if context.is_valid:
            line["traceId"] = trace.format_trace_id(context.trace_id)
            line["spanId"] = trace.format_span_id(context.span_id)
        line.update(getattr(record, "fields", {}))
        return json.dumps(line)


def configure_logging() -> None:
    handler = logging.StreamHandler()
    handler.setFormatter(JsonFormatter())
    logging.basicConfig(level=logging.INFO, handlers=[handler], force=True)


class RequestLogMiddleware:
    """Logs the method, route pattern, status and duration.

    Headers, query strings, bodies and raw paths can hold personal data, so they are never logged.
    """

    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        headers = {k.decode("latin-1"): v.decode("latin-1") for k, v in scope["headers"]}
        status = 500
        started = False

        async def send_and_record(message: Message) -> None:
            nonlocal status, started
            if message["type"] == "http.response.start":
                status = message["status"]
                started = True
            await send(message)

        start = time.perf_counter()
        with _tracer.start_as_current_span("request", context=extract(headers)):
            try:
                await self.app(scope, receive, send_and_record)
            except Exception as exc:
                # The message may contain user data, so only the type and location are logged.
                last = traceback.extract_tb(exc.__traceback__)[-1]
                log.error(
                    "unhandled exception",
                    extra={
                        "fields": {
                            "exception": type(exc).__name__,
                            "at": f"{last.name}:{last.lineno}",
                        }
                    },
                )
                if started:
                    raise RuntimeError("response failed after it started") from None
                response = JSONResponse(
                    {"title": "Internal Server Error", "status": 500},
                    status_code=500,
                    media_type="application/problem+json",
                )
                await response(scope, receive, send_and_record)
            finally:
                route = scope.get("route")
                log.info(
                    "request completed",
                    extra={
                        "fields": {
                            "method": scope["method"],
                            "route": getattr(route, "path", "unmatched"),
                            "status": status,
                            "durationMs": round((time.perf_counter() - start) * 1000),
                        }
                    },
                )
