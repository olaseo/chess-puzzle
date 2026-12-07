package com.chesspuzzle.engine;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * analysisTimeMs: 분석 1회 시간 상한. analysisNodes: 분석 1회 탐색 노드 한도 (0이면 시간만).
 * 둘 다 주면 먼저 닿는 쪽에서 멈춘다 — 노드 한도에 먼저 닿으면 탐색량이 고정돼 같은 포지션은 같은 결과 (DECISIONS "채점 흔들림").
 */
@ConfigurationProperties(prefix = "engine")
public record EngineProperties(
        String path,
        int poolSize,
        long acquireTimeoutMs,
        long analysisTimeMs,
        int multiPv,
        int hashMb,
        long analysisNodes) {
}
