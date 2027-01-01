package com.lifepilot.core.jobs.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param lease how long one attempt may take before another instance may try the job
 * @param firstRetry delay after the first failure. It doubles each time, up to {@code maxRetry}.
 */
@ConfigurationProperties("lifepilot.jobs")
record JobProperties(
        Duration pollInterval,
        Duration lease,
        Duration firstRetry,
        Duration maxRetry,
        int maxAttempts) {}
