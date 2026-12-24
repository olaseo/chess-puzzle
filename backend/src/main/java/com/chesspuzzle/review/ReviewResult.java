package com.chesspuzzle.review;

import com.chesspuzzle.grading.Theme;

import java.util.List;

/** 대국 분석 결과. 형식은 docs/API.md "POST /api/review". */
public record ReviewResult(List<MoveReview> moves, SideSummary white, SideSummary black) {

    /**
     * 한 수의 분석.
     * eval: 둔 뒤 평가 (백 기준, "+0.35"·"M3"·"M-2"). winWhite: 둔 뒤 백의 기대 승률(%).
     * loss: 이 수로 잃은 기대 승률(%p, 둔 쪽 기준). praise: 좋은 수면 그 설명 (judgment와 함께 오지 않음). judgment가 null이면 bestSan·bestLine·refutation·reasons는 비어 있다.
     */
    public record MoveReview(
            int ply,
            int moveNumber,
            String color,
            String uci,
            String san,
            String eval,
            double winWhite,
            double loss,
            Judgment judgment,
            Phase phase,
            String bestUci,
            String bestSan,
            String bestEval,
            List<String> bestLine,
            List<String> refutation,
            List<Reason> reasons,
            Praise praise) {
    }

    /** 좋은 수 (없으면 null). code: FOUND_MATE·SACRIFICE·FOUND_TACTIC·PUNISHED, theme: FOUND_TACTIC일 때 전술. */
    public record Praise(ReviewJudge.PraiseCode code, Theme theme, String text) {
    }

    /**
     * 판 전체 총평 한 줄. key: 종류 (FLOW_*·GOOD_MOVES·BEST_RATE·PHASES·CONVERSION·OPENING_*),
     * tone: "good"·"bad"·"info", examples: 관련 수 ("12. Nd5").
     */
    public record Feedback(String key, String tone, String text, List<String> examples) {
    }

    /**
     * 실수 이유 하나. theme: 관련 전술 (ALLOWED_TACTIC·MISSED_TACTIC일 때).
     * demo: 이유를 판에서 보여 줄 위협 수순 (POSITION_THREAT_*일 때, 아니면 null).
     */
    public record Reason(ReasonCode code, Theme theme, String text, Demo demo) {
        public Reason(ReasonCode code, Theme theme, String text) {
            this(code, theme, text, null);
        }
    }

    /** 위협 수순. fen: 한 수 쉰 포지션 (실제 대국에는 없는 차례), line: 거기서 이어지는 수 (SAN). */
    public record Demo(String fen, List<String> line) {
    }

    /** 한쪽의 요약. avgLoss: 수마다 잃은 기대 승률 평균(%p). advice: 많이 나온 실수 유형 순. overview: 판 전체 총평. */
    public record SideSummary(int moves, int inaccuracies, int mistakes, int blunders, double avgLoss, List<Advice> advice,
                              List<Feedback> overview) {
    }

    /**
     * 충고 하나. key: 실수 유형 (HANGING, ALLOWED_FORK …). count: 그 유형의 실수·블런더 수. examples: 해당 수 ("12. Nd5").
     * practice: 이 유형을 연습할 테마 연습 종류 (GET /api/puzzles/random의 theme 값, 없으면 null).
     */
    public record Advice(String key, int count, String text, List<String> examples, String practice) {
    }
}
