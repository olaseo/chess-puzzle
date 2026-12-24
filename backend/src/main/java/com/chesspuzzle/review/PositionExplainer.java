package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.chess.Square;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.review.ReviewJudge.Assessment;
import com.chesspuzzle.review.ReviewJudge.Finding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 기물·메이트 이유가 없는 실수(형세 실수·이기는 형세에서 흔들림)에 "왜"를 붙인다. 엔진은 부르지 않는다 — 확인용 분석은 ReviewService가 넘긴다.
 * <ol>
 *   <li>위협: 한쪽이 한 수를 쉰다고 하고 분석해, 조용한 수가 다음에 무엇을 노리는지 확인 (상대 응수 / 추천 수)</li>
 *   <li>폰 손익: ReviewJudge가 기물 손해로 보지 않는 1점 차이</li>
 *   <li>구조: 캐슬링 권리·맞바꿈·중앙 폰·전개·룩의 열린 줄 — 최선수·응수가 실제로 하는 일만 말한다</li>
 * </ol>
 * 규칙이 확인한 사실만 문장으로 쓴다. 기준과 근거: docs/DECISIONS.md "왜 나쁜 수인지".
 */
final class PositionExplainer {
    /** 위협으로 말하는 최소 이득 (폰 단위). 기물 손해 기준과 같은 값. */
    static final int THREAT_GAIN = ReviewJudge.MATERIAL_SWING;
    /** 이보다 먼 메이트 위협은, 기물을 얻는 수순이면 기물로 말한다. */
    static final int NEAR_MATE = 3;
    /** 캐슬링 권리를 잃는지 보는 수순 길이 (반수). */
    static final int KING_PLIES = 4;
    /** 이유는 한 수에 이만큼까지. */
    static final int MAX_FINDINGS = 3;

    private PositionExplainer() {
    }

    /**
     * 이유를 뒷받침하는 사실. gained·lost: 문장의 주어가 얻은 / 내준 기물(같은 종류끼리 맞바꾼 것은 뺌).
     * fen·line: 판에서 보여 줄 위협 수순 (UCI, 없으면 null·빈 목록). mateIn: 위협이 메이트면 수.
     */
    record Evidence(Map<PieceType, Integer> gained, Map<PieceType, Integer> lost, Integer mateIn, String fen, List<String> line) {
    }

    /** 확인용 분석이 필요한 두 포지션 (필요 없거나 만들 수 없으면 null). 둘 다 "한 수 쉰" 포지션. */
    record Probes(String allowed, String missed) {
        static final Probes NONE = new Probes(null, null);
    }

    static boolean applies(Assessment a) {
        if (a.judgment() == null || a.findings().isEmpty()) return false;
        String code = a.findings().get(0).code().name();
        return code.startsWith("POSITION") || code.startsWith("WINNING");
    }

    /**
     * allowed: 상대 최선 응수 뒤 내가 쉬면 상대가 무엇을 하는가. missed: 추천 수 뒤 상대가 쉬면 내가 무엇을 하는가.
     * 잡는 수는 뺀다 — 쉬면 되잡기를 포기한 것이 되어, 맞바꿈일 뿐인 수가 위협처럼 보인다.
     */
    static Probes probes(Board before, Move played, Assessment a) {
        if (!applies(a)) return Probes.NONE;
        Board after = before.apply(played);
        String allowed = a.reply() == null ? null : quietThenPass(after, Move.fromUci(a.reply()));
        String missed = a.bestMove() == null ? null : quietThenPass(before, Move.fromUci(a.bestMove()));
        return new Probes(allowed, missed);
    }

    private static String quietThenPass(Board b, Move m) {
        if (MaterialLine.isCapture(b, m) || m.promotion() != null) return null;
        Board next = b.apply(m);
        return next.inCheck(next.sideToMove()) ? null : passed(next);
    }

    /** 같은 배치에서 차례만 넘긴 FEN (앙파상 권리는 사라짐). 차례인 쪽이 체크가 아닐 때만 쓴다. */
    static String passed(Board b) {
        String[] f = b.toFen().split(" ");
        return f[0] + " " + (f[1].equals("w") ? "b" : "w") + " " + f[2] + " - 0 " + f[5];
    }

