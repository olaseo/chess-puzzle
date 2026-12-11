package com.chesspuzzle.review;

/** 없는(또는 보관 시간이 지난) 분석 id → 404 REVIEW_NOT_FOUND */
public class ReviewNotFoundException extends RuntimeException {
    public ReviewNotFoundException(String id) {
        super("분석 작업을 찾을 수 없습니다: " + id);
    }
}
