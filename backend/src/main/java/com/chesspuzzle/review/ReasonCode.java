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
    /** 이기는 형세: 기물이 앞서는데 같은 값 교환을 피함 */
    WINNING_AVOIDED_TRADE,
    /** 이기는 형세: 최선은 잡지 않는 수였는데 더 잡으러 감 */
    WINNING_GREED,
    /** 이기는 형세: 체크를 걸었지만 최선은 체크가 아니었음 */
    WINNING_CHECK,
    /** 이기는 형세: 상대 최선 응수가 체크 (반격을 줌) */
    WINNING_COUNTERPLAY,
    /** 이기는 엔드게임: 최선이 킹 전진·통과한 폰 전진이었음 */
    WINNING_ENDGAME,
    /** 이기는 형세에서 우세를 줄임 (위에 해당 없음) */
    WINNING_SLIP,
    /** 형세 실수 — 엔드게임: 최선이 킹 한 칸 이동(방향 무관)이었는데 다른 기물·폰을 둠 */
    POSITION_KING_ACTIVITY,
    /** 형세 실수 — 엔드게임: 킹을 옮겼지만 최선은 다른 칸으로 가는 킹 이동 */
    POSITION_KING_SQUARE,
    /** 형세 실수: 최선이 내 통과한 폰 전진 */
    POSITION_PASSER_PUSH,
    /** 형세 실수: 둔 뒤 상대 최선 응수가 상대 통과한 폰 전진 */
    POSITION_PASSER_STOP,
    /** 형세 실수: 둔 뒤 상대 최선 응수가 체크 */
    POSITION_CHECK,
    /** 형세 실수: 같은 칸을 다른 기물로 잡는 것이 최선 */
    POSITION_RECAPTURE,
    /** 형세 실수: 조용한 상대 최선 응수가 기물·메이트를 위협 (한 수 쉰 포지션을 엔진으로 확인) */
    POSITION_THREAT_ALLOWED,
    /** 형세 실수: 조용한 최선수가 기물·메이트를 위협하는 수였음 (같은 방법) */
    POSITION_THREAT_MISSED,
    /** 형세 실수: 엔진 수순에서 1점(대개 폰 하나) 손해 */
    POSITION_PAWN_LOST,
    /** 형세 실수: 최선 수순에서 1점(대개 폰 하나)을 더 얻을 수 있었음 */
    POSITION_PAWN_MISSED,
    /** 형세 실수: 둔 뒤 수순에서만 내 킹이 캐슬링 전에 움직임 */
    POSITION_CASTLING_LOST,
    /** 형세 실수: 최선 수순에서만 상대 킹이 캐슬링 전에 움직임 */
    POSITION_CASTLING_DENIED,
    /** 형세 실수: 둔 수가 같은 값의 기물을 맞바꾸게 함 */
    POSITION_TRADE,
    /** 형세 실수: 최선이 d·e 폰을 중앙으로 미는 수 */
    POSITION_CENTER_PUSH,
    /** 형세 실수: 상대 최선 응수가 d·e 폰을 중앙으로 미는 수 */
    POSITION_CENTER_ALLOWED,
    /** 형세 실수(오프닝): 최선이 기물 전개·캐슬링이었는데 다른 수를 둠 */
    POSITION_DEVELOPMENT,
    /** 형세 실수: 최선이 룩을 내 폰이 없는 줄로 옮기는 수 */
    POSITION_ROOK_FILE,
    /** 기물 득실 없이 평가만 떨어짐 (위 세부 이유에 해당 없음) */
    POSITION
}
