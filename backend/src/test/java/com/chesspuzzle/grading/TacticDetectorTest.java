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
    void reviewPinIgnoresPawnPinsThatDoNotMatter() {
        // 실제 대국(Chess.com olaseo) 5… Qxg5: 공짜 나이트를 잡으며 g2(→g1 킹)·d2(→c1 비숍) 폰을 묶는 모양 — 감지기는 PIN이지만 대국 분석에서는 뺀다
        Board b = Board.fromFen("rnbqkbnr/pp3p1p/3pp1p1/2p3N1/2B1P3/8/PPPP1PPP/RNBQ1RK1 b kq - 1 5");
        Move qxg5 = Move.fromUci("d8g5");
        assertThat(detector.detect(b, qxg5)).containsExactly(Theme.PIN, Theme.HANGING_PIECE);
        assertThat(detector.createsMeaningfulPin(b, qxg5)).isFalse();
        // 묶인 폰이 방금 움직인 기물을 (핀 줄 밖으로) 잡을 수 있었던 핀은 남긴다: Nh6+ — 열린 g파일로 g7 폰이 묶여 gxh6 불가
        Board pawnGuard = Board.fromFen("6k1/6p1/8/8/6N1/8/8/4K1R1 w - - 0 1");
        assertThat(detector.createsMeaningfulPin(pawnGuard, Move.fromUci("g4h6"))).isTrue();
        // 기물이 묶이는 핀은 그대로
        Board piece = Board.fromFen("4k3/8/2n5/8/8/8/8/4KB2 w - - 0 1");
        assertThat(detector.createsMeaningfulPin(piece, Move.fromUci("f1b5"))).isTrue();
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
        // 비숍이 보호 없는 나이트를 새로 공격하므로 디스커버드 어택이기도 함
        assertThat(detector.detect(b, Move.fromUci("b5a3"))).containsExactlyInAnyOrder(Theme.PIN, Theme.DISCOVERED_ATTACK);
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
        // 룩이 더 비싼 퀸을 새로 공격하므로 디스커버드 어택이기도 함
        assertThat(detector.detect(b, Move.fromUci("d3f2"))).containsExactlyInAnyOrder(Theme.SKEWER, Theme.DISCOVERED_ATTACK);
    }

    @Test
    void pinAndSkewerAtOnce() {
        // Qd4: 대각선으로 나이트 e5를 킹 g7에 묶고(PIN), d파일로 퀸 d6 → 보호 없는 나이트 d8 스큐어
        Board b = Board.fromFen("3n4/6k1/3q4/4n3/7Q/8/8/K7 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("h4d4"))).containsExactlyInAnyOrder(Theme.PIN, Theme.SKEWER);
    }

    // ---------- DISCOVERED_ATTACK ----------

    @Test
    void discoveredCheck() {
        // Nc5: 나이트가 비켜 룩 e1이 킹 e8에 체크
        Board b = Board.fromFen("4k3/8/8/8/4N3/8/8/K3R3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("e4c5"))).containsExactly(Theme.DISCOVERED_ATTACK);
    }

    @Test
    void discoveredAttackOnMoreValuablePiece() {
        // Nb5: 비숍 b2가 퀸 g7을 새로 공격 (퀸은 킹이 보호하지만 비숍보다 비쌈)
        Board b = Board.fromFen("6k1/6q1/8/8/3N4/8/1B6/K7 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d4b5"))).containsExactly(Theme.DISCOVERED_ATTACK);
    }

    @Test
    void uncoveredTargetNotValuableIsNotDiscoveredAttack() {
        // 보호받는 같은 값 나이트
        Board defended = Board.fromFen("6k1/6n1/8/8/3N4/8/1B6/K7 w - - 0 1");
        assertThat(detector.detect(defended, Move.fromUci("d4b5"))).isEmpty();
        // 폰은 목표로 치지 않음 (보호 없어도)
        Board pawn = Board.fromFen("k7/6p1/8/8/3N4/8/1B6/K7 w - - 0 1");
        assertThat(detector.detect(pawn, Move.fromUci("d4b5"))).isEmpty();
    }

    @Test
    void movedPieceOwnAttackIsNotDiscovered() {
        // 움직인 룩 자신의 체크
        Board direct = Board.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 0 1");
        assertThat(detector.detect(direct, Move.fromUci("a1a8"))).isEmpty();
        // 캐슬링으로 옮겨진 룩 f1이 나이트 f5를 공격해도 디스커버드 아님
        Board castle = Board.fromFen("4k3/8/8/5n2/8/8/8/4K2R w K - 0 1");
        assertThat(detector.detect(castle, Move.fromUci("e1g1"))).isEmpty();
    }

    @Test
    void alreadyAttackedTargetIsNotDiscovered() {
        // 비숍 b2는 이미 퀸 g7을 공격 중
        Board b = Board.fromFen("6k1/6q1/8/8/8/8/1B6/K6N w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("h1g3"))).isEmpty();
    }

    @Test
    void discoveredCheckWithFork() {
        // Nd6+: 나이트가 킹 e8·룩 b7 포크 + 룩 e1의 디스커버드 체크 (더블 체크)
        Board b = Board.fromFen("4k3/1r6/8/8/4N3/8/8/K3R3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("e4d6"))).containsExactlyInAnyOrder(Theme.FORK, Theme.DISCOVERED_ATTACK);
    }

    @Test
    void blackDiscoversToo() {
        // 흑 Nc3: 나이트 d5가 비켜 퀸 d8이 보호 없는 백 비숍 d2를 공격
        Board b = Board.fromFen("3qk3/8/8/3n4/8/8/3B4/6K1 b - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d5c3"))).containsExactly(Theme.DISCOVERED_ATTACK);
    }

    // ---------- HANGING_PIECE ----------

    @Test
    void capturesUndefendedPiece() {
        Board b = Board.fromFen("4k3/8/8/3n4/8/8/8/3RK3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d1d5"))).containsExactly(Theme.HANGING_PIECE);
    }

    @Test
    void defendedOrPawnIsNotHanging() {
        // 폰 e6이 나이트 d5를 보호
        Board defended = Board.fromFen("4k3/8/4p3/3n4/8/8/8/3RK3 w - - 0 1");
        assertThat(detector.detect(defended, Move.fromUci("d1d5"))).isEmpty();
        // 폰 잡기는 제외
        Board pawn = Board.fromFen("4k3/8/8/3p4/8/8/8/3RK3 w - - 0 1");
        assertThat(detector.detect(pawn, Move.fromUci("d1d5"))).isEmpty();
        // 더 싼 기물로 잡아도(exd5) 되잡히면 공짜 기물 아님
        Board cheaper = Board.fromFen("4k3/8/4p3/3n4/4P3/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(cheaper, Move.fromUci("e4d5"))).isEmpty();
    }

    @Test
    void defenderHiddenBehindCapturerCounts() {
        // 퀸 a2가 비숍 b3 뒤에서 d5를 보호 (잡으면 길이 열림)
        Board b = Board.fromFen("4k3/8/8/3n4/8/1B6/q7/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("b3d5"))).isEmpty();
    }

    @Test
    void kingCannotRecaptureDefendedSquare() {
        // 흑 킹만 d2를 공격하지만 백 킹 e1이 d2를 지킴 → 되잡을 수 없음
        Board guarded = Board.fromFen("8/8/8/8/8/3k4/3n4/3RK3 w - - 0 1");
        assertThat(detector.detect(guarded, Move.fromUci("d1d2"))).containsExactly(Theme.HANGING_PIECE);
        // 백 킹이 멀면 Kxd2로 되잡음
        Board open = Board.fromFen("8/8/8/8/8/3k4/3n4/3R2K1 w - - 0 1");
        assertThat(detector.detect(open, Move.fromUci("d1d2"))).isEmpty();
    }

    @Test
    void hangingCaptureWithFork() {
        // Nxc7+: 보호 없는 비숍을 잡으며 킹 e8·룩 a8 포크
        Board b = Board.fromFen("r3k3/2b5/8/3N4/8/8/8/4K3 w - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d5c7"))).containsExactlyInAnyOrder(Theme.FORK, Theme.HANGING_PIECE);
    }

    @Test
    void blackCapturesHangingPieceToo() {
        Board b = Board.fromFen("3rk3/8/8/8/8/8/3B4/6K1 b - - 0 1");
        assertThat(detector.detect(b, Move.fromUci("d8d2"))).containsExactly(Theme.HANGING_PIECE);
    }
}
