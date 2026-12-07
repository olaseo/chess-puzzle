package com.chesspuzzle.recognizer;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 인식 서버(recognizer/) 위치와 시간 제한. url은 환경 변수 RECOGNIZER_URL로도 바꿀 수 있다. */
@ConfigurationProperties(prefix = "recognizer")
public record RecognizerProperties(
        String url,
        long connectTimeoutMs,
        long readTimeoutMs) {
}
