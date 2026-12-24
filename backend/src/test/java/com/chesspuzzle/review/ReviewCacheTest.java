package com.chesspuzzle.review;

import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 엔진 분석 저장·읽기 (엔진 없음). */
class ReviewCacheTest {
    static final String FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    static final List<String> MOVES = List.of("f2f3", "e7e5", "g2g4", "d8h4");

    private static Analysis line(Score score, String... pv) {
        return new Analysis(List.of(new PvLine(1, score, List.of(pv))), pv[0]);
    }

    /** 마지막(메이트) 포지션은 분석 없음(null). */
    private static Analysis[] sample() {
        return new Analysis[]{line(Score.centipawns(30), "e2e4", "e7e5"), line(Score.centipawns(80), "e7e5"),
                line(Score.centipawns(-90), "d2d4"), line(Score.mateIn(1), "d8h4"), null};
    }

    @Test
    void roundTripKeepsScoresLinesAndGaps(@TempDir Path dir) {
        ReviewCache cache = new ReviewCache(dir, new ObjectMapper(), 100);
        assertThat(cache.load(FEN, MOVES, 500_000, 16)).isNull();
        cache.save(FEN, MOVES, 500_000, 16, sample(), Map.of());
        assertThat(cache.load(FEN, MOVES, 500_000, 16).analyses()).containsExactly(sample());
    }

    @Test
    void probesAreKeptAndOldFilesWithoutThemStillLoad(@TempDir Path dir) throws Exception {
        ReviewCache cache = new ReviewCache(dir, new ObjectMapper(), 100);
        Map<String, Analysis> probes = Map.of("100000 " + FEN, line(Score.centipawns(300), "e2e4"));
        cache.save(FEN, MOVES, 500_000, 16, sample(), probes);
        assertThat(cache.load(FEN, MOVES, 500_000, 16).probes()).isEqualTo(probes);
        // probes가 없던 때 저장한 파일
        Path file;
        try (var files = Files.list(dir)) {
            file = files.findFirst().orElseThrow();
        }
        ObjectMapper json = new ObjectMapper();
        var tree = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(file.toFile());
        tree.remove("probes");
        json.writeValue(file.toFile(), tree);
        assertThat(cache.load(FEN, MOVES, 500_000, 16).analyses()).containsExactly(sample());
        assertThat(cache.load(FEN, MOVES, 500_000, 16).probes()).isEmpty();
    }

    @Test
    void differentGameNodesOrHashDoNotShareAnEntry(@TempDir Path dir) {
        ReviewCache cache = new ReviewCache(dir, new ObjectMapper(), 100);
        cache.save(FEN, MOVES, 500_000, 16, sample(), Map.of());
        assertThat(cache.load(FEN, MOVES, 200_000, 16)).isNull();
        assertThat(cache.load(FEN, MOVES, 500_000, 32)).isNull();
        assertThat(cache.load(FEN, MOVES.subList(0, 3), 500_000, 16)).isNull();
        assertThat(cache.load(FEN.replace(" w ", " b "), MOVES, 500_000, 16)).isNull();
    }

    @Test
    void brokenFileIsIgnored(@TempDir Path dir) throws Exception {
        ReviewCache cache = new ReviewCache(dir, new ObjectMapper(), 100);
        cache.save(FEN, MOVES, 500_000, 16, sample(), Map.of());
        Path file;
        try (var files = Files.list(dir)) {
            file = files.findFirst().orElseThrow();
        }
        Files.writeString(file, "{\"version\": 1, \"fen\": ");
        assertThat(cache.load(FEN, MOVES, 500_000, 16)).isNull();
        // 다시 저장하면 덮어씀
        cache.save(FEN, MOVES, 500_000, 16, sample(), Map.of());
        assertThat(cache.load(FEN, MOVES, 500_000, 16)).isNotNull();
    }

    @Test
    void oldestFilesAreRemovedPastTheLimit(@TempDir Path dir) throws Exception {
        ReviewCache cache = new ReviewCache(dir, new ObjectMapper(), 10);
        for (int i = 0; i < 11; i++) {
            cache.save(FEN, MOVES, 1000 + i, 16, sample(), Map.of());
            try (var files = Files.list(dir)) {   // 저장 순서대로 나이를 매김 (파일 시각 해상도와 무관하게)
                for (Path p : files.toList()) {
                    if (p.toFile().lastModified() > 1_000_000_000_000L) p.toFile().setLastModified(1_000_000L * (i + 1));
                }
            }
        }
        try (var files = Files.list(dir)) {
            assertThat(files).hasSize(9);   // 11개가 되면 10의 90%인 9개로
        }
        assertThat(cache.load(FEN, MOVES, 1000, 16)).as("가장 오래된 것은 지워짐").isNull();
        assertThat(cache.load(FEN, MOVES, 1010, 16)).isNotNull();
    }

    @Test
    void noDirectoryMeansNoCaching() {
        ReviewCache cache = ReviewCache.of("  ", new ObjectMapper(), 10);
        cache.save(FEN, MOVES, 500_000, 16, sample(), Map.of());
        assertThat(cache.load(FEN, MOVES, 500_000, 16)).isNull();
    }
}
