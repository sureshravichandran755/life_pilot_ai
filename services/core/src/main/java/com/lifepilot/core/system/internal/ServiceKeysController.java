package com.lifepilot.core.system.internal;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ServiceKeysController {

    private final ServiceTokens tokens;

    ServiceKeysController(ServiceTokens tokens) {
        this.tokens = tokens;
    }

    @GetMapping("/api/v1/system/service-keys")
    Map<String, Object> keys() {
        return tokens.publicKeys();
    }
}
