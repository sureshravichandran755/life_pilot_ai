package com.lifepilot.core.system;

import com.fasterxml.jackson.annotation.JsonValue;

public enum ComponentState {
    UP("up"),
    DOWN("down");

    private final String value;

    ComponentState(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }
}
