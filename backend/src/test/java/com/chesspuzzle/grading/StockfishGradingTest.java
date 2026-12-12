package com.chesspuzzle.grading;

import com.chesspuzzle.engine.EnginePool;
import com.chesspuzzle.engine.EngineProperties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 실제 Stockfish로 채점. experiments/stockfish_grading_demo.py의 두 포지션을 옮긴 것.
 * Stockfish가 없으면 건너뜀 (STOCKFISH_PATH 환경변수로 경로 지정 가능).
 */
class StockfishGradingTest {
    static final String PATH = System.getenv().getOrDefault("STOCKFISH_PATH", "/usr/games/stockfish");
    static EnginePool pool;
    static GradingService service;

    @BeforeAll
    static void setUp() {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        pool = new EnginePool(new EngineProperties(PATH, 1, 5000, 1000, 5, 16, 500_000));
        service = new GradingService(pool, new TacticDetector());
    }

    @AfterAll
    static void tearDown() {
        if (pool != null) pool.shutdown();
    }

    // 1) 메이트 방법이 2개인 1수 메이트: Ra8#, Rb8# 모두 정답, 이기지만 메이트 아닌 Ra7은 오답
    // 2) 2수 메이트: Rd8#, Qb8# 정답, 결국 이기지만 2수 안에 메이트가 아닌 Qb7은 오답
    @ParameterizedTest(name = "{0} {1} (mateIn {2}) → {3}")
    @CsvSource({
            "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1,       a1a8, 1, CORRECT",
            "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1,       b1b8, 1, CORRECT",
            "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1,       a1a7, 1, WRONG",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1, d1d8, 2, CORRECT",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1, b2b8, 2, CORRECT",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1, b2b7, 2, WRONG",
    })
    void matePuzzles(String fen, String move, int mateIn, Verdict expected) {
        GradeResponse r = service.grade(new GradeRequest(fen, move, Goal.MATE, mateIn, null));
        assertThat(r.verdict()).as(r.feedback()).isEqualTo(expected);
        assertThat(r.goal()).isEqualTo(Goal.MATE);
    }

