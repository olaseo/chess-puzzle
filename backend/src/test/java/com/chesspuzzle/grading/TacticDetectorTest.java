package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Move;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TacticDetectorTest {
    private final TacticDetector detector = new TacticDetector();

    @Test
    void knightForksKingAndRook() {
        Board b = Board.fromFen("r3k3/8/8/3N4/8/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d5c7"))).containsExactly(Theme.FORK);
    }

    @Test
    void attackingOnlyOneTargetIsNotFork() {
        Board b = Board.fromFen("r3k3/8/8/3N4/8/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d5f6"))).isEmpty(); // 체크만
    }

    @Test
    void cheaperTargetsCountOnlyWhenUndefended() {
        Board b = Board.fromFen("4k3/8/2n1n3/8/8/8/8/3QK3 w - - 0 1");
        // Qd5: 보호받지 않는 나이트 c6, e6 동시 공격 → 포크
        assertThat(detector.detect(b, Move.fromUci("d1d5"))).containsExactly(Theme.FORK);
        // 같은 공격이지만 폰 d7이 두 나이트를 보호 → 포크 아님 (퀸보다 싼 기물이므로)
        Board defended = Board.fromFen("4k3/3p1p2/2n1n3/8/8/8/8/3QK3 w - - 0 1");
        assertThat(detector.detect(defended, Move.fromUci("d1d5"))).isEmpty();
    }
}