    /** 한 수 쉰 포지션의 분석에서 위협을 읽는다. 짧은·긴 구간 모두에서 기물이 늘거나 메이트일 때만 (없으면 null). */
    static Evidence threat(String fen, Analysis probe) {
        if (fen == null || probe == null || probe.best() == null || probe.best().firstMove() == null) return null;
        Board b = Board.fromFen(fen);
        List<String> line = probe.best().moves();
        Evidence mate = probe.best().score().isWinningMate() ? new Evidence(Map.of(), Map.of(), probe.best().score().mate(), fen, line) : null;
        if (mate != null && mate.mateIn() <= NEAR_MATE) return mate;
        MaterialLine now = MaterialLine.near(b, line);
        if (now.gain() < THREAT_GAIN || MaterialLine.far(b, line).gain() < THREAT_GAIN) return mate;
        return evidence(now, fen, line);   // 먼 메이트보다 당장 얻는 기물이 알아보기 쉬움
    }

    private static Evidence evidence(MaterialLine m, String fen, List<String> line) {
        return new Evidence(m.gained(), m.lost(), null, fen, line);
    }

    /**
     * 위협이 그 조용한 수(quiet)에서 나온 것인가: 위협의 첫 수를 두는 기물이 방금 움직였거나, 그 공격이 이 수로 새로 열렸거나,
     * 방금 움직인 기물이 같은 칸을 함께 노린다. 아니면 전부터 있던 위협이라 "이 수에 위협이 있다"고 말하지 않는다.
     */
    static boolean createdBy(Board beforeQuiet, Move quiet, Move threat) {
        if (threat.from() == quiet.to()) return true;
        if (!beforeQuiet.attacksFrom(threat.from()).contains(threat.to())) return true;
        return beforeQuiet.apply(quiet).attacksFrom(quiet.to()).contains(threat.to());
    }

    private static Evidence threat(Board beforeQuiet, String quiet, String fen, Analysis probe) {
        Evidence e = threat(fen, probe);
        return e != null && createdBy(beforeQuiet, Move.fromUci(quiet), Move.fromUci(e.line().get(0))) ? e : null;
    }

    /**
     * 이유를 다시 정한다. allowed·missed: probes()가 준 포지션의 분석 (없으면 null).
     * 기물 손해·이득 이유에는 무엇을 주고받았는지만 붙인다.
     */
    static Assessment explain(Board before, Move played, Assessment a, List<String> rootLine, List<String> replyLine,
                              Analysis allowed, Analysis missed) {
        if (a.judgment() == null) return a;
        List<String> playedLine = new ArrayList<>();
        playedLine.add(played.uci());
        playedLine.addAll(replyLine);
        if (!applies(a)) return a.withFindings(a.findings().stream().map(f -> withSwing(before, f, rootLine, playedLine)).toList());

        Probes p = probes(before, played, a);
        List<Finding> why = new ArrayList<>();
        Evidence ta = threat(before.apply(played), a.reply(), p.allowed(), allowed);
        if (ta != null) why.add(Finding.of(ReasonCode.POSITION_THREAT_ALLOWED, ta));
        MaterialLine best = MaterialLine.near(before, rootLine), mine = MaterialLine.near(before, playedLine);
        if (a.bestGain() > a.playedGain()) {
            if (mine.gain() < 0 && a.playedGain() < 0 && best.gain() > mine.gain()) {
                why.add(Finding.of(ReasonCode.POSITION_PAWN_LOST, evidence(mine, null, List.of())));
            } else if (best.gain() == 1 && a.bestGain() > 0 && mine.gain() <= 0) {
                why.add(Finding.of(ReasonCode.POSITION_PAWN_MISSED, evidence(best, null, List.of())));
            }
        }
        Evidence tm = threat(before, a.bestMove(), p.missed(), missed);
        if (tm != null) why.add(Finding.of(ReasonCode.POSITION_THREAT_MISSED, tm));

        boolean generic = a.findings().get(0).code() == ReasonCode.POSITION;
        if (generic && why.isEmpty()) {
            Finding s = structure(before, played, a, rootLine, replyLine);
            if (s != null) why.add(s);
        }
        List<Finding> out = new ArrayList<>();
        if (!generic || why.isEmpty()) out.addAll(a.findings());
        out.addAll(why);
        return a.withFindings(List.copyOf(out.subList(0, Math.min(out.size(), MAX_FINDINGS))));
    }

