package com.chesspuzzle.grading;

public enum Verdict {
    /** 결과 OK + (theme 지정 시) 목표 전술 사용 + 최선과 같은 수준 */
    CORRECT,
    /** 결과 OK지만 다른 방법 (목표 전술 미사용, 또는 득실이 최선보다 조금 적음) */
    ACCEPTED,
    /** 결과 미달 */
    WRONG
}
