package com.lifepilot.core.system.internal;

import com.lifepilot.core.system.SystemInfo;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SystemInfoController {

    private final DatabaseProbe database;
    private final AiServiceProbe ai;
    private final String version;

    SystemInfoController(DatabaseProbe database, AiServiceProbe ai, BuildProperties build) {
        this.database = database;
        this.ai = ai;
        this.version = build.getVersion();
    }

    @GetMapping("/api/v1/system/info")
    SystemInfo info() {
        return new SystemInfo(
                "core", version, new SystemInfo.Components(database.check(), ai.check()));
    }
}
