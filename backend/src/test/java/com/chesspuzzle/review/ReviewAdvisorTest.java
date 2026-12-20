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
                "a1a3", "Best", "+0.00", List.of(), List.of(), List.of(reasons), null);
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

    @Test
    void combinesOnePlayersMovesAcrossGames() {
        // 1번째 판은 백, 2번째 판은 흑으로 둠
        ReviewResult first = new ReviewResult(List.of(
                move(1, Judgment.BLUNDER, Phase.OPENING, 20.0, reason(ReasonCode.LEFT_HANGING, null)),
                move(2, Judgment.BLUNDER, Phase.OPENING, 40.0, reason(ReasonCode.ALLOWED_MATE, null)),
                move(3, null, Phase.OPENING, 0.0)), null, null);
        ReviewResult second = new ReviewResult(List.of(
                move(1, Judgment.MISTAKE, Phase.OPENING, 12.0, reason(ReasonCode.POSITION, null)),
                move(2, Judgment.MISTAKE, Phase.MIDDLEGAME, 10.0, reason(ReasonCode.MOVED_INTO_CAPTURE, null)),
                move(4, Judgment.INACCURACY, Phase.MIDDLEGAME, 6.0, reason(ReasonCode.POSITION, null))), null, null);
        ReviewSummary sum = ReviewAdvisor.combine(List.of(
                new ReviewSummary.Side("a", "w", first), new ReviewSummary.Side("b", "b", second)));

        assertThat(sum.games()).isEqualTo(2);
        assertThat(sum.moves()).isEqualTo(4);          // 백 2수 + 흑 2수 (상대 수는 세지 않음)
        assertThat(sum.blunders()).isEqualTo(1);
        assertThat(sum.mistakes()).isEqualTo(1);
        assertThat(sum.inaccuracies()).isEqualTo(1);
        assertThat(sum.avgLoss()).isEqualTo(9.0);      // (20 + 0 + 10 + 6) / 4
        // 두 판의 "기물을 그냥 내줌"이 한 유형으로 묶이고, 예시는 어느 판 몇 번째 수인지 함께
        assertThat(sum.advice()).singleElement().satisfies(a -> {
            assertThat(a.key()).isEqualTo("HANGING");
            assertThat(a.count()).isEqualTo(2);
            assertThat(a.practice()).isEqualTo("HANGING_PIECE");
            assertThat(a.examples()).containsExactly(
                    new ReviewSummary.Ref(0, 1, "1. M1"), new ReviewSummary.Ref(1, 2, "1… M2"));
        });
        assertThat(sum.perGame()).extracting(ReviewSummary.GameRow::id).containsExactly("a", "b");
        assertThat(sum.perGame().get(0).blunders()).isEqualTo(1);
        assertThat(sum.perGame().get(1).color()).isEqualTo("b");
        assertThat(sum.perGame().get(1).avgLoss()).isEqualTo(8.0);
    }

    @Test
    void winningSlipsGetTheirOwnAdviceWithoutAPracticeTheme() {
        List<MoveReview> moves = List.of(
                move(1, Judgment.MISTAKE, Phase.MIDDLEGAME, 12.0, reason(ReasonCode.WINNING_COUNTERPLAY, null)),
                move(3, Judgment.BLUNDER, Phase.MIDDLEGAME, 20.0, reason(ReasonCode.WINNING_COUNTERPLAY, null)),
                move(5, Judgment.MISTAKE, Phase.ENDGAME, 11.0, reason(ReasonCode.WINNING_SLIP, null)));
        List<Advice> advice = ReviewAdvisor.summarize(moves, "w").advice();
        assertThat(advice.get(0).key()).isEqualTo("WINNING_COUNTERPLAY");
        assertThat(advice.get(0).text()).contains("반격을 준 수가 2번");
        assertThat(advice.get(0).practice()).isNull();
        assertThat(advice.get(1).key()).isEqualTo("WINNING_SLIP");
        assertThat(advice.get(1).practice()).isNull();
    }

    @Test
    void positionalDetailsGetTheirOwnAdviceWithoutPractice() {
        List<MoveReview> moves = List.of(
                move(1, Judgment.MISTAKE, Phase.ENDGAME, 12.0, reason(ReasonCode.POSITION_KING_ACTIVITY, null)),
                move(3, Judgment.MISTAKE, Phase.ENDGAME, 12.0, reason(ReasonCode.POSITION_KING_ACTIVITY, null)),
                move(5, Judgment.BLUNDER, Phase.MIDDLEGAME, 20.0, reason(ReasonCode.POSITION_CHECK, null)));
        List<Advice> advice = ReviewAdvisor.summarize(moves, "w").advice();
        assertThat(advice).extracting(Advice::key).startsWith("POSITION_KING_ACTIVITY", "POSITION_CHECK");
        assertThat(advice.get(0).text()).contains("킹을 움직여야 할 때를 놓친 수가 2번");
        // 새 이유는 연습 종류가 없다 (키 이름에서 연습 종류를 잘라 내지 않는다)
        for (ReasonCode c : List.of(ReasonCode.POSITION_KING_ACTIVITY, ReasonCode.POSITION_KING_SQUARE, ReasonCode.POSITION_PASSER_PUSH,
                ReasonCode.POSITION_PASSER_STOP, ReasonCode.POSITION_CHECK, ReasonCode.POSITION_RECAPTURE)) {
            Advice a = ReviewAdvisor.summarize(List.of(move(1, Judgment.MISTAKE, Phase.MIDDLEGAME, 12.0, reason(c, null))), "w")
                    .advice().get(0);
            assertThat(a.key()).isEqualTo(c.name());
            assertThat(a.practice()).isNull();
            assertThat(a.text()).doesNotStartWith(c.name());
        }
    }
}
