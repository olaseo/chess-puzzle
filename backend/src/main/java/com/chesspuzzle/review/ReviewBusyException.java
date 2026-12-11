package com.chesspuzzle.review;

/** 기다리는 분석 작업이 너무 많음 → 503 REVIEW_BUSY */
public class ReviewBusyException extends RuntimeException {
    public ReviewBusyException(String message) {
        super(message);
    }
}
