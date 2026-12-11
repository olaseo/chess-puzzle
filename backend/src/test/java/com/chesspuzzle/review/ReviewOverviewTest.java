package com.chesspuzzle.review;

import com.chesspuzzle.review.ReviewJudge.PraiseCode;
import com.chesspuzzle.review.ReviewResult.Feedback;
import com.chesspuzzle.review.ReviewResult.MoveReview;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 판 전체 총평 (엔진 없이: 수마다의 결과를 직접 만들어 넣음). */
class ReviewOverviewTest {
    /** 수 하나. winWhite: 둔 뒤 백의 기대 승률. */
    private static MoveReview mv(int ply, String uci, String san, double winWhite, double loss, Judgment j, Phase phase,
                                 PraiseCode praise, boolean best) {
        return new MoveReview(ply, (ply + 1) / 2, ply % 2 == 1 ? "w" : "b", uci, san, "+0.00", winWhite, loss, j, phase,
                best ? uci : "h2h3", null, "+0.00", List.of(), List.of(), List.of(),
                praise == null ? null : new ReviewResult.Praise(praise, null, "t"));
    }

    /** 백의 기대 승률 수열로 조용한 판을 만든다 (판정·좋은 수 없음). */
    private static List<MoveReview> quiet(double... winWhite) {
        List<MoveReview> out = new ArrayList<>();
        for (int i = 0; i < winWhite.length; i++) {
            out.add(mv(i + 1, "a2a3", "M" + (i + 1), winWhite[i], 0.0, null, Phase.MIDDLEGAME, null, false));
        }
        return out;
    }

    private static Feedback one(List<Feedback> all, String keyPrefix) {
        return all.stream().filter(f -> f.key().startsWith(keyPrefix)).findFirst().orElse(null);
    }

    @Test
    void thrownWinNamesTheTurningMove() {
        List<MoveReview> moves = quiet(60, 62, 90, 88, 30, 28);
        moves.set(4, mv(5, "a2a3", "Qd2", 30, 58.0, Judgment.BLUNDER, Phase.MIDDLEGAME, null, false));
        Feedback f = ReviewOverview.flow(moves, "w");
        assertThat(f.key()).isEqualTo("FLOW_THROWN");
        assertThat(f.tone()).isEqualTo("bad");
        assertThat(f.text()).contains("2. M3 뒤 기대 승률이 90%").contains("3. Qd2에서 가장 크게 잃었고(58.0%p)").contains("마지막에는 28%");
        assertThat(f.examples()).containsExactly("3. Qd2");
        // 같은 판을 흑이 보면: 10%까지 밀렸다가 상대(백) 실수로 뒤집음
        Feedback black = ReviewOverview.flow(moves, "b");
        assertThat(black.key()).isEqualTo("FLOW_COMEBACK");
        assertThat(black.tone()).isEqualTo("good");
        assertThat(black.text()).contains("10%까지 내려갔지만 상대의 3. Qd2");
    }

    @Test
    void dominatedOutplayedEvenAndSwings() {
        assertThat(ReviewOverview.flow(quiet(55, 60, 70, 80, 95), "w").key()).isEqualTo("FLOW_DOMINATED");
        assertThat(ReviewOverview.flow(quiet(55, 60, 70, 80, 95), "b").key()).isEqualTo("FLOW_OUTPLAYED");
        assertThat(ReviewOverview.flow(quiet(50, 55, 48, 52), "w").key()).isEqualTo("FLOW_EVEN");
        Feedback swings = ReviewOverview.flow(quiet(65, 35, 70, 50), "w");
        assertThat(swings.key()).isEqualTo("FLOW_SWINGS");
        assertThat(swings.text()).contains("주도권이 2번 넘어간");
    }

    @Test
    void goodMovesBestRateAndPhases() {
        List<MoveReview> moves = List.of(
                mv(1, "e2e4", "e4", 55, 0.0, null, Phase.OPENING, null, true),
                mv(3, "g1f3", "Nf3", 55, 1.0, null, Phase.OPENING, null, true),
                mv(5, "f1c4", "Bc4", 55, 2.0, null, Phase.OPENING, null, false),
                mv(7, "f3e5", "Nxe5", 70, 0.0, null, Phase.MIDDLEGAME, PraiseCode.FOUND_TACTIC, true),
                mv(9, "d1h5", "Qh5", 60, 12.0, Judgment.MISTAKE, Phase.MIDDLEGAME, null, false),
                mv(11, "h5f7", "Qxf7#", 100, 0.0, null, Phase.MIDDLEGAME, PraiseCode.FOUND_MATE, true));
        Feedback good = ReviewOverview.goodMoves(moves);
        assertThat(good.tone()).isEqualTo("good");
        assertThat(good.text()).isEqualTo("좋았던 수 2개: 메이트 발견 1 · 전술로 기물 이득 1.");
        assertThat(good.examples()).containsExactly("4. Nxe5", "6. Qxf7#");
        assertThat(ReviewOverview.bestRate(moves).text()).isEqualTo("둔 6수 중 4수(67%)가 엔진 최선수와 같았습니다.");
        assertThat(ReviewOverview.phases(moves).text())
                .isEqualTo("단계별 평균 손실(낮을수록 좋음): 오프닝 1.0%p · 미들게임 4.0%p. 오프닝이 가장 좋았고 미들게임이 가장 약했습니다.");
        assertThat(ReviewOverview.goodMoves(quiet(50, 50))).isNull();
    }