    /** LOST_MATERIAL·MISSED_MATERIAL: 이유에 쓴 점수와 같은 구간에서 무엇을 주고받는지. */
    private static Finding withSwing(Board before, Finding f, List<String> rootLine, List<String> playedLine) {
        boolean lost = f.code() == ReasonCode.LOST_MATERIAL;
        if (!lost && f.code() != ReasonCode.MISSED_MATERIAL) return f;
        List<String> line = lost ? playedLine : rootLine;
        int want = lost ? -f.amount() : f.amount();
        for (MaterialLine m : List.of(MaterialLine.far(before, line), MaterialLine.near(before, line))) {
            if (m.gain() == want) return f.withEvidence(evidence(m, null, List.of()));
        }
        return f;
    }

    /** 최선수·응수가 하는 일로 말할 수 있는 것 하나 (없으면 null). */
    private static Finding structure(Board before, Move played, Assessment a, List<String> rootLine, List<String> replyLine) {
        if (a.bestMove() == null) return null;
        Color me = before.sideToMove();
        Move best = Move.fromUci(a.bestMove());
        Move reply = a.reply() == null ? null : Move.fromUci(a.reply());
        Board after = before.apply(played);
        List<String> playedLine = new ArrayList<>();
        playedLine.add(played.uci());
        playedLine.addAll(replyLine);

        // 1) 캐슬링: 한쪽 수순에서만 킹이 캐슬링 전에 움직임
        if (canCastle(before, me) && kingWalks(before, playedLine, me) && !kingWalks(before, rootLine, me)) {
            return Finding.of(ReasonCode.POSITION_CASTLING_LOST, null);
        }
        if (canCastle(before, me.opposite()) && kingWalks(before, rootLine, me.opposite()) && !kingWalks(before, playedLine, me.opposite())) {
            return Finding.of(ReasonCode.POSITION_CASTLING_DENIED, null);
        }
        // 2) 맞바꿈: 둔 수가 같은 값의 기물을 바꾸게 함 (최선은 그 칸에서 잡는 수가 아님)
        Finding trade = trade(before, after, played, best, reply, replyLine);
        if (trade != null) return trade;
        // 3) 중앙 폰 전진
        boolean endgame = ReviewJudge.phase(before, ReviewJudge.OPENING_MOVES + 1) == Phase.ENDGAME;
        if (!endgame && isCenterPush(before, best)) {
            return new Finding(ReasonCode.POSITION_CENTER_PUSH, null, null, Square.name(best.to()), PieceType.PAWN, null);
        }
        if (!endgame && reply != null && isCenterPush(after, reply)) {
            return new Finding(ReasonCode.POSITION_CENTER_ALLOWED, null, null, Square.name(reply.to()), PieceType.PAWN, null);
        }
        // 4) 오프닝 전개
        if (fullmove(before) <= ReviewJudge.OPENING_MOVES && develops(before, best) && !develops(before, played)) {
            return new Finding(ReasonCode.POSITION_DEVELOPMENT, null, null, null, before.pieceAt(best.from()).type(), null);
        }
        // 5) 룩을 내 폰이 없는 줄로
        Piece bp = before.pieceAt(best.from());
        if (bp.type() == PieceType.ROOK && !MaterialLine.isCapture(before, best) && Square.file(best.from()) != Square.file(best.to())
                && !hasPawn(before, Square.file(best.to()), me) && hasPawn(before, Square.file(best.from()), me)) {
            return new Finding(ReasonCode.POSITION_ROOK_FILE, null, null, Square.name(best.to()), PieceType.ROOK, null);
        }
        return null;
    }

    private static Finding trade(Board before, Board after, Move played, Move best, Move reply, List<String> replyLine) {
        if (reply == null || reply.to() != played.to() || best.to() == played.to()) return null;
        Piece mine = after.pieceAt(played.to());
        if (mine == null || mine.type().value() < ReviewJudge.MIN_CAPTURED_VALUE) return null;
        Piece taken = before.pieceAt(played.to());
        Piece theirs;
        if (taken != null) {
            theirs = taken;                                        // 내가 잡고 상대가 되잡음
        } else {
            if (replyLine.size() < 2 || Move.fromUci(replyLine.get(1)).to() != played.to()) return null;
            theirs = after.pieceAt(reply.from());                  // 상대가 잡고 내가 되잡음
        }
        if (theirs.type().value() != mine.type().value()) return null;
        return new Finding(ReasonCode.POSITION_TRADE, null, null, Square.name(played.to()), mine.type(), null,
                new Evidence(Map.of(theirs.type(), 1), Map.of(mine.type(), 1), null, null, List.of()));
    }

    // ---------- 판에서 읽는 사실 ----------

