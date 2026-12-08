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

    // ---------- PIN ----------

    @Test
    void absolutePinToKing() {
        // Bb5: 나이트 c6을 킹 e8에 묶음
        Board b = Board.fromFen("4k3/8/2n5/8/8/8/8/4KB2 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("f1b5"))).containsExactly(Theme.PIN);
    }

    @Test
    void relativePinToMoreValuablePiece() {
        // Rd1: 나이트 d6을 퀸 d8에 묶음 (뒤가 킹이 아니어도 PIN)
        Board b = Board.fromFen("3q2k1/8/3n4/8/8/8/8/R5K1 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("a1d1"))).containsExactly(Theme.PIN);
    }

    @Test
    void plainAttackIsNotPin() {
        // 뒤에 아무것도 없음
        Board nothingBehind = Board.fromFen("6k1/8/2n5/8/8/8/8/4KB2 w - - 0 1");
        assertThat(detector.detect(nothingBehind, Move.fromUci("f1b5"))).isEmpty();
        // 뒤 기물(폰 d7)이 앞 기물(나이트 d6)보다 쌈
        Board cheaperBehind = Board.fromFen("6k1/3p4/3n4/8/8/8/8/R5K1 w - - 0 1");
        assertThat(detector.detect(cheaperBehind, Move.fromUci("a1d1"))).isEmpty();
    }

    @Test
    void keepingExistingPinIsNotPin() {
        // Bb5가 이미 Nc6을 킹에 묶고 있음
        Board b = Board.fromFen("4k3/8/2n5/1B6/8/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("b5a4"))).isEmpty(); // 같은 줄에서 물러나도 같은 핀
        assertThat(detector.detect(b, Move.fromUci("e1d2"))).isEmpty(); // 다른 수
    }

    @Test
    void discoveredPinCounts() {
        // Nb5가 비키면 Ba4가 Nc6을 킹 e8에 묶음
        Board b = Board.fromFen("4k3/8/2n5/1N6/B7/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("b5a3"))).containsExactly(Theme.PIN);
    }

    @Test
    void blackPinsToo() {
        // 흑 Bb4: 백 나이트 c3을 킹 e1에 묶음
        Board b = Board.fromFen("4k3/8/5b2/8/8/2N5/8/4K3 b - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("f6b4"))).containsExactly(Theme.PIN);
    }

    // ---------- SKEWER ----------

    @Test
    void absoluteSkewerKingToQueen() {
        // Bf3+: 킹 d5를 공격, 같은 대각선 뒤에 퀸 a8
        Board b = Board.fromFen("q7/8/8/3k4/6B1/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("g4f3"))).containsExactly(Theme.SKEWER);
    }

    @Test
    void relativeSkewerQueenToRook() {
        // Rd1: 퀸 d5 공격, 뒤에 보호 없는 룩 d8
        Board b = Board.fromFen("3r2k1/8/8/3q4/8/8/8/R5K1 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("a1d1"))).containsExactly(Theme.SKEWER);
    }

    @Test
    void blackSkewersToo() {
        // 흑 Bb6+: 백 킹 e3, 뒤에 퀸 g1
        Board b = Board.fromFen("3bk3/8/8/8/8/4K3/8/6Q1 b - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d8b6"))).containsExactly(Theme.SKEWER);
    }

    @Test
    void behindNotWorthTakingIsNotSkewer() {
        // 뒤 룩 d8이 킹 e8에 보호되고 스큐어 건 퀸보다 쌈 → 잡으면 손해
        Board defended = Board.fromFen("3rk3/8/8/3q4/8/8/8/Q5K1 w - - 0 1");
        assertThat(detector.detect(defended, Move.fromUci("a1d1"))).isEmpty();
        // 뒤가 폰 (FORK처럼 폰은 목표로 치지 않음): 나이트 d6 뒤 폰 d7
        Board pawnBehind = Board.fromFen("6k1/3p4/3n4/8/8/8/8/R5K1 w - - 0 1");
        assertThat(detector.detect(pawnBehind, Move.fromUci("a1d1"))).isEmpty();
    }

    @Test
    void equalValuesAreNeitherPinNorSkewer() {
        // 룩 d5 뒤 룩 d8
        Board b = Board.fromFen("3r2k1/8/8/3r4/8/8/8/R5K1 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("a1d1"))).isEmpty();
    }

    @Test
    void keepingExistingSkewerIsNotSkewer() {
        Board b = Board.fromFen("3r2k1/8/8/3q4/8/8/8/3R2K1 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("g1h1"))).isEmpty(); // 다른 수
        assertThat(detector.detect(b, Move.fromUci("d1d2"))).isEmpty(); // 같은 줄에서 전진
    }

    @Test
    void discoveredSkewerCounts() {
        // Nd3이 비키면 Rd1이 퀸 d5 → 룩 d8 스큐어
        Board b = Board.fromFen("3r2k1/8/8/3q4/8/3N4/8/3R2K1 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d3f2"))).containsExactly(Theme.SKEWER);
    }

    @Test
    void pinAndSkewerAtOnce() {
        // Qd4: 대각선으로 나이트 e5를 킹 g7에 묶고(PIN), d파일로 퀸 d6 → 보호 없는 나이트 d8 스큐어
        Board b = Board.fromFen("3n4/6k1/3q4/4n3/7Q/8/8/K7 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("h4d4"))).containsExactlyInAnyOrder(Theme.PIN, Theme.SKEWER);
    }
}
