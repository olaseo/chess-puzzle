package com.chesspuzzle.grading;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * @param goal      생략 시 엔진이 추정
 * @param mateIn    goal=MATE일 때 남은 수 (선택, 생략 시 엔진이 찾은 최단 메이트)
 * @param theme     연습 목표 전술 (선택)
 * @param movesLeft 이 수를 포함해 남은 내 수 (선택). MATE 아닌 목표에서 2 이상이면 응수를 주고 이어 감 (테마 연습)
 */
public record GradeRequest(
        @NotBlank String fen,
        @NotBlank String move,
        Goal goal,
        @Min(1) @Max(10) Integer mateIn,
        Theme theme,
        @Min(1) @Max(10) Integer movesLeft) {

    public GradeRequest(String fen, String move, Goal goal, Integer mateIn, Theme theme) {
        this(fen, move, goal, mateIn, theme, null);
    }
}
