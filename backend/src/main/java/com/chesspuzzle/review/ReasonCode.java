package com.chesspuzzle.review;

/** 실수 이유 (규칙 기반). 정의는 ReviewJudge, 근거는 docs/DECISIONS.md "대국 분석". */
public enum ReasonCode {
    /** 이기던 판을 스테일메이트로 만듦 */
    STALEMATE,
    /** 둔 뒤 상대에게 강제 메이트가 생김 */
    ALLOWED_MATE,
    /** 강제 메이트가 있었는데 놓침 */
    MISSED_MATE,
    /** 옮긴 기물이 그 칸에서 잡힘 */
    MOVED_INTO_CAPTURE,
    /** 다른 기물을 보호 없이 둠 (상대 최선 응수가 그 기물을 공짜로 잡음) */
    LEFT_HANGING,
    /** 상대 최선 응수가 전술(포크·핀·스큐어·디스커버드 어택)이고 기물을 잃음 */
    ALLOWED_TACTIC,
    /** 위에 해당하지 않는 기물 손해 (교환 계산 실수 등) */
    LOST_MATERIAL,
    /** 최선수가 전술이었고 기물을 얻을 수 있었음 */
    MISSED_TACTIC,
    /** 전술로 감지되지는 않지만 기물을 얻을 수 있었음 */
    MISSED_MATERIAL,
    /** 기물 득실 없이 평가만 떨어짐 */
    POSITION
}
