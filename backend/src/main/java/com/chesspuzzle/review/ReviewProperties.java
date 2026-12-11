package com.chesspuzzle.review;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * engines: 대국 분석 전용 엔진 수 (0 = CPU 코어 수에 맞춤, 최대 8). 채점용 풀(engine.pool-size)과 따로 둔다.
 * timeMs: 포지션 하나의 시간 상한 — 분석량은 노드 한도로 정해지고, 이 값은 엔진이 멈췄을 때를 위한 안전장치.
 *   엔진을 코어 수만큼 돌려 느려져도 노드 한도에 먼저 닿도록 채점(1초)보다 넉넉히 둔다 → 같은 대국은 같은 결과.
 * quickNodes: "빠른 분석"의 노드 한도 (보통 분석은 engine.analysis-nodes).
 * maxQueued: 기다리는 분석 작업 수 상한 (넘으면 503). keepMinutes: 끝난 분석 결과를 메모리에 두는 시간.
 * cacheDir: 엔진 분석 결과를 저장하는 폴더 (비우면 저장 안 함). cacheMaxFiles: 넘으면 오래된 것부터 지움.
 */
@ConfigurationProperties(prefix = "review")
public record ReviewProperties(int engines, int maxQueued, int keepMinutes, long timeMs, long quickNodes,
                               String cacheDir, int cacheMaxFiles) {
    /** engines가 0일 때 쓰는 엔진 수 상한 (엔진 하나가 메모리 100MB 안팎). */
    static final int MAX_AUTO_ENGINES = 8;

    public int engineCount() {
        return engines > 0 ? engines : Math.max(1, Math.min(MAX_AUTO_ENGINES, Runtime.getRuntime().availableProcessors()));
    }
}
