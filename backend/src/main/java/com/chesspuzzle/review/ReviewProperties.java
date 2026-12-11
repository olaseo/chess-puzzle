package com.chesspuzzle.review;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * workers: 한 대국을 분석할 때 동시에 쓰는 엔진 수 (엔진 풀 크기 이하). maxQueued: 기다리는 분석 작업 수 상한 (넘으면 503).
 * keepMinutes: 끝난 분석 결과를 메모리에 두는 시간.
 */
@ConfigurationProperties(prefix = "review")
public record ReviewProperties(int workers, int maxQueued, int keepMinutes) {
}
