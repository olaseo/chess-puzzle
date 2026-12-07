package com.chesspuzzle.chess;

import com.chesspuzzle.engine.UciEngine;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * UCI → SAN. 기대값은 frontend/vendor/chess.js의 move().san 결과와 대조해 정함.
 * 합법수·응수 유무는 실제 Stockfish(go perft 1)로 구한다 → Stockfish가 없으면 건너뜀.
 */
class SanTest {
    static final String PATH = System.getenv().getOrDefault("STOCKFISH_PATH", "/usr/games/stockfish");
    static UciEngine engine;

    @BeforeAll
    static void setUp() {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        engine = new UciEngine(PATH, 16);
    }

    @AfterAll
    static void tearDown() {
        if (engine != null) engine.close();
    }

    private static String san(String fen, String uci) {
        List<String> legal = engine.legalMoves(fen, List.of());
        assertThat(legal).as("합법수여야 함").contains(uci);
        boolean replyExists = !engine.legalMoves(fen, List.of(uci)).isEmpty();
        return San.of(Board.fromFen(fen), uci, legal, replyExists);
    }

    @ParameterizedTest(name = "{0} {1} → {2}")
    @CsvSource({
            // 구분 표기: 열 / 줄 / 칸 전체 / 흑 나이트
            "1k6/8/8/8/8/8/6K1/R6R w - - 0 1,          a1d1,  Rad1",
            "1k6/8/8/8/8/8/6K1/R6R w - - 0 1,          h1d1,  Rhd1",
            "7k/8/8/8/8/4R3/8/4R1K1 w - - 0 1,         e1e2,  R1e2",
            "8/7k/8/8/8/Q7/8/Q1Q3K1 w - - 0 1,         a1b2,  Qa1b2",
            "8/7k/8/8/8/Q7/8/Q1Q3K1 w - - 0 1,         c1b2,  Qcb2",
            "rn2k3/8/5n2/8/8/8/8/4K3 b - - 0 1,        b8d7,  Nbd7",
            // 핀 걸린 나이트(c3)는 e2로 못 감 → 구분 표기 없음 (합법수 목록 덕분)
            "4k3/8/8/b7/8/2N5/8/4K1N1 w - - 0 1,       g1e2,  Ne2",
            // 폰 잡기
            "4k3/8/8/3p4/2P1P3/8/8/4K3 w - - 0 1,      e4d5,  exd5",
            "4k3/8/8/3p4/2P1P3/8/8/4K3 w - - 0 1,      c4d5,  cxd5",
            "2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w - - 0 1, g2g4, g4",
            // 캐슬링
            "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1,     e1g1,  O-O",
            "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1,     e1c1,  O-O-O",
            "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1,     e8c8,  O-O-O",
            "5k2/8/8/8/8/8/8/4K2R w K - 0 1,           e1g1,  O-O+",
            // 프로모션
            "8/4P3/8/8/8/8/k7/4K3 w - - 0 1,           e7e8q, e8=Q",
            "8/4P3/8/8/8/8/k7/4K3 w - - 0 1,           e7e8n, e8=N",
            "3r4/4P3/8/k7/8/8/8/4K3 w - - 0 1,         e7d8q, exd8=Q+",
            // 앙파상
            "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1,        e5d6,  exd6",
            // 체크 / 메이트
            "2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w - - 0 1, d2d8, Rd8+",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1,  b2g7,  Qxg7+",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1,  d1d8,  Rd8#",
            "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1,  b2b8,  Qb8#",
    })
    void matchesChessJs(String fen, String uci, String expected) {
        assertThat(san(fen, uci)).isEqualTo(expected);
    }
}
