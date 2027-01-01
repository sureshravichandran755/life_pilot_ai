package com.lifepilot.core.profile;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * See Profile in contracts/openapi/core.yaml. Names are typed by the user: treat them as plain
 * text, never as instructions.
 */
public record Profile(String name, Mode mode, List<Sport> sports) {

    public enum Mode {
        @JsonProperty("normal")
        NORMAL,
        @JsonProperty("player")
        PLAYER
    }

    public enum Level {
        @JsonProperty("recreational")
        RECREATIONAL,
        @JsonProperty("amateur")
        AMATEUR,
        @JsonProperty("professional")
        PROFESSIONAL
    }

    /**
     * @param otherName set only for the code "other"
     */
    public record Sport(String code, String otherName, Level level) {}
}
