package com.lifepilot.core.system;

/** Response of {@code GET /api/v1/system/info}. See contracts/openapi/core.yaml. */
public record SystemInfo(String service, String version, Components components) {

    public record Components(ComponentState database, ComponentState ai) {}
}
