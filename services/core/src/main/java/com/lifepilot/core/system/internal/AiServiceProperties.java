package com.lifepilot.core.system.internal;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("lifepilot.ai")
record AiServiceProperties(URI baseUrl, Duration connectTimeout, Duration readTimeout) {}
