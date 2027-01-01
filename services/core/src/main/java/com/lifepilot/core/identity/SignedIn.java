package com.lifepilot.core.identity;

import java.time.Instant;

/**
 * Holder of a valid access token, who may not be registered yet. Use it as a controller parameter.
 *
 * @param signedInAt when the user last entered their password
 */
public record SignedIn(String keycloakId, Instant signedInAt) {}
