package com.chesspuzzle.review;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 대국 분석 요청. fen: 시작 포지션 (없으면 표준 시작 포지션). moves: 대국의 수 전체 (UCI, 처음부터 차례대로).
 * quick: true면 "빠른 분석" (노드 한도 review.quick-nodes — 빠르지만 판정이 조금 달라질 수 있음). 생략·false면 보통 분석.
 * PGN → UCI는 화면의 chess.js가 한다 (서버는 SAN을 해석하지 않음 — docs/DECISIONS.md "대국 분석").
 */
public record ReviewRequest(
        String fen,
        @NotEmpty @Size(max = ReviewRequest.MAX_PLIES) List<String> moves,
        Boolean quick) {
    /** 한 대국의 최대 반수 (300수). */
    public static final int MAX_PLIES = 600;

    public ReviewRequest(String fen, List<String> moves) {
        this(fen, moves, null);
    }
}
