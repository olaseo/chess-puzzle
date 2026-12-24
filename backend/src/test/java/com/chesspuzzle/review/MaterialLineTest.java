package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.PieceType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 교환이 끝난 지점까지만 세는 기물 득실 (엔진 없음). */
class MaterialLineTest {
    /** 퀸끼리 d열에서 마주 보고, 흑은 룩이 지킴. */
    static final Board QUEENS = Board.fromFen("3rk3/8/8/3q4/8/8/3Q4/3RK3 w - - 0 1");

    private static MaterialLine of(Board b, int plies, String... line) {
        return MaterialLine.of(b, List.of(line), plies);
    }

    @Test
    void cutInTheMiddleOfATradeCountsNothing() {
        // 한 반수만 보면 "퀸을 얻음"이지만 바로 되잡힌다
        assertThat(of(QUEENS, 1, "d2d5", "d8d5", "d1d5").gain()).isZero();
        assertThat(of(QUEENS, 2, "d2d5", "d8d5", "d1d5").gain()).isZero();
        MaterialLine all = of(QUEENS, 3, "d2d5", "d8d5", "d1d5");
        assertThat(all.gain()).isEqualTo(5);
        assertThat(all.gained()).isEqualTo(Map.of(PieceType.ROOK, 1));   // 퀸끼리는 상쇄
        assertThat(all.lost()).isEmpty();
    }

    @Test
    void lineEndingWithARecapturablePieceIsNotSettled() {
        assertThat(of(QUEENS, 6, "d2d5").gain()).isZero();
        // 지키는 기물이 없으면 거기서 끝나도 얻은 것
        assertThat(of(Board.fromFen("4k3/8/8/3q4/8/8/3Q4/3RK3 w - - 0 1"), 6, "d2d5").gain()).isEqualTo(9);
    }

    @Test
    void quietMoveAfterTheTradeSettlesIt() {
        assertThat(of(QUEENS, 6, "e1e2", "d5d2", "d1d2", "d8d2", "e2d2", "e8e7").gain()).isZero();
        assertThat(of(QUEENS, 6, "e1f2", "d5d2", "d1d2", "d8d2").gain()).isEqualTo(-5);   // 퀸·룩을 내주고 퀸만 얻음
    }

    @Test
    void knightForBishopIsAnEvenTrade() {
        Board b = Board.fromFen("4k3/2p5/3b4/8/4N3/8/8/4K3 w - - 0 1");
        MaterialLine m = of(b, 6, "e4d6", "c7d6", "e1e2");
        assertThat(m).isEqualTo(new MaterialLine(0, Map.of(), Map.of()));
    }

    @Test
    void promotionIsAPawnForAQueen() {
        MaterialLine m = of(Board.fromFen("7k/P7/8/8/8/8/8/K7 w - - 0 1"), 6, "a7a8q", "h8h7", "a1b1");
        assertThat(m.gain()).isEqualTo(8);
        assertThat(m.gained()).isEqualTo(Map.of(PieceType.QUEEN, 1));
        assertThat(m.lost()).isEqualTo(Map.of(PieceType.PAWN, 1));
    }

    @Test
    void enPassantIsACapture() {
        assertThat(of(Board.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"), 6, "e5d6", "e8d7", "e1e2").gain()).isEqualTo(1);
    }
}
