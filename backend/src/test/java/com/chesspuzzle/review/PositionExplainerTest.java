package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import com.chesspuzzle.grading.TacticDetector;
import com.chesspuzzle.review.ReviewJudge.Assessment;
import com.chesspuzzle.review.ReviewJudge.Finding;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 형세 실수의 "왜" (엔진 없이: 분석 결과를 직접 만들어 넣음). */
class PositionExplainerTest {
    final ReviewJudge judge = new ReviewJudge(new TacticDetector());

    private static Analysis line(int cp, String... pv) {
        return line(Score.centipawns(cp), pv);
    }

    private static Analysis line(Score score, String... pv) {
        return new Analysis(List.of(new PvLine(1, score, List.of(pv))), pv[0]);
    }

    /** 기본은 둔 쪽 0 → -200 (블런더 크기). */
    private Assessment explain(String fen, String move, Analysis root, Analysis after, Analysis allowed, Analysis missed) {
        Board b = Board.fromFen(fen);
        Assessment a = judge.assess(b, move, root, after);
        return PositionExplainer.explain(b, Move.fromUci(move), a, root.best().moves(), after.best().moves(), allowed, missed);
    }

    private static List<ReasonCode> codes(Assessment a) {
        return a.findings().stream().map(Finding::code).toList();
    }

    // ---------- 위협 ----------

    /** 흑 나이트가 d5에서 b4로 가면 다음에 c2에서 킹·룩을 함께 노린다. */
    static final String KNIGHT = "4k3/5ppp/8/3n4/8/8/5PPP/R3K3 w - - 0 1";

    @Test
    void quietReplyWithAThreatExplainsTheMistake() {
        Analysis root = line(0, "a1a4", "e8d7", "e1d2"), after = line(200, "d5b4", "e1d2", "b4d5");
        Assessment plain = judge.assess(Board.fromFen(KNIGHT), "h2h3", root, after);
        PositionExplainer.Probes p = PositionExplainer.probes(Board.fromFen(KNIGHT), Move.fromUci("h2h3"), plain);
        assertThat(p.allowed()).isEqualTo("4k3/5ppp/8/8/1n6/7P/5PP1/R3K3 b - - 0 2");   // 백이 한 수 쉼

        Assessment a = explain(KNIGHT, "h2h3", root, after, line(500, "b4c2", "e1d2", "c2a1"), null);
        assertThat(codes(a)).containsExactly(ReasonCode.POSITION_THREAT_ALLOWED);
        Finding f = a.findings().get(0);
        assertThat(f.evidence().gained()).isEqualTo(Map.of(PieceType.ROOK, 1));
        assertThat(ReviewJudge.describe(f, a, "Ra4", "Nb4", "Nc2+"))
                .contains("Nb4").contains("Nc2+부터 룩을 얻는 수순").contains("더 나은 수: Ra4");
    }

    @Test
    void mateThreatIsNamed() {
        Assessment a = explain(KNIGHT, "h2h3", line(0, "a1a4", "e8d7", "e1d2"), line(200, "d5b4", "e1d2", "b4d5"),
                line(Score.mateIn(2), "b4d3", "e1f1", "d3f2"), null);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Ra4", "Nb4", "Nd3+")).contains("2수 메이트");
    }

    @Test
    void farMateIsToldAsThePieceItWins() {
        Assessment a = explain(KNIGHT, "h2h3", line(0, "a1a4", "e8d7", "e1d2"), line(200, "d5b4", "e1d2", "b4d5"),
                line(Score.mateIn(7), "b4c2", "e1d2", "c2a1", "d2d3"), null);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Ra4", "Nb4", "Nc2+")).contains("룩을 얻는").doesNotContain("메이트");
    }

    @Test
    void threatThatWasAlreadyThereIsNotBlamedOnTheReply() {
        // 비숍이 전부터 a1 룩을 노리고 있었고, 응수(킹 이동)는 상관없음
        String fen = "4k3/6b1/8/8/8/8/6PP/R3K3 w - - 0 1";
        Assessment a = explain(fen, "h2h3", line(0, "a1a4", "e8d7", "e1d2"), line(200, "e8d7", "e1d2", "d7e6"),
                line(500, "g7a1", "e1d2", "a1e5"), null);
        assertThat(codes(a)).doesNotContain(ReasonCode.POSITION_THREAT_ALLOWED);
    }

    @Test
    void discoveredThreatCounts() {
        // 나이트가 비켜서면 뒤의 비숍이 룩을 노림
        Board b = Board.fromFen("4k3/6b1/8/4n3/8/8/6PP/R3K3 b - - 0 1");
        assertThat(PositionExplainer.createdBy(b, Move.fromUci("e5c6"), Move.fromUci("g7a1"))).isTrue();
        assertThat(PositionExplainer.createdBy(b, Move.fromUci("e8d7"), Move.fromUci("g7a1"))).isTrue();   // 아직 막혀 있음: 열린 공격이 아님
        Board open = Board.fromFen("4k3/6b1/8/8/8/8/6PP/R3K3 b - - 0 1");
        assertThat(PositionExplainer.createdBy(open, Move.fromUci("e8d7"), Move.fromUci("g7a1"))).isFalse();
    }

