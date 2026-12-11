package com.chesspuzzle.review;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 여러 대국 요약 요청: 끝난 분석의 id와 그 대국에서 볼 색. 순서가 응답의 대국 번호가 된다. */
public record ReviewSummaryRequest(@NotEmpty @Size(max = ReviewSummaryRequest.MAX_GAMES) List<@Valid Item> items) {
    public static final int MAX_GAMES = 50;

    public record Item(@NotBlank String id, @NotBlank @Pattern(regexp = "[wb]") String color) {
    }
}
