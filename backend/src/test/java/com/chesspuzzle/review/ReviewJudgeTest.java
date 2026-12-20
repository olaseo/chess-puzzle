package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import com.chesspuzzle.grading.TacticDetector;
import com.chesspuzzle.grading.Theme;
import com.chesspuzzle.review.ReviewJudge.Assessment;
import com.chesspuzzle.review.ReviewJudge.Finding;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** 대국 분석 판정 (엔진 없이: 분석 결과를 직접 만들어 넣음). */
class ReviewJudgeTest {
    final ReviewJudge judge = new ReviewJudge(new TacticDetector());

    /** score: 그 포지션에서 둘 차례인 쪽 기준. */
    private static Analysis analysis(Score score, String... moves) {
        return new Analysis(List.of(new PvLine(1, score, List.of(moves))), moves.length == 0 ? null : moves[0]);
    }

    private static Score cp(int v) {
        return Score.centipawns(v);
    }

    private Assessment assess(String fen, String move, Analysis root, Analysis after) {
        return judge.assess(Board.fromFen(fen), move, root, after);
    }

    @Test
    void winPercentCurve() {
        assertThat(ReviewJudge.winPercent(cp(0))).isEqualTo(50.0);
        assertThat(ReviewJudge.winPercent(cp(100))).isCloseTo(59.1, within(0.1));
        assertThat(ReviewJudge.winPercent(cp(300)) + ReviewJudge.winPercent(cp(-300))).isCloseTo(100.0, within(1e-9));
        assertThat(ReviewJudge.winPercent(Score.mateIn(3))).isEqualTo(100.0);
        assertThat(ReviewJudge.winPercent(Score.mateIn(-3))).isEqualTo(0.0);
    }

    @Test
    void judgmentThresholds() {
        assertThat(ReviewJudge.judgment(4.9)).isNull();
        assertThat(ReviewJudge.judgment(5.0)).isEqualTo(Judgment.INACCURACY);
        assertThat(ReviewJudge.judgment(10.0)).isEqualTo(Judgment.MISTAKE);
        assertThat(ReviewJudge.judgment(15.0)).isEqualTo(Judgment.BLUNDER);
    }

    static final String KNIGHT_VS_PAWN = "4k3/8/3p4/8/8/5N2/8/4K3 w - - 0 1";