    @Test
    void missedThreatOfTheBetterMove() {
        String fen = "r3k3/5ppp/8/8/3N4/8/5PPP/4K3 w - - 0 1";
        Assessment a = explain(fen, "h2h3", line(200, "d4b5", "e8d7", "b5d4"), line(0, "e8d7", "e1d2", "d7d6"),
                null, line(500, "b5c7", "e8d7", "c7a8"));
        assertThat(codes(a)).containsExactly(ReasonCode.POSITION_THREAT_MISSED);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Nb5", "Kd7", "Nc7+")).contains("Nb5").contains("Nc7+부터 룩을 얻는");
    }

    @Test
    void capturesAndChecksAreNotProbed() {
        Board b = Board.fromFen("4k3/8/8/3p4/8/2N5/8/R3K3 w - - 0 1");
        Assessment a = judge.assess(b, "e1d2", line(300, "a1a8", "e8d7", "a8a1"), line(100, "d5d4", "c3b5", "e8d7"));
        PositionExplainer.Probes p = PositionExplainer.probes(b, Move.fromUci("e1d2"), a);
        assertThat(p.missed()).as("추천 수가 체크").isNull();
    }

    // ---------- 폰·구조 ----------

    @Test
    void lostPawn() {
        String fen = "4k3/8/8/3r4/3P4/4K3/8/3R4 w - - 0 1";
        Assessment a = explain(fen, "e3f2", line(100, "e3e4", "d5a5", "d1b1", "a5a4"),
                line(100, "d5a5", "f2e2", "a5d5", "e2f2", "d5a5", "d1d2"), null, null);
        assertThat(codes(a)).doesNotContain(ReasonCode.POSITION_PAWN_LOST);   // 폰이 그대로면 말하지 않음

        a = explain("4k3/8/8/3r4/3P4/4K3/8/7R w - - 0 1", "h1h7", line(100, "h1d1", "d5a5", "d1b1", "a5a4"),
                line(100, "d5d4", "e3e2", "d4a4", "e2e3"), null, null);
        // 엔진 수순을 흉내 낸 값: 룩이 d4 폰을 잡고 되잡히지 않음
        assertThat(codes(a)).containsExactly(ReasonCode.POSITION_PAWN_LOST);
        assertThat(ReviewJudge.describe(a.findings().get(0), a, "Rd1", "Rxd4", null)).contains("폰을 잃습니다").contains("더 나은 수: Rd1");
    }

    static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    @Test
    void centerPawnAndDevelopment() {
        Assessment center = explain(START, "h2h4", line(100, "e2e4", "e7e5", "g1f3"), line(100, "g8f6", "g1f3", "b8c6"), null, null);
        assertThat(codes(center)).containsExactly(ReasonCode.POSITION_CENTER_PUSH);
        assertThat(ReviewJudge.describe(center.findings().get(0), center, "e4", "Nf6")).contains("중앙 폰을 e4로");

        Assessment allowed = explain(START, "h2h4", line(100, "g1f3", "g8f6", "g2g3"), line(100, "e7e5", "g1f3", "b8c6"), null, null);
        assertThat(codes(allowed)).containsExactly(ReasonCode.POSITION_CENTER_ALLOWED);

        Assessment develop = explain(START, "h2h4", line(100, "g1f3", "g8f6", "g2g3"), line(100, "g8f6", "g1f3", "b8c6"), null, null);
        assertThat(codes(develop)).containsExactly(ReasonCode.POSITION_DEVELOPMENT);
        assertThat(ReviewJudge.describe(develop.findings().get(0), develop, "Nf3", "Nf6")).contains("제자리에 있는 나이트를 낼 때");
    }

    @Test
    void losingTheRightToCastle() {
        String fen = "4k3/ppp2ppp/8/8/8/5N2/PPP2PPP/4K2R w K - 0 12";
        Assessment a = explain(fen, "a2a3", line(100, "e1g1", "e8f8", "f1e1"), line(100, "e8d7", "e1d2", "d7d6"), null, null);
        assertThat(codes(a)).containsExactly(ReasonCode.POSITION_CASTLING_LOST);
        Assessment both = explain(fen, "a2a3", line(100, "e1d2", "e8f8", "h1e1"), line(100, "e8d7", "e1d2", "d7d6"), null, null);
        assertThat(codes(both)).as("추천 수순에서도 킹이 움직이면 이유가 아님").doesNotContain(ReasonCode.POSITION_CASTLING_LOST);
    }

    @Test
    void nothingToSayKeepsTheGeneralReason() {
        String fen = "4k3/5ppp/8/8/8/8/5PPP/4K3 w - - 0 40";
        Assessment a = explain(fen, "h2h3", line(100, "g2g3", "e8d7", "g3g4"), line(100, "e8d7", "e1d2", "d7d6"), null, null);
        assertThat(codes(a)).containsExactly(ReasonCode.POSITION);
    }

    @Test
    void goodMovesAreLeftAlone() {
        Assessment a = explain(START, "e2e4", line(30, "e2e4", "e7e5"), line(-30, "e7e5", "g1f3"), null, null);
        assertThat(a.judgment()).isNull();
        assertThat(a.findings()).isEmpty();
    }

    @Test
    void piecesReadNaturally() {
        assertThat(PositionExplainer.pieces(Map.of(PieceType.QUEEN, 1, PieceType.PAWN, 2))).isEqualTo("퀸·폰 2개를");
        assertThat(PositionExplainer.pieces(Map.of(PieceType.KNIGHT, 1))).isEqualTo("나이트를");
        assertThat(PositionExplainer.pieces(Map.of(PieceType.ROOK, 1))).isEqualTo("룩을");
    }
}