    @Test
    void bothMatesAreListedAsAccepted() {
        GradeResponse r = service.grade(new GradeRequest("7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "a1a8", null, null, null));
        assertThat(r.goal()).isEqualTo(Goal.MATE);
        assertThat(r.mateIn()).isEqualTo(1);
        assertThat(r.acceptedMoves()).containsExactlyInAnyOrder("a1a8", "b1b8");
        assertThat(r.playedEval()).isEqualTo("M1");
    }

    @Test
    void knightForkWinsQueen() {
        // Ne7+ 로 킹 g8과 퀸 c8 포크
        String fen = "2q3k1/pp4pp/8/3N4/8/8/PP4PP/6K1 w - - 0 1";
        GradeResponse r = service.grade(new GradeRequest(fen, "d5e7", null, null, Theme.FORK));
        assertThat(r.goal()).isEqualTo(Goal.WIN_MATERIAL);
        assertThat(r.verdict()).as(r.feedback()).isEqualTo(Verdict.CORRECT);
        assertThat(r.themesFound()).containsExactly(Theme.FORK);
        assertThat(r.materialGain()).isGreaterThanOrEqualTo(6); // 퀸(9) - 나중에 나이트를 잃어도(3) 6 이상

        GradeResponse wrong = service.grade(new GradeRequest(fen, "h2h3", null, null, Theme.FORK));
        assertThat(wrong.verdict()).isEqualTo(Verdict.WRONG);
    }

    @Test
    void bishopPinWinsQueen() {
        // Bc4: 퀸 f7을 킹 g8에 묶음 (Qxc4 bxc4 → +6). Nh6+ 포크도 같은 +6이지만 핀이 아님.
        String fen = "6k1/pp3q1p/8/8/6N1/1P6/P3BPPP/6K1 w - - 0 1";
        GradeResponse pin = service.grade(new GradeRequest(fen, "e2c4", null, null, Theme.PIN));
        assertThat(pin.goal()).isEqualTo(Goal.WIN_MATERIAL);
        assertThat(pin.verdict()).as(pin.feedback()).isEqualTo(Verdict.CORRECT);
        assertThat(pin.themesFound()).containsExactly(Theme.PIN);

        GradeResponse fork = service.grade(new GradeRequest(fen, "g4h6", null, null, Theme.PIN));
        assertThat(fork.verdict()).as(fork.feedback()).isEqualTo(Verdict.ACCEPTED);
        assertThat(fork.themesFound()).doesNotContain(Theme.PIN);
        assertThat(fork.materialGain()).isGreaterThanOrEqualTo(pin.materialGain() - GradingService.SAME_LEVEL_TOLERANCE);
    }

    @Test
    void discoveredCheckWinsQueen() {
        // Ng3+: 나이트가 비켜 룩 e1의 디스커버드 체크 + 퀸 h5 공격 (+9). Bxh5도 같은 +9지만 디스커버드 어택이 아님.
        String fen = "4k3/8/8/7q/4N3/8/8/K2BR3 w - - 0 1";
        GradeResponse disc = service.grade(new GradeRequest(fen, "e4g3", Goal.WIN_MATERIAL, null, Theme.DISCOVERED_ATTACK));
        assertThat(disc.verdict()).as(disc.feedback()).isEqualTo(Verdict.CORRECT);
        assertThat(disc.themesFound()).containsExactly(Theme.DISCOVERED_ATTACK);

        GradeResponse direct = service.grade(new GradeRequest(fen, "d1h5", Goal.WIN_MATERIAL, null, Theme.DISCOVERED_ATTACK));
        assertThat(direct.verdict()).as(direct.feedback()).isEqualTo(Verdict.ACCEPTED);
        assertThat(direct.themesFound()).doesNotContain(Theme.DISCOVERED_ATTACK);
    }

    @Test
    void takingHangingQueen() {
        // 위와 같은 포지션: Bxh5+는 보호 없는 퀸을 잡음, Ng3+는 잡지 않음 (둘 다 +9)
        String fen = "4k3/8/8/7q/4N3/8/8/K2BR3 w - - 0 1";
        GradeResponse take = service.grade(new GradeRequest(fen, "d1h5", Goal.WIN_MATERIAL, null, Theme.HANGING_PIECE));
        assertThat(take.verdict()).as(take.feedback()).isEqualTo(Verdict.CORRECT);
        assertThat(take.themesFound()).containsExactly(Theme.HANGING_PIECE);

        GradeResponse disc = service.grade(new GradeRequest(fen, "e4g3", Goal.WIN_MATERIAL, null, Theme.HANGING_PIECE));
        assertThat(disc.verdict()).as(disc.feedback()).isEqualTo(Verdict.ACCEPTED);
    }

    @Test
    void blackToMoveEvalIsWhitePerspective() {
        // 흑 차례 1수 메이트 (위 포지션의 색 반전)
        GradeResponse r = service.grade(new GradeRequest("rr4k1/8/8/8/8/8/6PP/7K b - - 0 1", "a8a1", null, null, null));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.playedEval()).isEqualTo("M-1");
    }

    @Test
    void feedbackUsesSan() {
        // 2수 메이트 포지션에서 엉뚱한 수: 최선수는 Rd8+ (UCI d2d8)로 안내, bestMove 필드는 UCI 유지
        GradeResponse wrong = service.grade(new GradeRequest(
                "2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w - - 0 1", "g2g4", Goal.MATE, 2, null));
        assertThat(wrong.verdict()).isEqualTo(Verdict.WRONG);
        assertThat(wrong.bestMove()).isEqualTo("d2d8");
        assertThat(wrong.feedback()).contains("최선수: Rd8+").doesNotContain("d2d8");

        // 1수 메이트 두 개: 다른 정답 목록도 SAN (메이트 표시 #)
        GradeResponse right = service.grade(new GradeRequest("7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "a1a8", Goal.MATE, 1, null));
        assertThat(right.feedback()).isEqualTo("정답입니다. 체크메이트! 다른 정답: Rb8#");
        assertThat(right.acceptedMoves()).contains("b1b8");
    }

    // CONVERT (우세 지키기): 퀸 하나 더 많은 끝내기 — 안전한 수는 정답·이어 감, 스테일메이트는 오답
    @Test
    void convertKeepsTheWinOrLosesIt() {
        String fen = "7k/8/8/8/8/8/6Q1/6K1 w - - 0 1";
        GradeResponse safe = service.grade(new GradeRequest(fen, "g1f2", Goal.CONVERT, null, null, 6));
        assertThat(safe.verdict()).as(safe.feedback()).isEqualTo(Verdict.CORRECT);
        assertThat(safe.puzzleFinished()).isFalse();
        assertThat(safe.opponentReply()).isNotNull();
        GradeResponse stalemate = service.grade(new GradeRequest(fen, "g2g6", Goal.CONVERT, null, null, 6));
        assertThat(stalemate.verdict()).as(stalemate.feedback()).isEqualTo(Verdict.WRONG);
        assertThat(stalemate.puzzleFinished()).isTrue();
    }
}
