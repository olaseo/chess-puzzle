package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Goal;
import com.chesspuzzle.grading.Theme;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 실제 리소스(puzzles/*.json, experiments/build_theme_puzzles.py가 만듦) 검사 — 개수·구간·형식·크기 상한 */
class PuzzleResourcesTest {
    /** DECISIONS "퍼즐 DB 테마 연습": 리소스 전체 1MB 이하 */
    static final long MAX_TOTAL_BYTES = 1024 * 1024;
    static final int[][] BINS = {{0, 1199}, {1200, 1599}, {1600, 1999}, {2000, 4000}};
    static final int PER_BIN = 50;

    @Test
    void everyThemeHas50PerRatingBin() {
        Map<Theme, List<PracticePuzzle>> all = PuzzleLibrary.loadAll(new ObjectMapper());
        for (Theme t : Theme.values()) {
            List<PracticePuzzle> ps = all.get(t);
            assertEquals(BINS.length * PER_BIN, ps.size(), t + " 개수");
            for (int[] b : BINS) {
                long n = ps.stream().filter(p -> p.rating() >= b[0] && p.rating() <= b[1]).count();
                assertEquals(PER_BIN, n, t + " 구간 " + b[0] + "~" + b[1]);
            }
            Set<String> ids = new HashSet<>();
            for (PracticePuzzle p : ps) {
                assertTrue(ids.add(p.id()), t + " id 중복 " + p.id());
                assertTrue(p.opponentFirstMove().matches("[a-h][1-8][a-h][1-8][qrbn]?"), p.id());
                assertTrue(p.solution().stream().allMatch(m -> m.matches("[a-h][1-8][a-h][1-8][qrbn]?")), p.id());
                assertEquals(p.lichessThemes().contains("mate"), p.goal() == Goal.MATE, p.id());
                if (p.goal() == Goal.MATE) assertTrue(p.mateIn() >= 1 && p.mateIn() <= 4, p.id());
                assertTrue(p.gameUrl().startsWith("https://lichess.org/"), p.id());
            }
        }
    }

    @Test
    void totalSizeUnder1MB() throws IOException {
        long total = 0;
        for (Theme t : Theme.values()) {
            total += new ClassPathResource(PuzzleLibrary.RESOURCE_DIR + t.name().toLowerCase() + ".json").contentLength();
        }
        assertTrue(total <= MAX_TOTAL_BYTES, "리소스 합계 " + total + " bytes");
    }
}
