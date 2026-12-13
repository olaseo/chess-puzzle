package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 엔진 없이 판정 규칙만 검증 (분석 결과를 직접 만들어 넣음). */
class GradingJudgeTest {
    private final GradingService service = new GradingService(null, new TacticDetector());

    // 백: Ke1 Rh1 Nd5 / 흑: Ke8 Ra8. Nc7+(포크)와 Rh8+ 둘 다 룩을 얻는다.
    private static final String FORK_FEN = "r3k3/8/8/3N4/8/8/8/4K2R w - - 0 1";

    private static Analysis analysis(Score score, String... moves) {
        return new Analysis(List.of(new PvLine(1, score, List.of(moves))), moves.length > 0 ? moves[0] : null);
    }

    private static Analysis forkRoot() {
        return new Analysis(List.of(
                new PvLine(1, Score.centipawns(900), List.of("d5c7", "e8d7", "c7a8", "d7c8")),
                new PvLine(2, Score.centipawns(880), List.of("h1h8", "e8d7", "h8a8", "d7c6")),
                new PvLine(3, Score.centipawns(0), List.of("e1e2", "a8a2"))), "d5c7");
    }

    private GradeResponse judge(String fen, String move, Goal goal, Integer mateIn, Theme theme,
                                Analysis root, Analysis after) {
        return service.judge(new GradeRequest(fen, move, goal, mateIn, theme), Board.fromFen(fen), move, root, after);
    }

    @Test
    void forkWithThemeIsCorrect() {
        GradeResponse r = judge(FORK_FEN, "d5c7", Goal.WIN_MATERIAL, null, Theme.FORK, forkRoot(),
                analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.themesFound()).containsExactly(Theme.FORK);
        assertThat(r.materialGain()).isEqualTo(5);
        assertThat(r.acceptedMoves()).containsExactly("d5c7", "h1h8");
    }

    @Test
    void sameResultWithoutThemeIsAccepted() {
        GradeResponse r = judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, Theme.FORK, forkRoot(),
                analysis(Score.centipawns(-880), "e8d7", "h8a8", "d7c6"));
        assertThat(r.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(r.themesFound()).containsExactly(Theme.SKEWER); // Rh8+: 킹 e8 뒤 룩 a8 (포크는 아님)
        assertThat(r.feedback()).contains("FORK");
    }

