package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 규칙 기반 전술 감지. 둔 수 직후의 포지션만 보고 판단한다 (상대 응수는 보지 않음).
 * 1차 범위: FORK.
 */
@Component
public class TacticDetector {
    /** 현재 감지할 수 있는 전술. 여기 없는 theme은 채점에서 판정하지 않는다. */
    public static final Set<Theme> SUPPORTED = EnumSet.of(Theme.FORK);

    public List<Theme> detect(Board before, Move move) {
        Board after = before.apply(move);
        List<Theme> found = new ArrayList<>();
        if (isFork(after, move.to())) found.add(Theme.FORK);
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
}
