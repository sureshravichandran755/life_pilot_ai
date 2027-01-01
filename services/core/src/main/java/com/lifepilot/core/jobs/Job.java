package com.lifepilot.core.jobs;

import java.util.Map;
import java.util.UUID;

/** The payload holds IDs and settings only, never personal content. */
public record Job(UUID userId, Map<String, String> payload) {}
