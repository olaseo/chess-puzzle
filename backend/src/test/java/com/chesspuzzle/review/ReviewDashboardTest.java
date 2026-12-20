package com.chesspuzzle.review;

import com.chesspuzzle.review.ReviewDashboard.Deduction;
import com.chesspuzzle.review.ReviewDashboard.Report;
import com.chesspuzzle.review.ReviewResult.MoveReview;
import com.chesspuzzle.review.ReviewResult.Reason;
import com.chesspuzzle.review.ReviewSummary.Ref;
import com.chesspuzzle.review.ReviewSummary.Side;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** 대시보드 숫자: 점수, 감점 내역(합계가 맞는가), 단계, 마무리, 훈련 포지션 (엔진 없음). */
class ReviewDashboardTest {
    /** 수 하나. winWhite: 둔 뒤 백의 기대 승률. */
    private static MoveReview mv(int ply, double winWhite, double loss, Judgment j, Phase phase, ReasonCode... codes) {
        List<Reason> reasons = new ArrayList<>();
        for (ReasonCode c : codes) reasons.add(new Reason(c, null, "t"));
        return new MoveReview(ply, (ply + 1) / 2, ply % 2 == 1 ? "w" : "b", "a2a3", "M" + ply, "+0.00", winWhite, loss, j, phase,
                "h2h3", null, "+0.00", List.of(), List.of(), reasons, null);
    }

    private static Side side(String id, String color, String outcome, MoveReview... moves) {
        List<MoveReview> all = List.of(moves);
        return new Side(id, color, new ReviewResult(all, ReviewAdvisor.summarize(all, "w"), ReviewAdvisor.summarize(all, "b")), outcome);
    }

    /** 백으로 둔 판: 잃은 승률 = 걸린 기물 30 + 형세 12 + 자잘한 손실 2 + 6 (두 이유가 붙은 수는 첫 이유만 셈) */
    private static Side whiteGame() {
        return side("a", "w", "L",
                mv(1, 55, 2.0, null, Phase.OPENING),
                mv(2, 50, 9.0, Judgment.INACCURACY, Phase.OPENING, ReasonCode.POSITION),   // 상대 수: 세지 않음
                mv(3, 90, 6.0, Judgment.INACCURACY, Phase.OPENING, ReasonCode.POSITION),
                mv(5, 60, 30.0, Judgment.BLUNDER, Phase.MIDDLEGAME, ReasonCode.LEFT_HANGING, ReasonCode.MISSED_MATERIAL),
                mv(7, 48, 12.0, Judgment.MISTAKE, Phase.ENDGAME, ReasonCode.POSITION));
    }

    @Test
    void deductionsAddUpExactlyToTheScore() {
        Report r = ReviewDashboard.build(List.of(whiteGame()), Map.of());
        // 내 수 4개, 잃은 승률 50 → 평균 12.5 → 감점 125점 → 점수는 0 아래로 내려가지 않음
        assertThat(r.avgLoss()).isEqualTo(12.5);
        assertThat(r.score()).isEqualTo(0.0);
        assertThat(r.totalPoints()).isEqualTo(125.0);
        assertThat(r.deductions()).extracting(Deduction::key).containsExactly("HANGING", "POSITION", "SMALL");
        assertThat(r.deductions()).extracting(Deduction::points).containsExactly(75.0, 45.0, 5.0);
        assertThat(r.deductions().stream().mapToDouble(Deduction::points).sum()).isCloseTo(r.totalPoints(), within(0.05));
        assertThat(r.deductions().get(0).label()).isEqualTo("기물을 그냥 내줌");
        assertThat(r.deductions().get(0).examples()).containsExactly(new Ref(0, 5, "3. M5"));
        assertThat(r.deductions().get(1).count()).isEqualTo(2);
        assertThat(r.deductions().get(1).examples()).extracting(Ref::ply).containsExactly(7, 3);   // 손실 큰 순
        assertThat(r.deductions().get(2).examples()).as("자잘한 손실은 예시 없음").isEmpty();
    }

    @Test
    void scoreUsesTheScale() {
        assertThat(ReviewDashboard.score(4.47)).isEqualTo(55.3);
        assertThat(ReviewDashboard.score(0.0)).isEqualTo(100.0);
        assertThat(ReviewDashboard.score(12.0)).isEqualTo(0.0);
    }

    @Test
    void phasesConversionGamesAndPositions() {
        // 흑으로 둔 판: 이기는 형세(백 승률 10% = 내 90%)를 만들고 이김, 실수 없음
        Side won = side("b", "b", "W", mv(2, 10, 0.0, null, Phase.MIDDLEGAME), mv(4, 8, 1.0, null, Phase.ENDGAME));
        Report r = ReviewDashboard.build(List.of(whiteGame(), won), Map.of());
        assertThat(r.phases()).extracting(p -> p.phase() + " " + p.avgLoss() + " " + p.moves())
                .containsExactly("OPENING 4.0 2", "MIDDLEGAME 15.0 2", "ENDGAME 6.5 2");
        // 마무리: 두 판 모두 이기는 형세(85% 이상)를 만들었고 1승 1패. 놓친 판은 이기는 형세에서 가장 크게 잃은 수(5번째)
        assertThat(r.conversion().reached()).isEqualTo(2);
        assertThat(r.conversion().won()).isEqualTo(1);
        assertThat(r.conversion().lost()).isEqualTo(1);
        assertThat(r.conversion().slips()).containsExactly(new Ref(0, 5, "3. M5"));
        // 대국별: 점수와 결과
        assertThat(r.games()).extracting(ReviewDashboard.Game::outcome).containsExactly("L", "W");
        assertThat(r.games().get(1).score()).isEqualTo(95.0);
        assertThat(r.games().get(0).flowKey()).startsWith("FLOW_");
        // 훈련 포지션: 실수·블런더만 (부정확한 3번째 수는 빠짐)
        assertThat(r.positions().get("ANY")).extracting(Ref::ply).containsExactly(5, 7);
        assertThat(r.positions().get("SAFETY")).extracting(Ref::ply).containsExactly(5);
        assertThat(r.positions().get("POSITION")).extracting(Ref::ply).containsExactly(7);
        assertThat(r.positions().get("ENDGAME")).extracting(Ref::ply).containsExactly(7);
        assertThat(r.positions().get("WINNING")).as("두기 전 기대 승률 90%였던 5번째 수").extracting(Ref::ply).containsExactly(5);
        assertThat(r.positions().get("OPENING")).isEmpty();
    }

    @Test
    void unknownOutcomeIsCountedSeparately() {
        Side noResult = side("c", "b", null, mv(2, 10, 0.0, null, Phase.MIDDLEGAME));
        Report r = ReviewDashboard.build(List.of(noResult), Map.of());
        assertThat(r.conversion().reached()).isEqualTo(1);
        assertThat(r.conversion().unknown()).isEqualTo(1);
        assertThat(r.conversion().won() + r.conversion().lost() + r.conversion().drawn()).isZero();
    }

    @Test
    void positionalDetailsStillCountAsPosition() {
        Report r = ReviewDashboard.build(List.of(side("p", "w", "D",
                mv(1, 50, 12.0, Judgment.MISTAKE, Phase.ENDGAME, ReasonCode.POSITION_KING_SQUARE),
                mv(3, 40, 12.0, Judgment.MISTAKE, Phase.MIDDLEGAME, ReasonCode.POSITION_CHECK))), Map.of());
        assertThat(r.deductions()).extracting(Deduction::key).containsExactly("POSITION");
        assertThat(r.positions().get("POSITION")).extracting(Ref::ply).containsExactly(1, 3);
    }
}
