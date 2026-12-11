package com.chesspuzzle.games;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 대국을 불러올 공개 API 위치와 시간 제한. 두 사이트 모두 공개 대국은 키 없이 읽을 수 있다.
 * userAgent: Lichess는 User-Agent가 없거나 curl 기본값이면 404를 준다 (2026-12-11 확인) — 개인 정보 없는 고정 값을 보낸다.
 */
@ConfigurationProperties(prefix = "games")
public record GameImportProperties(
        String lichessUrl,
        String chesscomUrl,
        String userAgent,
        long connectTimeoutMs,
        long readTimeoutMs,
        int maxGames) {
}
