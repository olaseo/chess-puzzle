package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Theme;

/**
 * 테마 연습 종류 (docs/DECISIONS.md "메이트 연습 모드"). 채점 theme({@link Theme}, 전술 감지 대상)과 분리한다:
 * 전술 5개는 같은 이름의 theme으로 첫 수를 채점하고, MATE는 대응 theme 없이 goal=MATE·mateIn으로만 채점한다.
 * API 쿼리 이름은 하위 호환으로 {@code theme} 그대로 (docs/API.md "GET /api/puzzles/random").
 */
public enum PracticeKind {
    FORK(Theme.FORK),
    PIN(Theme.PIN),
    SKEWER(Theme.SKEWER),
    DISCOVERED_ATTACK(Theme.DISCOVERED_ATTACK),
    HANGING_PIECE(Theme.HANGING_PIECE),
    /** 메이트 연습 (Lichess mateIn1~4). 채점 theme 없음 */
    MATE(null);

    private final Theme theme;

    PracticeKind(Theme theme) {
        this.theme = theme;
    }

    /** 첫 수 채점 요청에 넣을 theme. MATE면 null */
    public Theme theme() {
        return theme;
    }
}
