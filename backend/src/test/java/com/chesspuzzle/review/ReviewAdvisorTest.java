package com.chesspuzzle.review;

import com.chesspuzzle.grading.Theme;
import com.chesspuzzle.review.ReviewResult.Advice;
import com.chesspuzzle.review.ReviewResult.MoveReview;
import com.chesspuzzle.review.ReviewResult.Reason;
import com.chesspuzzle.review.ReviewResult.SideSummary;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 실수 유형 집계와 충고. */
class ReviewAdvisorTest {
    private static MoveReview move(int ply, Judgment j, Phase phase, double loss, Reason... reasons) {
        boolean white = ply % 2 == 1;
        return new MoveReview(ply, (ply + 1) / 2, white ? "w" : "b", "a1a2", "M" + ply, "+0.00", 50.0, loss, j, phase,
                "a1a3", "Best", "+0.00", List.of(), List.of(), List.of(reasons));
    }

    private static Reason reason(ReasonCode code, Theme theme) {
        return new Reason(code, theme, "t");
    }

    @Test
    void countsAndAverageLossPerSide() {
        List<MoveReview> moves = List.of(
                move(1, null, Phase.OPENING, 0.0),
                move(2, Judgment.BLUNDER, Phase.OPENING, 30.0, reason(ReasonCode.ALLOWED_MATE, null)),
                move(3, Judgment.INACCURACY, Phase.OPENING, 6.0, reason(ReasonCode.POSITION, null)),
                move(4, null, Phase.OPENING, 1.0));
        SideSummary white = ReviewAdvisor.summarize(moves, "w");
        assertThat(white.moves()).isEqualTo(2);
        assertThat(white.inaccuracies()).isEqualTo(1);
        assertThat(white.blunders()).isZero();
        assertThat(white.avgLoss()).isEqualTo(3.0);
        // 부정확한 수만 있으면 유형 충고 대신 안내 한 줄
        assertThat(white.advice()).extracting(Advice::key).containsExactly("NONE");

        SideSummary black = ReviewAdvisor.summarize(moves, "b");
        assertThat(black.blunders()).isEqualTo(1);
        assertThat(black.avgLoss()).isEqualTo(15.5);
        assertThat(black.advice()).singleElement().satisfies(a -> {
            assertThat(a.key()).isEqualTo("ALLOWED_MATE");
            assertThat(a.practice()).isEqualTo("MATE");
            assertThat(a.examples()).containsExactly("1… M2");
        });
    }

    @Test
    void groupsByHabitMostFrequentFirstWithPracticeTheme() {
        List<MoveReview> moves = List.of(
                move(1, Judgment.MISTAKE, Phase.MIDDLEGAME, 12.0, reason(ReasonCode.MISSED_TACTIC, Theme.PIN)),
                move(3, Judgment.BLUNDER, Phase.MIDDLEGAME, 20.0, reason(ReasonCode.MOVED_INTO_CAPTURE, null)),
                move(5, Judgment.BLUNDER, Phase.MIDDLEGAME, 20.0, reason(ReasonCode.LEFT_HANGING, null)),
                move(7, Judgment.MISTAKE, Phase.ENDGAME, 11.0, reason(ReasonCode.ALLOWED_TACTIC, Theme.FORK)),
                move(9, Judgment.INACCURACY, Phase.ENDGAME, 6.0, reason(ReasonCode.POSITION, null)));
        List<Advice> advice = ReviewAdvisor.summarize(moves, "w").advice();
        assertThat(advice).extracting(Advice::key)
                .containsExactly("HANGING", "MISSED_PIN", "ALLOWED_FORK", "PHASE_MIDDLEGAME");
        assertThat(advice.get(0).count()).isEqualTo(2);
        assertThat(advice.get(0).practice()).isEqualTo("HANGING_PIECE");
        assertThat(advice.get(0).examples()).containsExactly("2. M3", "3. M5");
        assertThat(advice.get(1).practice()).isEqualTo("PIN");
        assertThat(advice.get(2).practice()).isEqualTo("FORK");
        assertThat(advice.get(2).text()).contains("포크를 1번 허용");
        assertThat(advice.get(3).count()).isEqualTo(3);   // 실수·블런더 4개 중 3개가 미들게임
    }

    @Test
    void cleanGame() {
        List<Advice> advice = ReviewAdvisor.summarize(List.of(move(1, null, Phase.OPENING, 0.0)), "w").advice();
        assertThat(advice).singleElement().satisfies(a -> assertThat(a.text()).contains("눈에 띄는 실수가 없습니다"));
    }
}
