package com.chesspuzzle.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "engine")
public record EngineProperties(
        String path,
        int poolSize,
        long acquireTimeoutMs,
        long analysisTimeMs,
        int multiPv,
        int hashMb) {
}
