"""Starts the service."""

import uvicorn

from lifepilot_ai.app import create_app

if __name__ == "__main__":
    # Listens on all interfaces inside its container. Compose publishes no port for it.
    # Our own JSON logs replace uvicorn's, whose access log would include raw paths.
    uvicorn.run(create_app(), host="0.0.0.0", port=8000, log_config=None, access_log=False)  # noqa: S104
