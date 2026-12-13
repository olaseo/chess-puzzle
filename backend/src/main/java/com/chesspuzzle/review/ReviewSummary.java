package com.chesspuzzle.review;

import java.util.List;

/**
 * 여러 대국을 묶은 한 사람의 요약 (POST /api/review/summary). 형식은 docs/API.md.
 * advice의 규칙은 한 대국과 같다 (실수·블런더의 이유를 유형별로 셈).
 */
public record ReviewSummary(int games, int moves, int inaccuracies, int mistakes, int blunders, double avgLoss,
                            List<CombinedAdvice> advice, List<GameRow> perGame, ReviewDashboard.Report dashboard) {

    /** 묶을 대국 하나: 분석 결과, 그 사람의 색("w"/"b"), 그 사람의 결과("W"·"D"·"L", 모르면 null). */
    public record Side(String id, String color, ReviewResult result, String outcome) {
        public Side(String id, String color, ReviewResult result) {
            this(id, color, result, null);
        }
    }

    /** examples: 해당 수가 나온 대국(요청 순서, 0부터)·ply·표기("12. Nd5"). */
    public record CombinedAdvice(String key, int count, String text, List<Ref> examples, String practice) {
    }

    public record Ref(int game, int ply, String label) {
    }

    /** 대국 하나의 그 사람 쪽 요약. game: 요청 순서(0부터), id: 분석 id. */
    public record GameRow(int game, String id, String color, int moves, int inaccuracies, int mistakes, int blunders,
                          double avgLoss) {
    }
}
