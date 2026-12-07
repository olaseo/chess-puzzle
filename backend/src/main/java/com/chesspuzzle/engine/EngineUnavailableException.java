package com.chesspuzzle.engine;

/** 엔진을 쓸 수 없음 (풀 포화, 프로세스 시작 실패, 응답 없음) → HTTP 503. */
public class EngineUnavailableException extends RuntimeException {
    public EngineUnavailableException(String message) {
        super(message);
    }

    public EngineUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
