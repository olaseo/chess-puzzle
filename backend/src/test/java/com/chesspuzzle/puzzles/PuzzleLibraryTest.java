package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Goal;
import com.chesspuzzle.grading.Theme;
import com.chesspuzzle.puzzles.PuzzleLibrary.Entry;
import com.chesspuzzle.puzzles.PuzzleLibrary.PuzzleFile;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PuzzleLibraryTest {
    private static final String FEN = "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 b - - 0 1";

    private static Entry entry(String id, int rating) {
        return new Entry(id, FEN, "g8h8 b2b8 h7h6 d1d8", rating, "fork short", "https://lichess.org/x", Goal.WIN_MATERIAL, null);
    }

    private static PuzzleLibrary library(Entry... entries) {
        return new PuzzleLibrary(Map.of(PracticeKind.FORK, PuzzleLibrary.parse(PracticeKind.FORK,
                new PuzzleFile("FORK", "test", List.of(entries)))), new Random(1));
    }

    @Test
    void parseSplitsOpponentFirstMoveAndSolution() {
        PracticePuzzle p = library(entry("aaaaa", 1500)).byId(PracticeKind.FORK, "aaaaa");
        assertEquals("g8h8", p.opponentFirstMove());
        assertEquals(List.of("b2b8", "h7h6", "d1d8"), p.solution());
        assertEquals(FEN, p.fen());
        assertEquals(PracticeKind.FORK, p.kind());
        assertEquals(Theme.FORK, p.theme());
        assertEquals(Goal.WIN_MATERIAL, p.goal());
        assertNull(p.mateIn());
        assertEquals(List.of("fork", "short"), p.lichessThemes());
        assertEquals("https://lichess.org/training/aaaaa", p.puzzleUrl());
    }

    @Test
    void mateGoalNeedsMyMoveCount() {
        Entry ok = new Entry("m", FEN, "g8h8 b2b8 h8h7 d1d8", 1000, "mate mateIn2", "u", Goal.MATE, 2);
        assertEquals(2, PuzzleLibrary.parse(PracticeKind.FORK, new PuzzleFile("FORK", "t", List.of(ok))).get(0).mateIn());
        Entry wrongCount = new Entry("m", FEN, "g8h8 b2b8 h8h7 d1d8", 1000, "mate", "u", Goal.MATE, 3);
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.FORK, new PuzzleFile("FORK", "t", List.of(wrongCount))));
        Entry oddMoves = new Entry("o", FEN, "g8h8 b2b8 h8h7", 1000, "fork", "u", Goal.WIN_MATERIAL, null);
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.FORK, new PuzzleFile("FORK", "t", List.of(oddMoves))));
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.PIN, new PuzzleFile("FORK", "t", List.of())));
    }

    @Test
    void randomStaysInRatingRange() {
        PuzzleLibrary lib = library(entry("low", 900), entry("mid", 1400), entry("high", 2100));
        for (int i = 0; i < 50; i++) {
            assertEquals("mid", lib.random(PracticeKind.FORK, 1200, 1599, null, List.of()).id());
            assertTrue(lib.random(PracticeKind.FORK, null, 1599, null, List.of()).rating() <= 1599);
            assertTrue(lib.random(PracticeKind.FORK, 1200, null, null, List.of()).rating() >= 1200);
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 100; i++) seen.add(lib.random(PracticeKind.FORK, null, null, null, List.of()).id());
        assertEquals(Set.of("low", "mid", "high"), seen);
        // 경계 포함
        assertEquals("high", lib.random(PracticeKind.FORK, 2100, 2100, null, List.of()).id());
    }

    @Test
    void excludeIsSkippedUnlessNothingLeft() {
        PuzzleLibrary lib = library(entry("a", 1000), entry("b", 1000));
        for (int i = 0; i < 30; i++) assertEquals("b", lib.random(PracticeKind.FORK, null, null, null, List.of("a")).id());
        // 모두 빼면 exclude 무시
        assertTrue(Set.of("a", "b").contains(lib.random(PracticeKind.FORK, null, null, null, List.of("a", "b")).id()));
    }

    private static Entry mate(String id, int rating, int n) {
        String moves = "g8h8" + " b2b8 h8h7".repeat(n - 1) + " d1d8";
        return new Entry(id, FEN, moves, rating, "mate mateIn" + n, "u", Goal.MATE, n);
    }

    @Test
    void mateKindHasNoGradingTheme() {
        PracticePuzzle p = PuzzleLibrary.parse(PracticeKind.MATE, new PuzzleFile("MATE", "t", List.of(mate("m", 1000, 2)))).get(0);
        assertEquals(PracticeKind.MATE, p.kind());
        assertNull(p.theme(), "메이트 연습은 채점 theme 없음");
        assertEquals(Goal.MATE, p.goal());
        assertEquals(2, p.mateIn());
        // 메이트 연습 파일에는 목표 MATE·4수 이하만
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.MATE, new PuzzleFile("MATE", "t", List.of(entry("w", 1000)))));
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.MATE, new PuzzleFile("MATE", "t", List.of(mate("five", 1000, 5)))));
        assertThrows(IllegalStateException.class, () -> PuzzleLibrary.parse(PracticeKind.MATE, new PuzzleFile("FORK", "t", List.of())));
    }

    @Test
    void mateInFilter() {
        PuzzleLibrary lib = new PuzzleLibrary(Map.of(PracticeKind.MATE, PuzzleLibrary.parse(PracticeKind.MATE,
                new PuzzleFile("MATE", "t", List.of(mate("m1", 900, 1), mate("m2", 900, 2), mate("m3", 1500, 3))))), new Random(1));
        for (int i = 0; i < 30; i++) {
            assertEquals("m2", lib.random(PracticeKind.MATE, null, null, 2, List.of()).id());
            assertEquals("m1", lib.random(PracticeKind.MATE, null, 1199, 1, List.of()).id());
        }
        assertThrows(PuzzleNotFoundException.class, () -> lib.random(PracticeKind.MATE, null, 1199, 3, List.of()));
        assertThrows(PuzzleNotFoundException.class, () -> lib.random(PracticeKind.MATE, null, null, 4, List.of()));
        // 전술 퍼즐에도 같은 뜻: 목표 MATE이고 그 수인 것만 (WIN_MATERIAL 퍼즐은 빠짐)
        PuzzleLibrary fork = library(entry("w", 1000));
        assertThrows(PuzzleNotFoundException.class, () -> fork.random(PracticeKind.FORK, null, null, 1, List.of()));
    }

    @Test
    void everyGradingThemeHasPracticeKind() {
        for (Theme t : Theme.values()) assertEquals(t, PracticeKind.valueOf(t.name()).theme());
        assertEquals(Theme.values().length + 1, PracticeKind.values().length);
        assertNull(PracticeKind.MATE.theme());
    }

    @Test
    void notFound() {
        PuzzleLibrary lib = library(entry("a", 1000));
        assertThrows(PuzzleNotFoundException.class, () -> lib.random(PracticeKind.FORK, 2000, null, null, List.of()));
        assertThrows(PuzzleNotFoundException.class, () -> lib.random(PracticeKind.PIN, null, null, null, List.of()));
        assertThrows(PuzzleNotFoundException.class, () -> lib.byId(PracticeKind.FORK, "zzz"));
        assertThrows(PuzzleNotFoundException.class, () -> lib.byId(PracticeKind.PIN, "a"));
    }
}
