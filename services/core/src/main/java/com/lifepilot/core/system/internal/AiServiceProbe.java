package com.lifepilot.core.system.internal;

import com.lifepilot.core.system.ComponentState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class AiServiceProbe {

    private static final Logger log = LoggerFactory.getLogger(AiServiceProbe.class);

    private final RestClient client;

    // The injected builder is instrumented, so the trace ID is passed to the AI service.
    AiServiceProbe(RestClient.Builder builder, AiServiceProperties properties) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.client =
                builder.baseUrl(properties.baseUrl().toString())
                        .requestFactory(requestFactory)
                        .build();
    }

    ComponentState check() {
        try {
            client.get().uri("/health/ready").retrieve().toBodilessEntity();
            return ComponentState.UP;
        } catch (RestClientException e) {
            log.warn("AI service is unavailable: {}", e.getClass().getSimpleName());
            return ComponentState.DOWN;
        }
    }
}
