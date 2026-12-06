package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.chess.Square;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 규칙 기반 전술 감지. 둔 수 직후의 포지션만 보고 판단한다 (상대 응수는 보지 않음).
 * 지원: FORK, PIN.
 */
@Component
public class TacticDetector {
    /** 현재 감지할 수 있는 전술. 여기 없는 theme은 채점에서 판정하지 않는다. */
    public static final Set<Theme> SUPPORTED = EnumSet.of(Theme.FORK, Theme.PIN);

    public List<Theme> detect(Board before, Move move) {
        Board after = before.apply(move);
        List<Theme> found = new ArrayList<>();
        if (isFork(after, move.to())) found.add(Theme.FORK);
        if (createsPin(before, after, before.pieceAt(move.from()).color())) found.add(Theme.PIN);
        return found;
    }

    /**
     * FORK: 움직인 기물이 상대의 "가치 있는 목표" 2개 이상을 동시에 공격.
     * 가치 있는 목표 = 폰이 아닌 기물 중 (킹) 또는 (움직인 기물보다 비쌈) 또는 (상대가 보호하지 않음).
     * 경계 사례(반격으로 풀리는 포크, 포크한 기물이 공짜로 잡히는 경우)는 아직 거르지 않는다.
     */
    boolean isFork(Board after, int forkSquare) {
        Piece forker = after.pieceAt(forkSquare);
        if (forker == null) return false;
        Color enemy = forker.color().opposite();
        int targets = 0;
        for (int sq : after.attacksFrom(forkSquare)) {
            Piece target = after.pieceAt(sq);
            if (target == null || target.color() != enemy || target.type() == PieceType.PAWN) continue;
            boolean valuable = target.type() == PieceType.KING
                    || target.type().value() > forker.type().value()
                    || !after.isAttacked(sq, enemy);
            if (valuable) targets++;
        }
        return targets >= 2;
    }

    /** 핀 하나: 묶인 상대 기물 칸과 그 뒤 (킹 또는 더 비싼) 상대 기물 칸. */
    record Pin(int pinned, int behind) {}

    /**
     * PIN: 둔 수가 핀을 새로 만든다 (docs/DECISIONS.md). 둔 뒤에만 있는 핀이 하나라도 있으면 참.
     * 절대 핀(뒤가 킹)·상대 핀(뒤가 더 비싼 기물) 모두 포함. 이미 있던 핀을 유지만 하는 수는 제외.
     */
    boolean createsPin(Board before, Board after, Color me) {
        Set<Pin> existing = pins(before, me);
        for (Pin p : pins(after, me)) {
            if (!existing.contains(p)) return true;
        }
        return false;
    }

    /** me 편 장거리 기물(B/R/Q)이 거는 핀 목록. */
    Set<Pin> pins(Board b, Color me) {
        Set<Pin> out = new HashSet<>();
        for (int from = 0; from < 64; from++) {
            Piece slider = b.pieceAt(from);
            if (slider == null || slider.color() != me || !isSlider(slider.type())) continue;
            for (int sq : b.attacksFrom(from)) {
                Piece front = b.pieceAt(sq);
                if (front == null || front.color() == me || front.type() == PieceType.KING) continue;
                int behindSq = nextPieceOnLine(b, from, sq);
                if (behindSq < 0) continue;
                Piece behind = b.pieceAt(behindSq);
                if (behind.color() == me) continue;
                if (behind.type() == PieceType.KING || behind.type().value() > front.type().value()) {
                    out.add(new Pin(sq, behindSq));
                }
            }
        }
        return out;
    }

    private static boolean isSlider(PieceType t) {
        return t == PieceType.BISHOP || t == PieceType.ROOK || t == PieceType.QUEEN;
    }

    /**
     * from → through 방향으로 through 다음에 처음 나오는 기물 칸 (없으면 -1).
     * through는 from의 장거리 기물 attacksFrom 결과이므로 같은 줄(가로·세로·대각선) 위에 있다.
     */
    private static int nextPieceOnLine(Board b, int from, int through) {
        int df = Integer.signum(Square.file(through) - Square.file(from));
        int dr = Integer.signum(Square.rank(through) - Square.rank(from));
        int f = Square.file(through) + df, r = Square.rank(through) + dr;
        while (Square.onBoard(f, r)) {
            int s = Square.of(f, r);
            if (b.pieceAt(s) != null) return s;
            f += df;
            r += dr;
        }
        return -1;
    }
}