    @Test
    void skewerThemeJudgedToo() {
        GradeResponse skewer = judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, Theme.SKEWER, forkRoot(),
                analysis(Score.centipawns(-880), "e8d7", "h8a8", "d7c6"));
        assertThat(skewer.verdict()).isEqualTo(Verdict.CORRECT);
        GradeResponse fork = judge(FORK_FEN, "d5c7", Goal.WIN_MATERIAL, null, Theme.SKEWER, forkRoot(),
                analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
        assertThat(fork.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(fork.feedback()).contains("SKEWER");
    }

    @Test
    void sameResultWithoutRequestedThemeIsCorrect() {
        GradeResponse r = judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(-880), "e8d7", "h8a8", "d7c6"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
    }

    // ---- WIN_MATERIAL 평가 붕괴 (docs/DECISIONS.md "WIN_MATERIAL 평가 붕괴"): 기물을 얻어도 둔 뒤 평가가 최선 − 150cp보다 낮으면 결과 OK 아님

    @Test
    void materialGainWithCollapsedEvalIsWrong() {
        // Rh8+는 룩을 얻지만(득실 +5) 둔 뒤 평가가 -2.00 (최선 +9.00) → WRONG, 피드백에 형세
        GradeResponse r = judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(200), "e8d7", "h8a8", "d7c6"));
        assertThat(r.verdict()).isEqualTo(Verdict.WRONG);
        assertThat(r.materialGain()).isEqualTo(5);
        assertThat(r.feedback()).contains("형세가 크게 나빠집니다");
    }

    @Test
    void evalDropBoundaryIs150cp() {
        // 최선 +9.00: 둔 뒤 +7.50은 OK(경계 포함), +7.49는 WRONG
        assertThat(judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(-750), "e8d7", "h8a8", "d7c6")).verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(judge(FORK_FEN, "h1h8", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(-749), "e8d7", "h8a8", "d7c6")).verdict()).isEqualTo(Verdict.WRONG);
    }

    @Test
    void acceptedMovesExcludeCollapsedCandidates() {
        // 루트 후보 2순위 Rh8+의 평가가 +6.00 (최선 +9.00 − 3.00) → 득실은 충분해도 정답 인정 수에서 빠짐
        Analysis root = new Analysis(List.of(
                new PvLine(1, Score.centipawns(900), List.of("d5c7", "e8d7", "c7a8", "d7c8")),
                new PvLine(2, Score.centipawns(600), List.of("h1h8", "e8d7", "h8a8", "d7c6"))), "d5c7");
        GradeResponse r = judge(FORK_FEN, "d5c7", Goal.WIN_MATERIAL, null, Theme.FORK, root,
                analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.acceptedMoves()).containsExactly("d5c7");
    }

    @Test
    void bestMoveIsNotCheckedForEvalDrop() {
        // 엔진 최선수는 둔 뒤 재분석 평가가 루트보다 크게 낮게 나와도 떨어뜨리지 않음 (BEST와 같은 원칙)
        GradeResponse r = judge(FORK_FEN, "d5c7", Goal.WIN_MATERIAL, null, Theme.FORK, forkRoot(),
                analysis(Score.centipawns(-100), "e8d7", "c7a8", "d7c8"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
    }

    @Test
    void evalHoldsSkipsMateScores() {
        assertThat(GradingService.evalHolds(Score.centipawns(100), Score.mateIn(3))).isTrue();
        assertThat(GradingService.evalHolds(Score.mateIn(-2), Score.centipawns(500))).isTrue(); // 지는 메이트는 isLosingMate가 따로 막음
        assertThat(GradingService.evalHolds(Score.centipawns(349), Score.centipawns(500))).isFalse();
        assertThat(GradingService.evalHolds(Score.centipawns(350), Score.centipawns(500))).isTrue();
    }

    // ---- 크게 이기는 포지션의 좋은 수 (docs/DECISIONS.md "크게 이기는 포지션에서 좋은 수가 WRONG")

    @Test
    void bestToleranceGrowsWithWinningEval() {
        assertThat(GradingService.bestTolerance(Score.centipawns(800))).isEqualTo(80);
        assertThat(GradingService.bestTolerance(Score.centipawns(300))).isEqualTo(50);
        assertThat(GradingService.bestTolerance(Score.centipawns(-600))).isEqualTo(50);
        // 최선 +8.00: +7.20은 OK(80cp 이내), +7.19는 아님. 최선 +3.00은 50cp 그대로
        assertThat(GradingService.closeToBest(Score.centipawns(720), Score.centipawns(800))).isTrue();
        assertThat(GradingService.closeToBest(Score.centipawns(719), Score.centipawns(800))).isFalse();
        assertThat(GradingService.closeToBest(Score.centipawns(249), Score.centipawns(300))).isFalse();
    }

    @Test
    void materialShortButSameEvalIsCorrect() {
        // Ke2는 12반수 안 득실 0이지만 둔 뒤 평가 +8.70 (최선 +9.00, 50cp 이내) → 같은 수준으로 CORRECT
        GradeResponse r = judge(FORK_FEN, "e1e2", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(-870), "a8a2"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.materialGain()).isEqualTo(0);
        // +8.49(51cp 낮음)는 득실 기준으로 돌아가 WRONG
        assertThat(judge(FORK_FEN, "e1e2", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(-849), "a8a2")).verdict()).isEqualTo(Verdict.WRONG);
    }

    @Test
    void evalMatchesBestIgnoresMateScores() {
        assertThat(GradingService.evalMatchesBest(Score.centipawns(900), Score.mateIn(3))).isFalse();
        assertThat(GradingService.evalMatchesBest(Score.mateIn(-2), Score.centipawns(500))).isFalse();
        assertThat(GradingService.evalMatchesBest(Score.centipawns(450), Score.centipawns(500))).isTrue();
    }

    @Test
    void notWinningMaterialIsWrong() {
        GradeResponse r = judge(FORK_FEN, "e1e2", Goal.WIN_MATERIAL, null, null, forkRoot(),
                analysis(Score.centipawns(0), "a8a2"));
        assertThat(r.verdict()).isEqualTo(Verdict.WRONG);
        assertThat(r.bestMove()).isEqualTo("d5c7");
    }

    @Test
    void goalIsInferredAsWinMaterial() {
        GradeResponse r = judge(FORK_FEN, "d5c7", null, null, null, forkRoot(),
                analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
        assertThat(r.goal()).isEqualTo(Goal.WIN_MATERIAL);
    }

    @Test
    void checkmateIsDetectedWithoutAfterAnalysis() {
        String fen = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1";
        Analysis root = new Analysis(List.of(
                new PvLine(1, Score.mateIn(1), List.of("a1a8")),
                new PvLine(2, Score.mateIn(1), List.of("b1b8"))), "a1a8");
        GradeResponse r = judge(fen, "b1b8", null, null, null, root, null);
        assertThat(r.goal()).isEqualTo(Goal.MATE);
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.playedEval()).isEqualTo("M1");
        assertThat(r.puzzleFinished()).isTrue();
        assertThat(r.acceptedMoves()).containsExactlyInAnyOrder("a1a8", "b1b8");
    }

    @Test
    void nonMateInMatePuzzleIsWrongEvenIfWinning() {
        String fen = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1";
        Analysis root = analysis(Score.mateIn(1), "a1a8");
        GradeResponse r = judge(fen, "a1a7", Goal.MATE, 1, null, root, analysis(Score.mateIn(-3), "h8g8"));
        assertThat(r.verdict()).isEqualTo(Verdict.WRONG); // M4지만 1수 메이트 아님
    }

    @Test
    void mateWithMovesLeftContinuesPuzzle() {
        String fen = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1";
        GradeResponse r = judge(fen, "a1a7", Goal.MATE, 4, null, analysis(Score.mateIn(1), "a1a8"),
                analysis(Score.mateIn(-3), "h8g8", "b1b8"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.puzzleFinished()).isFalse();
        assertThat(r.opponentReply()).isEqualTo("h8g8");
    }

    @Test
    void bestToleranceRules() {
        assertThat(GradingService.closeToBest(Score.centipawns(260), Score.centipawns(300))).isTrue();
        assertThat(GradingService.closeToBest(Score.centipawns(200), Score.centipawns(300))).isFalse();
        assertThat(GradingService.closeToBest(Score.centipawns(1500), Score.mateIn(3))).isFalse();
        assertThat(GradingService.closeToBest(Score.mateIn(5), Score.mateIn(2))).isTrue();
        assertThat(GradingService.closeToBest(Score.mateIn(-2), Score.centipawns(-800))).isFalse();
    }

    @Test
    void bestGoalEngineBestMoveIsCorrectEvenIfReanalysisDrifts() {
        // Lichess 4dUNY: 루트 최선 exf5 −3.78(흑 +3.78)인데 둔 뒤 재분석은 흑 +3.18 → 60cp 차이(허용 50cp 초과)
        String fen = "8/5p2/3kp1pp/pp3P2/3PK1P1/P7/1P5P/8 b - - 0 36";
        Analysis root = new Analysis(List.of(new PvLine(1, Score.centipawns(378), List.of("e6f5", "g4f5"))), "e6f5");
        GradeResponse best = judge(fen, "e6f5", Goal.BEST, null, null, root,
                analysis(Score.centipawns(-318), "g4f5"));
        assertThat(best.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(best.acceptedMoves()).contains("e6f5");
        // 최선수가 아닌 수는 기존 규칙(50cp 이내) 그대로
        GradeResponse other = judge(fen, "d6e7", Goal.BEST, null, null, root,
                analysis(Score.centipawns(-318), "g4f5"));
        assertThat(other.verdict()).isEqualTo(Verdict.WRONG);
    }

    // ---------- movesLeft: MATE 아닌 목표도 남은 내 수가 있으면 응수를 주고 이어 감 (테마 연습, DECISIONS "정답 수순 끝까지")
    private GradeResponse judgeLeft(String move, Integer movesLeft, Analysis after) {
        return service.judge(new GradeRequest(FORK_FEN, move, Goal.WIN_MATERIAL, null, Theme.FORK, movesLeft),
                Board.fromFen(FORK_FEN), move, forkRoot(), after);
    }

    @Test
    void movesLeftContinuesNonMateGoal() {
        GradeResponse r = judgeLeft("d5c7", 2, analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
        assertThat(r.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(r.puzzleFinished()).isFalse();
        assertThat(r.opponentReply()).isEqualTo("e8d7");
        // ACCEPTED(전술 안 씀)도 결과 OK라 이어 감
        GradeResponse acc = judgeLeft("h1h8", 3, analysis(Score.centipawns(-880), "e8d7", "h8a8", "d7c6"));
        assertThat(acc.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(acc.puzzleFinished()).isFalse();
        assertThat(acc.opponentReply()).isEqualTo("e8d7");
    }

    @Test
    void movesLeftOneOrAbsentFinishes() {
        for (Integer left : new Integer[]{null, 1}) {
            GradeResponse r = judgeLeft("d5c7", left, analysis(Score.centipawns(-900), "e8d7", "c7a8", "d7c8"));
            assertThat(r.puzzleFinished()).isTrue();
            assertThat(r.opponentReply()).isNull();
        }
    }

    @Test
    void movesLeftWrongFinishes() {
        GradeResponse r = judgeLeft("e1e2", 3, analysis(Score.centipawns(0), "a8a2"));
        assertThat(r.verdict()).isEqualTo(Verdict.WRONG);
        assertThat(r.puzzleFinished()).isTrue();
        assertThat(r.opponentReply()).isNull();
    }

    // ---------- CONVERT (우세 지키기): 최선이 아니어도 기대 승률을 지키면 정답 — 대국 분석의 마무리 연습
    private static final String QUEEN_UP = "7k/6pp/8/8/8/8/5PPP/3Q2K1 w - - 0 1";

    private GradeResponse convert(String move, int afterCpForBlack, Integer movesLeft) {
        Analysis root = analysis(Score.centipawns(900), "d1d8", "h8g8");   // 최선 +9.00 (기대 승률 약 96%)
        return service.judge(new GradeRequest(QUEEN_UP, move, Goal.CONVERT, null, null, movesLeft),
                Board.fromFen(QUEEN_UP), move, root, analysis(Score.centipawns(afterCpForBlack), "h7h6"));
    }

    @Test
    void convertAcceptsSafeMovesThatKeepTheWin() {
        // +9.00 → +7.00: 최선(BEST 기준이면 오답)이 아니어도 기대 승률은 96% → 93%로 거의 그대로 → 정답
        GradeResponse safe = convert("d1d4", -700, null);
        assertThat(safe.verdict()).isEqualTo(Verdict.CORRECT);
        assertThat(safe.goal()).isEqualTo(Goal.CONVERT);
        assertThat(safe.acceptedMoves()).contains("d1d8", "d1d4");
        // 같은 수가 BEST 목표에서는 오답 (허용 범위 0.9폰을 넘음) — 두 목표가 다르게 채점함
        assertThat(service.judge(new GradeRequest(QUEEN_UP, "d1d4", Goal.BEST, null, null), Board.fromFen(QUEEN_UP), "d1d4",
                analysis(Score.centipawns(900), "d1d8", "h8g8"), analysis(Score.centipawns(-700), "h7h6")).verdict())
                .isEqualTo(Verdict.WRONG);
    }

    @Test
    void convertGradesByWinChanceLoss() {
        // +9.00(96.5%) → +5.50(88.3%): 손실 약 8.2%p → 인정
        GradeResponse slipped = convert("d1d4", -550, null);
        assertThat(slipped.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(slipped.feedback()).contains("우세는 지키지만 조금 줄었습니다 (기대 승률 96% → 88%)");
        // +9.00 → +1.00(59%): 우세를 잃음 → 오답
        GradeResponse thrown = convert("d1d4", -100, null);
        assertThat(thrown.verdict()).isEqualTo(Verdict.WRONG);
        assertThat(thrown.feedback()).contains("우세가 크게 줄었습니다 (기대 승률 96% → 59%)").contains("최선수: d1d8");
        // 엔진 최선수는 둔 뒤 재분석이 낮게 나와도 정답
        assertThat(convert("d1d8", -100, null).verdict()).isEqualTo(Verdict.CORRECT);
    }

    @Test
    void convertContinuesWhileMovesAreLeft() {
        GradeResponse more = convert("d1d4", -700, 6);
        assertThat(more.puzzleFinished()).isFalse();
        assertThat(more.opponentReply()).isEqualTo("h7h6");
        assertThat(convert("d1d4", -700, 1).puzzleFinished()).as("마지막 수").isTrue();
        assertThat(convert("d1d4", -100, 6).puzzleFinished()).as("오답이면 끝").isTrue();
    }
}
