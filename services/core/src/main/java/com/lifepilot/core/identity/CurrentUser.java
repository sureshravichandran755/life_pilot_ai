package com.lifepilot.core.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * The registered, active user making the request. Use it as a controller parameter. It always comes
 * from the access token, so no endpoint needs a user ID from the client.
 */
public record CurrentUser(UUID id, String keycloakId, Instant createdAt, Instant signedInAt) {}
