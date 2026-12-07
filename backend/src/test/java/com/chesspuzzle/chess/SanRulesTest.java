package com.chesspuzzle.chess;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** SAN 변환 규칙 (엔진 없음): 합법수 목록·응수 유무를 직접 넣는다. */
class SanRulesTest {
    /** 엔진 없이: 구분 표기는 주어진 합법수 목록만 보고 정한다 (핀 여부는 목록에 이미 반영된 것으로 봄). */
    @Test
    void disambiguationUsesGivenLegalMovesOnly() {
        Board b = Board.fromFen("4k3/8/8/b7/8/2N5/8/4K1N1 w - - 0 1");
        assertThat(San.of(b, "g1e2", List.of("g1e2", "c3e2"), true)).isEqualTo("Nge2");
        assertThat(San.of(b, "g1e2", List.of("g1e2"), true)).isEqualTo("Ne2");
    }

    @Test
    void checkWithoutReplyIsMate() {
        Board b = Board.fromFen("6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1");
        assertThat(San.of(b, "d1d8", List.of("d1d8"), false)).isEqualTo("Rd8#");
        assertThat(San.of(b, "d1d8", List.of("d1d8"), true)).isEqualTo("Rd8+");
    }
}
