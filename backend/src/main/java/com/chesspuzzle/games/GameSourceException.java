package com.chesspuzzle.games;

/** 대국을 불러오지 못함. kind에 따라 HTTP 상태가 정해진다 (web/ApiExceptionHandler). */
public class GameSourceException extends RuntimeException {
    public enum Kind {
        /** 아이디 형식 오류·지원하지 않는 값 → 400 */
        BAD_REQUEST,
        /** 그 사이트에 없는 아이디 → 404 */
        USER_NOT_FOUND,
        /** 사이트가 요청 제한(429)을 걸었음 → 503 */
        RATE_LIMITED,
        /** 사이트에 연결할 수 없거나 응답이 너무 늦음 → 503 */
        UNAVAILABLE,
        /** 사이트가 오류 응답·해석할 수 없는 응답을 줌 → 502 */
        UPSTREAM_ERROR
    }

    private final Kind kind;

    public GameSourceException(Kind kind, String message) {
        this(kind, message, null);
    }

    public GameSourceException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