    @Test
    void conversionAfterReachingAWinningPosition() {
        // 백: 3번째 수에 90% → 남은 3수 동안 실수 없음
        List<MoveReview> clean = quiet(60, 60, 70, 70, 90, 90, 92, 92, 95, 95, 97);
        Feedback f = ReviewOverview.conversion(clean, clean.stream().filter(m -> m.color().equals("w")).toList(), "w");
        assertThat(f.tone()).isEqualTo("good");
        assertThat(f.text()).contains("3. M5에서 이기는 형세").contains("남은 3수 동안 큰 실수 없이");
        // 중간에 실수가 있으면 흔들린 횟수
        List<MoveReview> shaky = new ArrayList<>(clean);
        shaky.set(6, mv(7, "a2a3", "Rd1", 86, 11.0, Judgment.MISTAKE, Phase.MIDDLEGAME, null, false));
        Feedback s = ReviewOverview.conversion(shaky, shaky.stream().filter(m -> m.color().equals("w")).toList(), "w");
        assertThat(s.tone()).isEqualTo("info");
        assertThat(s.text()).contains("1번 흔들렸습니다");
        assertThat(s.examples()).containsExactly("4. Rd1");
        // 이기는 형세가 없었으면 없음
        List<MoveReview> even = quiet(50, 50, 50, 50, 50, 50, 50, 50);
        assertThat(ReviewOverview.conversion(even, even.stream().filter(m -> m.color().equals("w")).toList(), "w")).isNull();
    }

    @Test
    void openingPrinciplesFromMoveNotation() {
        // 백 10수: 캐슬링 5수, 나이트 2개·f1 비숍 전개, c1 비숍은 제자리 → 전개 못 한 기물 1개(언급 없음)
        String[][] white = {{"e2e4", "e4"}, {"g1f3", "Nf3"}, {"f1c4", "Bc4"}, {"b1c3", "Nc3"}, {"e1g1", "O-O"},
                {"d2d3", "d3"}, {"h2h3", "h3"}, {"a2a3", "a3"}, {"f1e1", "Re1"}, {"c4b3", "Bb3"}};
        // 흑 10수: 캐슬링 없음, 퀸 3번, 나이트·비숍은 b8만 전개
        String[][] black = {{"e7e5", "e5"}, {"d8h4", "Qh4"}, {"h4h5", "Qh5"}, {"h5g6", "Qg6"}, {"b8c6", "Nc6"},
                {"a7a6", "a6"}, {"h7h6", "h6"}, {"b7b6", "b6"}, {"g7g5", "g5"}, {"a6a5", "a5"}};
        List<MoveReview> moves = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            moves.add(mv(2 * i + 1, white[i][0], white[i][1], 50, 0.0, null, Phase.OPENING, null, false));
            moves.add(mv(2 * i + 2, black[i][0], black[i][1], 50, 0.0, null, Phase.OPENING, null, false));
        }
        List<MoveReview> w = moves.stream().filter(m -> m.color().equals("w")).toList();
        List<Feedback> forWhite = ReviewOverview.opening(moves, w, "w");
        assertThat(forWhite).extracting(Feedback::key).containsExactly("OPENING_CASTLE");
        assertThat(forWhite.get(0).tone()).isEqualTo("good");
        assertThat(forWhite.get(0).text()).isEqualTo("5수에 캐슬링해 킹을 일찍 안전하게 했습니다.");

        List<MoveReview> b = moves.stream().filter(m -> m.color().equals("b")).toList();
        List<Feedback> forBlack = ReviewOverview.opening(moves, b, "b");
        // 10수뿐이라 "캐슬링 안 함"은 아직 말하지 않음 (15수부터)
        assertThat(forBlack).extracting(Feedback::key).containsExactly("OPENING_DEVELOPMENT", "OPENING_QUEEN");
        assertThat(one(forBlack, "OPENING_DEVELOPMENT").text()).contains("전개하지 않은 기물이 3개").contains("g8 나이트, c8 비숍, f8 비숍");
        assertThat(one(forBlack, "OPENING_QUEEN").text()).contains("퀸을 3번");
        assertThat(one(forBlack, "OPENING_QUEEN").examples()).containsExactly("2… Qh4", "3… Qh5", "4… Qg6");

        // build: 표준 시작이 아니면 오프닝 원칙은 빼고, 수가 없는 쪽은 빈 목록
        assertThat(ReviewOverview.build(moves, "b", false)).extracting(Feedback::key).noneMatch(k -> k.startsWith("OPENING"));
        assertThat(ReviewOverview.build(moves, "b", true)).extracting(Feedback::key).contains("OPENING_QUEEN", "FLOW_EVEN", "BEST_RATE");
        assertThat(ReviewOverview.build(List.of(moves.get(0)), "b", true)).isEmpty();
    }
}
