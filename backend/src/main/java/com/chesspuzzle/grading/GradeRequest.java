package com.chesspuzzle.grading;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * @param goal   생략 시 엔진이 추정
 * @param mateIn goal=MATE일 때 남은 수 (선택, 생략 시 엔진이 찾은 최단 메이트)
 * @param theme  연습 목표 전술 (선택)
 */
public record GradeRequest(
        @NotBlank String fen,
        @NotBlank String move,
        Goal goal,
        @Min(1) @Max(10) Integer mateIn,
        Theme theme) {
}
