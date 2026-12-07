package com.chesspuzzle.chess;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BoardTest {
    static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    @Test
    void parsesAndPrintsFen() {
        assertThat(Board.fromFen(START).toFen()).isEqualTo(START);
        assertThat(Board.fromFen("7k/8/8/8/8/8/8/K7 w - -").toFen()).isEqualTo("7k/8/8/8/8/8/8/K7 w - - 0 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP w KQkq - 0 1",          // 줄 수 7
            "rnbqkbnr/pppppppp/9/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",  // 칸 수 초과
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1",  // 차례
            "8/8/8/8/8/8/8/K7 w - - 0 1",                                // 흑 킹 없음
            "P6k/8/8/8/8/8/8/K7 w - - 0 1",                              // 8번째 줄 폰
            "7k/8/8/8/8/8/8/K6R w K - 0 1",                              // 캐슬링 권리 불일치
            "7k/8/8/8/8/8/8/K6R w - e3 0 1",                             // 앙파상 불일치
            "k6R/8/8/8/8/8/8/K7 w - - 0 1",                              // 차례 아닌 흑이 체크
    })
    void rejectsInvalidFen(String fen) {
        assertThatThrownBy(() -> Board.fromFen(fen)).isInstanceOf(InvalidPositionException.class);
    }

    @Test
    void computesAttacksWithBlockers() {
        Board b = Board.fromFen("7k/8/8/8/8/8/R2p4/K7 w - - 0 1");
        int a2 = Square.parse("a2");
        assertThat(b.attacksFrom(a2)).contains(Square.parse("d2"), Square.parse("a8"), Square.parse("a1"))
                .doesNotContain(Square.parse("e2"));
        assertThat(b.isAttacked(Square.parse("c1"), Color.BLACK)).isTrue(); // 흑 폰 d2 → c1
        assertThat(b.inCheck(Color.WHITE)).isFalse();
    }

    @Test
    void appliesCastlingEnPassantAndPromotion() {
        Board castle = Board.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1").apply(Move.fromUci("e1g1"));
        assertThat(castle.toFen()).isEqualTo("r3k2r/8/8/8/8/8/8/R4RK1 b kq - 1 1");

        Board ep = Board.fromFen("7k/8/8/3pP3/8/8/8/K7 w - d6 0 1").apply(Move.fromUci("e5d6"));
        assertThat(ep.pieceAt(Square.parse("d5"))).isNull();
        assertThat(ep.material(Color.BLACK)).isZero();

        Board promo = Board.fromFen("7k/P7/8/8/8/8/8/K7 w - - 0 1").apply(Move.fromUci("a7a8q"));
        assertThat(promo.pieceAt(Square.parse("a8"))).isEqualTo(new Piece(Color.WHITE, PieceType.QUEEN));
        assertThat(promo.materialBalance(Color.WHITE)).isEqualTo(9);
    }
}
