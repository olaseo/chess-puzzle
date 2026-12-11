package com.chesspuzzle.games;

/**
 * 불러온 대국 하나. pgn은 사이트가 준 그대로 (수 해석은 화면의 chess.js가 한다 — docs/DECISIONS.md "대국 분석").
 * userColor: 요청한 아이디가 둔 색 "white"/"black". result: "1-0"·"0-1"·"1/2-1/2"·"*". playedAt: ISO-8601(UTC).
 */
public record ImportedGame(
        String id,
        String url,
        String white,
        String black,
        Integer whiteRating,
        Integer blackRating,
        String result,
        String speed,
        String playedAt,
        String userColor,
        String pgn) {
}
