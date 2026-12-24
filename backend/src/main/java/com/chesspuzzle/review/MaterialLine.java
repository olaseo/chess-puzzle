package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.grading.GradingService;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 엔진 수순에서 기물 득실을 센다. 정해진 길이에서 그냥 자르면 맞바꾸는 도중(되잡기 직전)에 걸려
 * "퀸을 잃습니다" 같은 거짓이 나오므로, 그 길이 안에서 교환이 끝난 마지막 지점까지만 센다.
 * (길이를 넘겨 교환이 끝날 때까지 세는 방식은 킹스 갬빗 2.f4에 "나이트를 잃습니다"처럼 먼 수순을 단정하게 되어 쓰지 않음.)
 * 채점(GradingService.materialGain)은 그대로 둔다. 근거: docs/DECISIONS.md "왜 나쁜 수인지".
 *
 * @param gain   둘 차례인 쪽이 얻은 기물 점수 (음수면 손해)
 * @param gained 얻은 기물, lost: 내준 기물 (맞바꾼 것은 뺌. 나이트와 비숍은 같은 값으로 봄. 승격은 "폰을 내주고 퀸을 얻음")
 */
record MaterialLine(int gain, Map<PieceType, Integer> gained, Map<PieceType, Integer> lost) {

    /** 바로 이어지는 교환 (6반수). */
    static MaterialLine near(Board root, List<String> line) {
        return of(root, line, ReviewJudge.SHORT_PLIES);
    }

    /** 채점과 같은 긴 구간 (12반수). */
    static MaterialLine far(Board root, List<String> line) {
        return of(root, line, GradingService.MAX_PV_PLIES);
    }

    static MaterialLine of(Board root, List<String> line, int maxPlies) {
        Board settled = root, b = root;
        for (int i = 0; i < Math.min(line.size(), maxPlies); i++) {
            Move m = Move.fromUci(line.get(i));
            boolean capture = isCapture(b, m);
            b = b.apply(m);
            boolean quiet = i + 1 < line.size() ? !forcing(b, Move.fromUci(line.get(i + 1))) && !b.inCheck(b.sideToMove())
                    : !(capture && b.isAttacked(m.to(), b.sideToMove()));   // 수순이 여기서 끝남: 되잡힐 수 있으면 아직 도중
            if (quiet) settled = b;
        }
        return compare(root, settled);
    }

    /** 잡기·승격·체크: 이런 수가 이어지면 아직 주고받는 중으로 본다. */
    private static boolean forcing(Board b, Move m) {
        return m.promotion() != null || isCapture(b, m) || b.apply(m).inCheck(b.sideToMove().opposite());
    }

    static boolean isCapture(Board b, Move m) {
        Piece mover = b.pieceAt(m.from());
        return b.pieceAt(m.to()) != null
                || mover.type() == PieceType.PAWN && (m.from() - m.to()) % 8 != 0;   // 앙파상 포함
    }

    private static MaterialLine compare(Board root, Board end) {
        Color me = root.sideToMove();
        Map<PieceType, Integer> gained = new EnumMap<>(PieceType.class), lost = new EnumMap<>(PieceType.class);
        for (PieceType t : PieceType.values()) {
            int net = (count(end, me, t) - count(root, me, t)) - (count(end, me.opposite(), t) - count(root, me.opposite(), t));
            if (net > 0) gained.put(t, net);
            if (net < 0) lost.put(t, -net);
        }
        cancel(gained, lost, PieceType.KNIGHT, PieceType.BISHOP);
        cancel(gained, lost, PieceType.BISHOP, PieceType.KNIGHT);
        return new MaterialLine(end.materialBalance(me) - root.materialBalance(me), gained, lost);
    }

    private static void cancel(Map<PieceType, Integer> gained, Map<PieceType, Integer> lost, PieceType got, PieceType gave) {
        int n = Math.min(gained.getOrDefault(got, 0), lost.getOrDefault(gave, 0));
        if (n == 0) return;
        gained.computeIfPresent(got, (t, v) -> v == n ? null : v - n);
        lost.computeIfPresent(gave, (t, v) -> v == n ? null : v - n);
    }

    private static int count(Board b, Color c, PieceType t) {
        int n = 0;
        for (int s = 0; s < 64; s++) {
            Piece p = b.pieceAt(s);
            if (p != null && p.color() == c && p.type() == t) n++;
        }
        return n;
    }
}
