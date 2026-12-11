package com.chesspuzzle.review;

/** 아직 끝나지 않았거나 실패한 분석을 요약에 넣으려 함 → 409 REVIEW_NOT_READY */
public class ReviewNotReadyException extends RuntimeException {
    public ReviewNotReadyException(String id, String status) {
        super("끝난 분석만 묶을 수 있습니다: " + id + " (" + status + ")");
    }
}