    @Test
    void engineBestMoveNeverLosesEvenIfReanalysisIsLower() {
        // 둔 수가 엔진 최선수면 둔 뒤 평가가 낮게 나와도 손실 0
        Assessment a = assess(KNIGHT_VS_PAWN, "f3d4", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(100), "e8d7"));
        assertThat(a.playedIsBest()).isTrue();
        assertThat(a.loss()).isEqualTo(0.0);
        assertThat(a.judgment()).isNull();
        assertThat(a.findings()).isEmpty();
    }

    @Test
    void smallLossHasNoJudgment() {
        Assessment a = assess(KNIGHT_VS_PAWN, "f3g5", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(-280), "e8d7"));
        assertThat(a.loss()).isLessThan(ReviewJudge.INACCURACY_LOSS);
        assertThat(a.judgment()).isNull();
    }

    @Test
    void movedPieceIsCaptured() {
        // 나이트를 폰이 잡는 칸으로 옮김
        Assessment a = assess(KNIGHT_VS_PAWN, "f3e5", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(100), "d6e5"));
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).containsExactly(
                new Finding(ReasonCode.MOVED_INTO_CAPTURE, null, null, "e5", PieceType.KNIGHT, 3));
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Nd4", "dxe5"))
                .contains("나이트").contains("e5").contains("dxe5").contains("3점");
    }

    @Test
    void defenderMovedAwayLeavesPieceHanging() {
        // 킹이 비숍 보호를 그만둠 → 상대 룩이 공짜로 잡음
        Assessment a = assess("4k3/8/8/1r6/8/8/1B6/2K5 w - - 0 1", "c1d1",
                analysis(cp(0), "b2d4", "b5b4"), analysis(cp(450), "b5b2"));
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).containsExactly(
                new Finding(ReasonCode.LEFT_HANGING, null, null, "b2", PieceType.BISHOP, 3));
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Bd4", "Rxb2")).contains("b2의 비숍을 보호 없이");
    }

    @Test
    void allowedFork() {
        // 킹이 e1로 가서 나이트 포크(Nc2+: 킹·룩)를 허용
        Assessment a = assess("4k3/8/8/8/1n6/8/5K2/R7 w - - 0 1", "f2e1",
                analysis(cp(400), "a1a4", "b4c6"), analysis(cp(100), "b4c2", "e1d2", "c2a1"));
        assertThat(a.findings()).containsExactly(new Finding(ReasonCode.ALLOWED_TACTIC, Theme.FORK, null, null, null, 5));
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Ra4", "Nc2+")).contains("포크를 허용했습니다 (Nc2+)");
    }

    @Test
    void missedFork() {
        Assessment a = assess("4k3/8/8/8/1n6/8/8/R3K3 b - - 0 1", "e8e7",
                analysis(cp(350), "b4c2", "e1d2", "c2a1", "d2c3"), analysis(cp(200), "a1a4"));
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).containsExactly(new Finding(ReasonCode.MISSED_TACTIC, Theme.FORK, null, null, null, 5));
    }

    @Test
    void missedFreePieceIsNotCalledPin() {
        // 실제 대국 5… Bg7?? (최선 Qxg5): 공짜 나이트. 함께 생기는 폰 핀(g2·d2)은 이름이 되지 않는다
        Assessment a = assess("rnbqkbnr/pp3p1p/3pp1p1/2p3N1/2B1P3/8/PPPP1PPP/RNBQ1RK1 b kq - 1 5", "f8g7",
                analysis(cp(536), "d8g5", "d2d4", "g5d8"), analysis(cp(29), "g5f3"));
        assertThat(a.findings()).extracting(Finding::code, Finding::theme)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(ReasonCode.MISSED_TACTIC, Theme.HANGING_PIECE));
    }

    @Test
    void allowedMate() {
        // 1.e4 e5 2.Bc4 Nc6 3.Qh5 Nf6?? 4.Qxf7#
        Assessment a = assess("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3", "g8f6",
                analysis(cp(-20), "g7g6", "h5f3"), analysis(Score.mateIn(1), "h5f7"));
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).containsExactly(new Finding(ReasonCode.ALLOWED_MATE, null, 1, null, null, null));
    }

    @Test
    void missedMateOnlyCountsWhenWinChanceDrops() {
        String fen = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1";
        // 여전히 크게 이기면(+9) 판정 없음
        Assessment still = assess(fen, "a1a7", analysis(Score.mateIn(1), "a1a8"), analysis(cp(-900), "h7h6"));
        assertThat(still.judgment()).isNull();
        // 이기는 정도가 크게 줄면 메이트 놓침
        Assessment dropped = assess(fen, "a1a7", analysis(Score.mateIn(1), "a1a8"), analysis(cp(-150), "h7h6"));
        assertThat(dropped.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(dropped.findings()).containsExactly(new Finding(ReasonCode.MISSED_MATE, null, 1, null, null, null));
    }

    @Test
    void stalemateInWonPosition() {
        Assessment a = assess("7k/8/8/8/8/8/6Q1/6K1 w - - 0 1", "g2g6", analysis(Score.mateIn(4), "g2g5"), null);
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).extracting(Finding::code).containsExactly(ReasonCode.STALEMATE, ReasonCode.MISSED_MATE);
    }

    @Test
    void checkmatingMoveIsNotAMistake() {
        Assessment a = assess("7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "b1b8", analysis(Score.mateIn(1), "a1a8"), null);
        assertThat(a.played()).isEqualTo(Score.mateIn(1));
        assertThat(a.judgment()).isNull();
    }

    @Test
    void positionalMistakeMentionsBetterCapture() {
        // 최선수가 폰을 잡는 수였는데 다른 수를 둠, 기물 득실 차이는 폰 1개(기준 2 미만)
        Assessment a = assess(KNIGHT_VS_PAWN.replace("3p4/8/8/5N2", "8/8/3p4/5N2"), "f3g5",
                analysis(cp(300), "f3d4", "e8d7"), analysis(cp(-50), "e8d7"));
        assertThat(a.judgment()).isEqualTo(Judgment.BLUNDER);
        assertThat(a.findings()).extracting(Finding::code).containsExactly(ReasonCode.POSITION);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Nxd4", "Kd7"))
                .contains("이기는 형세에서 비슷한 형세로").contains("폰을 잡는 Nxd4");
    }

    @Test
    void shortHorizonFindsMaterialLossHiddenByLongLine() {
        // 최선 수순도 12반수 끝에는 같은 손해(-3)지만, 둔 수는 바로 나이트를 잃는다 → 짧은 구간(6반수)으로 잡아냄
        Assessment a = assess(KNIGHT_VS_PAWN, "f3e5",
                analysis(cp(300), "f3d4", "e8d7", "d4b5", "d7c6", "b5d4", "c6c5", "d4b3", "c5b4", "b3d4", "d6d5", "d4c2", "b4c2"),
                analysis(cp(100), "d6e5"));
        assertThat(a.bestGain()).isEqualTo(-3);
        assertThat(a.playedGain()).isEqualTo(-3);
        assertThat(a.findings()).extracting(Finding::code).containsExactly(ReasonCode.MOVED_INTO_CAPTURE);
    }

    // ---------- 형세 실수의 세부 이유 (이기는 형세가 아님: 최선 +1.50) ----------

    private Assessment positional(String fen, String move, String best, String reply) {
        Assessment a = assess(fen, move, analysis(cp(150), best, reply), analysis(cp(150), reply));
        assertThat(a.judgment()).isNotNull();
        assertThat(a.findings()).hasSize(1);
        return a;
    }

    @Test
    void positionalMistakeDetails() {
        String kingPawn = "8/8/4k3/8/8/4K3/P7/8 w - - 0 1";
        // 엔드게임: 최선은 킹 전진인데 폰을 둠 → 킹 활용
        Assessment activity = positional(kingPawn, "a2a3", "e3d4", "e6d6");
        assertThat(activity.findings().get(0)).isEqualTo(
                new Finding(ReasonCode.POSITION_KING_ACTIVITY, null, null, "d4", null, null));
        assertThat(ReviewJudge.describe(activity.findings().get(0), activity, "Kd4", "Kd6"))
                .contains("킹을 움직일 때를 놓쳤습니다").contains("킹을 d4 칸으로 옮기는 Kd4");
        // 둔 수도 킹이면 "킹이 갈 칸"을 짚는다 (킹 활용이라고 하지 않음)
        Assessment square = positional(kingPawn, "e3f3", "e3d4", "e6d6");
        assertThat(square.findings().get(0).code()).isEqualTo(ReasonCode.POSITION_KING_SQUARE);
        assertThat(ReviewJudge.describe(square.findings().get(0), square, "Kd4", "Kd6"))
                .contains("킹을 옮길 칸을 잘못 골랐습니다").contains("d4 칸으로 옮기는 Kd4");

        // 최선이 내 통과한 폰 전진
        Assessment push = positional("4k3/8/8/8/8/8/P7/4K2R w - - 0 1", "h1h2", "a2a4", "e8d7");
        assertThat(push.findings().get(0)).isEqualTo(
                new Finding(ReasonCode.POSITION_PASSER_PUSH, null, null, "a2", null, null));
        assertThat(ReviewJudge.describe(push.findings().get(0), push, "a4", "Kd7")).contains("a2 폰을 미는 a4");

        // 상대 최선 응수가 상대 통과한 폰 전진
        Assessment stop = positional("4k3/p7/8/8/8/8/8/4K2R w - - 0 1", "h1h2", "h1a1", "a7a5");
        assertThat(stop.findings().get(0)).isEqualTo(
                new Finding(ReasonCode.POSITION_PASSER_STOP, null, null, "a7", null, null));
        assertThat(ReviewJudge.describe(stop.findings().get(0), stop, "Ra1", "a5"))
                .contains("a7의 통과한 폰을 밉니다(a5)").contains("더 나은 수: Ra1");

        // 상대 최선 응수가 체크
        Assessment check = positional("4k3/8/8/8/8/5N2/r7/4K3 w - - 0 1", "f3g5", "f3d4", "a2a1");
        assertThat(check.findings().get(0).code()).isEqualTo(ReasonCode.POSITION_CHECK);
        assertThat(ReviewJudge.describe(check.findings().get(0), check, "Nd4", "Ra1+"))
                .contains("최선 응수는 Ra1+ 체크입니다").contains("더 나은 수: Nd4");

        // 같은 칸을 다른 기물로 되잡는 것이 최선
        Assessment recapture = positional("4k3/8/8/3p4/2P1P3/8/8/4K3 w - - 0 1", "e4d5", "c4d5", "e8d7");
        assertThat(recapture.findings().get(0)).isEqualTo(
                new Finding(ReasonCode.POSITION_RECAPTURE, null, null, "d5", PieceType.PAWN, null));
        assertThat(ReviewJudge.describe(recapture.findings().get(0), recapture, "cxd5", "Kd7"))
                .contains("d5의 기물은 다른 기물로 잡는 것이 나았습니다").contains("폰으로 잡는 cxd5");
    }

    @Test
    void positionalFallbackNamesTheReply() {
        Assessment a = positional(KNIGHT_VS_PAWN, "f3g5", "f3d4", "e8d7");
        assertThat(a.findings()).extracting(Finding::code).containsExactly(ReasonCode.POSITION);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Nd4", "Kd7")).contains("상대의 최선 응수는 Kd7");
    }

    // ---------- 이기는 형세에서 흔들린 수: 어긴 원칙 ----------

    private ReasonCode slip(String fen, String move, Analysis root, Analysis after) {
        Assessment a = assess(fen, move, root, after);
        assertThat(a.judgment()).isNotNull();
        assertThat(a.findings()).hasSize(1);
        return a.findings().get(0).code();
    }

    @Test
    void winningSlipNamesTheBrokenPrinciple() {
        // 반격 허용: 조용한 수를 뒀더니 상대 룩이 1선 체크
        String rookFen = "4k3/8/8/8/8/5N2/r7/4K3 w - - 0 1";
        Assessment counter = assess(rookFen, "f3g5", analysis(cp(600), "f3d4", "e8d7"), analysis(cp(-150), "a2a1", "e1e2"));
        assertThat(counter.findings()).containsExactly(new Finding(ReasonCode.WINNING_COUNTERPLAY, null, null, null, null, null));
        assertThat(ReviewJudge.describe(counter.findings().get(0), counter, "Nd4", "Ra1+"))
                .contains("반격을 줬습니다: Ra1+ 체크가 들어옵니다").contains("더 나은 수: Nd4");

        // 필요 없는 체크: 체크를 걸었지만 최선은 조용한 수
        assertThat(slip("4k3/8/8/8/8/5N2/8/4K2R w - - 0 1", "h1h8",
                analysis(cp(600), "f3d4", "e8d7"), analysis(cp(-150), "e8e7"))).isEqualTo(ReasonCode.WINNING_CHECK);

        // 욕심: 최선은 조용한 수였는데 폰을 잡음
        assertThat(slip("4k3/8/3p4/8/4N3/8/8/4K3 w - - 0 1", "e4d6",
                analysis(cp(600), "e4c3", "e8d7"), analysis(cp(-150), "e8e7"))).isEqualTo(ReasonCode.WINNING_GREED);

        // 교환 회피: 룩+나이트 대 룩으로 앞서는데 룩 교환(최선)을 피함
        Assessment trade = assess("3rk3/8/8/8/8/8/8/3RKN2 w - - 0 1", "f1e3",
                analysis(cp(500), "d1d8", "e8d8"), analysis(cp(-100), "e8f7"));
        assertThat(trade.findings()).containsExactly(
                new Finding(ReasonCode.WINNING_AVOIDED_TRADE, null, null, null, PieceType.ROOK, null));
        assertThat(ReviewJudge.describe(trade.findings().get(0), trade, "Rxd8+", "Kf7")).contains("룩 교환(Rxd8+)을 피했습니다");

        // 엔드게임 기본: 최선이 킹 전진
        assertThat(slip("8/8/4k3/8/8/4K3/4P3/8 w - - 0 1", "e3f3",
                analysis(cp(700), "e3d4", "e6d6"), analysis(cp(-200), "e6e5"))).isEqualTo(ReasonCode.WINNING_ENDGAME);

        // 어느 것도 아니면 일반 (이기는 형세에서 우세를 줄임)
        Assessment plain = assess(KNIGHT_VS_PAWN, "f3g5", analysis(cp(600), "f3d4", "e8d7"), analysis(cp(-150), "e8d7"));
        assertThat(plain.findings()).extracting(Finding::code).containsExactly(ReasonCode.WINNING_SLIP);
        assertThat(ReviewJudge.describe(plain.findings().get(0), plain, "Nd4", "Kd7")).contains("이기는 형세 → 유리한 형세").contains("더 나은 수: Nd4.");

        // 이기는 형세가 아니면(최선 75%) 예전처럼 형세 실수
        assertThat(slip(KNIGHT_VS_PAWN, "f3g5", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(-50), "e8d7")))
                .isEqualTo(ReasonCode.POSITION);
    }

    @Test
    void passedPawn() {
        Board b = Board.fromFen("4k3/p7/8/1P6/4p3/8/4PP2/4K3 w - - 0 1");
        assertThat(ReviewJudge.isPassedPawn(b, com.chesspuzzle.chess.Square.parse("b5"), com.chesspuzzle.chess.Color.WHITE))
                .as("a7 폰이 옆줄 앞에 있음").isFalse();
        assertThat(ReviewJudge.isPassedPawn(b, com.chesspuzzle.chess.Square.parse("f2"), com.chesspuzzle.chess.Color.WHITE))
                .as("e4 폰이 옆줄 앞에 있음").isFalse();
        assertThat(ReviewJudge.isPassedPawn(b, com.chesspuzzle.chess.Square.parse("a7"), com.chesspuzzle.chess.Color.BLACK))
                .as("b5 폰은 뒤쪽(이미 지나침)이 아니라 앞쪽 옆줄").isFalse();
        Board free = Board.fromFen("4k3/8/8/1P6/8/8/8/4K3 w - - 0 1");
        assertThat(ReviewJudge.isPassedPawn(free, com.chesspuzzle.chess.Square.parse("b5"), com.chesspuzzle.chess.Color.WHITE)).isTrue();
    }

    @Test
    void convertGoalUsesTheSameBoundariesAsReviewJudgments() {
        assertThat(com.chesspuzzle.grading.GradingService.CONVERT_FULL_LOSS).isEqualTo(ReviewJudge.INACCURACY_LOSS);
        assertThat(com.chesspuzzle.grading.GradingService.CONVERT_OK_LOSS).isEqualTo(ReviewJudge.MISTAKE_LOSS);
    }

    // ---------- 좋은 수 ----------

    @Test
    void forkThatWinsMaterialIsPraised() {
        Assessment a = assess("4k3/8/8/8/1n6/8/8/R3K3 b - - 0 1", "b4c2",
                analysis(cp(350), "b4c2", "e1d2", "c2a1", "d2c3"), analysis(cp(-350), "e1d2", "c2a1", "d2c3", "a1b3"));
        assertThat(a.judgment()).isNull();
        assertThat(a.praise()).isEqualTo(new ReviewJudge.Praise(ReviewJudge.PraiseCode.FOUND_TACTIC, Theme.FORK, null, null, 5));
        assertThat(ReviewJudge.describe(a.praise(), "Ke1")).isEqualTo("포크로 기물 5점을 얻습니다.");
    }

    @Test
    void recaptureInATradeIsNotATactic() {
        // 상대가 내 나이트를 잡은(3점) 바로 뒤 보호 없는 그 비숍을 되잡음(+3): 교환일 뿐 → 좋은 수 아님
        Assessment theirCapture = assess("4k3/8/8/8/6b1/5N2/8/3QK3 b - - 0 1", "g4f3",
                analysis(cp(0), "g4f3", "d1f3"), analysis(cp(0), "d1f3", "e8e7"));
        Assessment recapture = assess("4k3/8/8/8/8/5b2/8/3QK3 w - - 0 1", "d1f3",
                analysis(cp(0), "d1f3", "e8e7"), analysis(cp(0), "e8e7"));
        assertThat(theirCapture.captured()).isEqualTo(3);
        assertThat(recapture.praise().code()).isEqualTo(ReviewJudge.PraiseCode.FOUND_TACTIC);   // 수 하나만 보면 후보
        assertThat(ReviewJudge.praises(java.util.List.of(theirCapture, recapture))).containsExactly(null, null);
        // 앞 수가 잡은 것이 없으면 그대로 좋은 수
        Assessment quiet = assess(KNIGHT_VS_PAWN, "f3d4", analysis(cp(0), "f3d4"), analysis(cp(0), "e8d7"));
        assertThat(ReviewJudge.praises(java.util.List.of(quiet, recapture)).get(1).code())
                .isEqualTo(ReviewJudge.PraiseCode.FOUND_TACTIC);
    }

    @Test
    void quietBestMoveIsNotPraised() {
        Assessment a = assess(KNIGHT_VS_PAWN, "f3d4", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(-300), "e8d7"));
        assertThat(a.praise()).isNull();
    }

    @Test
    void sacrificeKeepsEvalWhileGivingMaterial() {
        // 룩으로 나이트를 잡고 되잡힘(교환 희생): 4반수 뒤 기물 -2, 평가는 여전히 좋음
        String fen = "4k3/8/2p5/3n4/8/8/8/3RK3 w - - 0 1";
        Assessment a = assess(fen, "d1d5", analysis(cp(150), "d1d5", "c6d5", "e1d2", "e8d7"),
                analysis(cp(-150), "c6d5", "e1d2", "e8d7", "d2d3"));
        assertThat(a.praise()).isEqualTo(new ReviewJudge.Praise(ReviewJudge.PraiseCode.SACRIFICE, null, null, PieceType.ROOK, 2));
        assertThat(ReviewJudge.describe(a.praise(), "")).contains("룩을 내주는 희생");
        // 같은 수라도 평가가 나쁘면(지는 형세) 희생으로 꼽지 않음
        Assessment losing = assess(fen, "d1d5", analysis(cp(-300), "d1d5", "c6d5", "e1d2", "e8d7"),
                analysis(cp(300), "c6d5", "e1d2", "e8d7", "d2d3"));
        assertThat(losing.praise()).isNull();
    }

    @Test
    void mateIsPraisedOnceAndPunishingABlunderCounts() {
        String fen = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1";
        Assessment found = assess(fen, "a1a8", analysis(Score.mateIn(1), "a1a8"), null);
        assertThat(found.praise().code()).isEqualTo(ReviewJudge.PraiseCode.FOUND_MATE);
        assertThat(ReviewJudge.describe(found.praise(), "")).isEqualTo("메이트를 찾았습니다.");

        // 내 수(메이트 수순 시작) → 상대 수 → 내 수(메이트 계속): 첫 수만 좋은 수
        Assessment start = assess("6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1", "d1d8",
                analysis(Score.mateIn(2), "d1d8", "g8h7"), analysis(Score.mateIn(-1), "g8h7"));
        Assessment reply = assess(KNIGHT_VS_PAWN, "f3d4", analysis(cp(0), "f3d4"), analysis(cp(0), "e8d7"));
        assertThat(ReviewJudge.praises(java.util.List.of(start, reply, found)))
                .extracting(p -> p == null ? null : p.code())
                .containsExactly(ReviewJudge.PraiseCode.FOUND_MATE, null, null);

        // 상대가 나이트를 그냥 내준 뒤(블런더) 손실 없이 응수 → 응징. 조용한 수 뒤라면 아님
        Assessment blunder = assess(KNIGHT_VS_PAWN, "f3e5", analysis(cp(300), "f3d4", "e8d7"), analysis(cp(100), "d6e5"));
        Assessment punish = assess("4k3/8/3p4/4N3/8/8/8/4K3 b - - 0 1", "e8e7", analysis(cp(100), "d6e5"), analysis(cp(-90), "e5f3"));
        assertThat(ReviewJudge.praises(java.util.List.of(blunder, punish))).extracting(p -> p == null ? null : p.code())
                .containsExactly(null, ReviewJudge.PraiseCode.PUNISHED);
        assertThat(ReviewJudge.praises(java.util.List.of(reply, punish))).containsExactly(null, null);
        assertThat(ReviewJudge.describe(ReviewJudge.praises(java.util.List.of(blunder, punish)).get(1), "Ne5"))
                .isEqualTo("상대의 실수(Ne5)를 놓치지 않고 정확히 응수했습니다.");
    }

    @Test
    void phases() {
        Board start = Board.fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1");
        assertThat(ReviewJudge.phase(start, 10)).isEqualTo(Phase.OPENING);
        assertThat(ReviewJudge.phase(start, 11)).isEqualTo(Phase.MIDDLEGAME);
        Board rooks = Board.fromFen("4k3/pp3ppp/8/8/8/8/PP3PPP/R1R1K1B1 w - - 0 30");   // 백 13, 흑 0
        assertThat(ReviewJudge.phase(rooks, 30)).isEqualTo(Phase.ENDGAME);
        Board queens = Board.fromFen("3qk3/pp3ppp/8/8/8/8/PP3PPP/R1RQK3 w - - 0 30");   // 백 19
        assertThat(ReviewJudge.phase(queens, 30)).isEqualTo(Phase.MIDDLEGAME);
    }
}
