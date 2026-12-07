package com.chesspuzzle.recognizer;

/** 인식 서버에 연결할 수 없거나(꺼짐·시간 초과) 서버 내부 오류로 답한 경우. */
public class RecognizerUnavailableException extends RuntimeException {
    private final boolean upstreamError;

    public RecognizerUnavailableException(String message, boolean upstreamError, Throwable cause) {
        super(message, cause);
        this.upstreamError = upstreamError;
    }

    /** true: 인식 서버가 5xx로 답함 (502), false: 연결 실패·시간 초과 (503) */
    public boolean isUpstreamError() {
        return upstreamError;
    }
}
