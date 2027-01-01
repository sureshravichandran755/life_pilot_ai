package com.lifepilot.core.system;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * An expected failure, returned as RFC 9457 problem details. The types are listed in
 * contracts/openapi/core.yaml. Never put personal data in the title or properties.
 */
public class ProblemException extends RuntimeException {

    private final HttpStatus status;
    private final String type;
    private final String title;
    private final Map<String, Object> properties;
    private final HttpHeaders headers = new HttpHeaders();

    public ProblemException(HttpStatus status, String type, String title) {
        this(status, type, title, Map.of());
    }

    public ProblemException(
            HttpStatus status, String type, String title, Map<String, Object> properties) {
        super(type);
        this.status = status;
        this.type = type;
        this.title = title;
        this.properties = Map.copyOf(properties);
    }

    public static ProblemException unauthenticated() {
        return new ProblemException(
                        HttpStatus.UNAUTHORIZED, "unauthenticated", "Sign in to continue")
                .withHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    }

    public static ProblemException temporarilyUnavailable() {
        return new ProblemException(
                HttpStatus.SERVICE_UNAVAILABLE, "temporarily-unavailable", "Try again later");
    }

    public ProblemException withHeader(String name, String value) {
        headers.set(name, value);
        return this;
    }

    public HttpStatus status() {
        return status;
    }

    public String type() {
        return type;
    }

    public String title() {
        return title;
    }

    public Map<String, Object> properties() {
        return properties;
    }

    public HttpHeaders headers() {
        return headers;
    }
}
