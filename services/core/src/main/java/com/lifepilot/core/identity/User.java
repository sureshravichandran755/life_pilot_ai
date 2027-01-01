package com.lifepilot.core.identity;

import java.time.Instant;
import java.util.UUID;

public record User(UUID id, boolean active, Instant createdAt) {}