    /** d·e 폰을 자기 쪽에서 센 4·5번째 줄로 미는 수 (잡는 수 제외). */
    static boolean isCenterPush(Board b, Move m) {
        Piece p = b.pieceAt(m.from());
        int file = Square.file(m.to());
        int rank = p.color() == Color.WHITE ? Square.rank(m.to()) : 7 - Square.rank(m.to());
        return p.type() == PieceType.PAWN && !MaterialLine.isCapture(b, m) && (file == 3 || file == 4) && (rank == 3 || rank == 4);
    }

    /** 캐슬링이거나, 첫 줄에 있던 나이트·비숍을 처음 내는 수. */
    static boolean develops(Board b, Move m) {
        Piece p = b.pieceAt(m.from());
        int home = p.color() == Color.WHITE ? 0 : 7;
        if (isCastling(b, m)) return true;
        return (p.type() == PieceType.KNIGHT || p.type() == PieceType.BISHOP)
                && Square.rank(m.from()) == home && Square.rank(m.to()) != home;
    }

    private static boolean isCastling(Board b, Move m) {
        return b.pieceAt(m.from()).type() == PieceType.KING && Math.abs(Square.file(m.from()) - Square.file(m.to())) == 2;
    }

    /** 수순 앞부분에서 c의 킹이 캐슬링이 아닌 수로 움직이는가 (먼저 캐슬링하면 아님). */
    private static boolean kingWalks(Board root, List<String> line, Color c) {
        Board b = root;
        for (String uci : head(line, KING_PLIES)) {
            Move m = Move.fromUci(uci);
            Piece p = b.pieceAt(m.from());
            if (p.type() == PieceType.KING && p.color() == c) return !isCastling(b, m);
            b = b.apply(m);
        }
        return false;
    }

    private static boolean canCastle(Board b, Color c) {
        String rights = b.toFen().split(" ")[2];
        return c == Color.WHITE ? rights.contains("K") || rights.contains("Q") : rights.contains("k") || rights.contains("q");
    }

    private static int fullmove(Board b) {
        return Integer.parseInt(b.toFen().split(" ")[5]);
    }

    private static boolean hasPawn(Board b, int file, Color c) {
        for (int r = 0; r < 8; r++) {
            Piece p = b.pieceAt(Square.of(file, r));
            if (p != null && p.type() == PieceType.PAWN && p.color() == c) return true;
        }
        return false;
    }

    private static List<String> head(List<String> line, int plies) {
        return line.subList(0, Math.min(line.size(), plies));
    }

    // ---------- 문장 조각 ----------

    /** "퀸을 얻는", "룩을 얻고 비숍을 내주는", "3수 메이트". */
    static String goal(Evidence e) {
        if (e.mateIn() != null) return e.mateIn() + "수 메이트";
        return exchange(e.gained(), "얻", e.lost(), "내주는") + " 수순";
    }

    /** 잃은 쪽 문장: "룩을 잃습니다", "룩을 잃고 비숍을 얻습니다". */
    static String losing(Evidence e) {
        return e.gained().isEmpty() ? pieces(e.lost()) + " 잃습니다" : pieces(e.lost()) + " 잃고 " + pieces(e.gained()) + " 얻습니다";
    }

    /** 얻을 수 있던 쪽 문장: "룩을 얻을 수", "룩을 비숍·폰과 바꿔 …" 대신 "룩을 얻고 비숍을 내줄 수". */
    static String winning(Evidence e) {
        return e.lost().isEmpty() ? pieces(e.gained()) + " 얻을 수" : pieces(e.gained()) + " 얻고 " + pieces(e.lost()) + " 내줄 수";
    }

    private static String exchange(Map<PieceType, Integer> gained, String gain, Map<PieceType, Integer> lost, String give) {
        return lost.isEmpty() ? pieces(gained) + " " + gain + "는" : pieces(gained) + " " + gain + "고 " + pieces(lost) + " " + give;
    }

    /** 값이 큰 기물부터: "퀸·폰 2개를" (목적격 조사 포함). */
    static String pieces(Map<PieceType, Integer> m) {
        List<String> names = new ArrayList<>();
        String particle = "을";
        for (int i = PieceType.values().length - 1; i >= 0; i--) {
            PieceType t = PieceType.values()[i];
            int n = m.getOrDefault(t, 0);
            if (n == 0) continue;
            names.add(ReviewJudge.pieceName(t) + (n > 1 ? " " + n + "개" : ""));
            particle = n > 1 || t == PieceType.KNIGHT ? "를" : "을";
        }
        return String.join("·", names) + particle;
    }
}
