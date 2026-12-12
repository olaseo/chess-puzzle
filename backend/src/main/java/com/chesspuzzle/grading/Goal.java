package com.chesspuzzle.grading;

public enum Goal {
    /** N수 메이트 */
    MATE,
    /** 기물 이득 */
    WIN_MATERIAL,
    /** 목표 모름: 최선수에 가까운가 */
    BEST,
    /** 우세 지키기 (대국 분석의 마무리 연습): 최선이 아니어도 기대 승률을 지키면 된다 */
    CONVERT
}
