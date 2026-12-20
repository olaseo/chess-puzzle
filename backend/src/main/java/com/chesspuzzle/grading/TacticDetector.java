package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.chess.Square;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 규칙 기반 전술 감지. 둔 수 직후의 포지션만 보고 판단한다 (상대 응수는 보지 않음).
 * 지원: FORK, PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE. 정의와 근거는 docs/DECISIONS.md.
 */
@Component
public class TacticDetector {
    /** 현재 감지할 수 있는 전술. 여기 없는 theme은 채점에서 판정하지 않는다. */
    public static final Set<Theme> SUPPORTED = EnumSet.of(Theme.FORK, Theme.PIN, Theme.SKEWER, Theme.DISCOVERED_ATTACK, Theme.HANGING_PIECE);

    public List<Theme> detect(Board before, Move move) {
        Board after = before.apply(move);
        List<Theme> found = new ArrayList<>();
        if (isFork(after, move.to())) found.add(Theme.FORK);
        Color me = before.pieceAt(move.from()).color();
        if (createsPin(before, after, me)) found.add(Theme.PIN);
        if (createsSkewer(before, after, me)) found.add(Theme.SKEWER);
        if (isDiscoveredAttack(before, after, me)) found.add(Theme.DISCOVERED_ATTACK);
        if (capturesHangingPiece(before, after, move)) found.add(Theme.HANGING_PIECE);
        return found;
    }

    /**
     * FORK: 움직인 기물이 상대의 "가치 있는 목표" 2개 이상을 동시에 공격.
     * 가치 있는 목표 = 폰이 아닌 기물 중 (킹) 또는 (움직인 기물보다 비쌈) 또는 (상대가 보호하지 않음).
     * 경계 사례(반격으로 풀리는 포크, 포크한 기물이 공짜로 잡히는 경우)는 아직 거르지 않는다.
     */
    boolean isFork(Board after, int forkSquare) {
        Piece forker = after.pieceAt(forkSquare);
        if (forker == null) return false;
        Color enemy = forker.color().opposite();
        int targets = 0;
        for (int sq : after.attacksFrom(forkSquare)) {
            Piece target = after.pieceAt(sq);
            if (target == null || target.color() != enemy || target.type() == PieceType.PAWN) continue;
            boolean valuable = target.type() == PieceType.KING
                    || target.type().value() > forker.type().value()
                    || !after.isAttacked(sq, enemy);
            if (valuable) targets++;
        }
        return targets >= 2;
    }

    /** 핀 하나: 묶인 상대 기물 칸과 그 뒤 (킹 또는 더 비싼) 상대 기물 칸. */
    record Pin(int pinned, int behind) {}

    /**
     * PIN: 둔 수가 핀을 새로 만든다 (docs/DECISIONS.md). 둔 뒤에만 있는 핀이 하나라도 있으면 참.
     * 절대 핀(뒤가 킹)·상대 핀(뒤가 더 비싼 기물) 모두 포함. 이미 있던 핀을 유지만 하는 수는 제외.
     */
    boolean createsPin(Board before, Board after, Color me) {
        Set<Pin> existing = pins(before, me);
        for (Pin p : pins(after, me)) {
            if (!existing.contains(p)) return true;
        }
        return false;
    }

    /** me 편 장거리 기물(B/R/Q)이 거는 핀 목록. */
    Set<Pin> pins(Board b, Color me) {
        Set<Pin> out = new HashSet<>();
        for (int from = 0; from < 64; from++) {
            Piece slider = b.pieceAt(from);
            if (slider == null || slider.color() != me || !isSlider(slider.type())) continue;
            for (int sq : b.attacksFrom(from)) {
                Piece front = b.pieceAt(sq);
                if (front == null || front.color() == me || front.type() == PieceType.KING) continue;
                int behindSq = nextPieceOnLine(b, from, sq);
                if (behindSq < 0) continue;
                Piece behind = b.pieceAt(behindSq);
                if (behind.color() == me) continue;
                if (behind.type() == PieceType.KING || behind.type().value() > front.type().value()) {
                    out.add(new Pin(sq, behindSq));
                }
            }
        }
        return out;
    }

    /**
     * 대국 분석용 PIN: 새 핀 중 묶인 기물이 폰이 아닌 것이 있거나, 묶인 폰이 방금 움직인 기물의 칸을
     * (핀 줄 밖으로) 잡을 수 있었던 것 — 핀 때문에 되잡지 못하는 경우 — 이 있으면 참.
     * 그 밖의 폰 핀(예: 킹 앞 g2 폰이 g파일로 묶임)은 실제 대국에서 기물 득실의 이유가 아닌 경우가 대부분이라 뺀다.
     * 채점·테마 연습은 이 판정을 쓰지 않는다 (docs/DECISIONS.md "대국 분석의 전술 이름").
     */
    public boolean createsMeaningfulPin(Board before, Move move) {
        Board after = before.apply(move);
        Color me = before.pieceAt(move.from()).color();
        Set<Pin> existing = pins(before, me);
        for (Pin p : pins(after, me)) {
            if (existing.contains(p)) continue;
            if (after.pieceAt(p.pinned()).type() != PieceType.PAWN) return true;
            if (after.attacksFrom(p.pinned()).contains(move.to()) && !onLine(p.pinned(), p.behind(), move.to())) return true;
        }
        return false;
    }

    /** c가 a·b를 잇는 직선 위에 있는가. */
    private static boolean onLine(int a, int b, int c) {
        int df = Square.file(b) - Square.file(a), dr = Square.rank(b) - Square.rank(a);
        int ef = Square.file(c) - Square.file(a), er = Square.rank(c) - Square.rank(a);
        return df * er == dr * ef;
    }

    /** 스큐어 하나: 앞(공격받는, 더 비싸거나 킹) 상대 기물 칸과 그 뒤 상대 기물 칸. */
    record Skewer(int front, int behind) {}

    /**
     * SKEWER: 둔 수가 스큐어를 새로 만든다 (docs/DECISIONS.md). PIN의 거울: 앞이 킹이거나 뒤보다 비쌈.
     * 뒤 기물은 "잡을 만한" 것만 (FORK의 가치 있는 목표와 같은 생각): 폰 제외, 앞 기물 말고는 상대가
     * 보호하지 않거나 스큐어 건 기물보다 비쌈. 앞과 뒤 값이 같으면 PIN도 SKEWER도 아님.
     */
    boolean createsSkewer(Board before, Board after, Color me) {
        Set<Skewer> existing = skewers(before, me);
        for (Skewer k : skewers(after, me)) {
            if (!existing.contains(k)) return true;
        }
        return false;
    }

    /** me 편 장거리 기물(B/R/Q)이 거는 스큐어 목록. */
    Set<Skewer> skewers(Board b, Color me) {
        Set<Skewer> out = new HashSet<>();
        Color enemy = me.opposite();
        for (int from = 0; from < 64; from++) {
            Piece slider = b.pieceAt(from);
            if (slider == null || slider.color() != me || !isSlider(slider.type())) continue;
            for (int sq : b.attacksFrom(from)) {
                Piece front = b.pieceAt(sq);
                if (front == null || front.color() != enemy) continue;
                int behindSq = nextPieceOnLine(b, from, sq);
                if (behindSq < 0) continue;
                Piece behind = b.pieceAt(behindSq);
                if (behind.color() != enemy || behind.type() == PieceType.KING
                        || behind.type() == PieceType.PAWN) continue;
                boolean frontHeavier = front.type() == PieceType.KING
                        || front.type().value() > behind.type().value();
                if (!frontHeavier) continue;
                boolean worthTaking = behind.type().value() > slider.type().value()
                        || !defendedExcept(b, behindSq, enemy, sq);
                if (worthTaking) out.add(new Skewer(sq, behindSq));
            }
        }
        return out;
    }

    /**
     * DISCOVERED_ATTACK: 둔 수로 길이 열려, 제자리에 있던 내 장거리 기물(B/R/Q)이 상대의 가치 있는 목표를
     * 새로 공격한다 (docs/DECISIONS.md). 가치 있는 목표 = 폰이 아닌 기물 중 킹(디스커버드 체크 포함) /
     * 그 장거리 기물보다 비쌈 / 상대가 보호하지 않음 (FORK와 같은 기준). 움직인 기물 자신의 공격은 보지 않는다.
     */
    boolean isDiscoveredAttack(Board before, Board after, Color me) {
        Color enemy = me.opposite();
        for (int from = 0; from < 64; from++) {
            Piece slider = after.pieceAt(from);
            if (slider == null || slider.color() != me || !isSlider(slider.type())) continue;
            if (!slider.equals(before.pieceAt(from))) continue; // 움직인 기물(캐슬링 룩 포함)은 제외
            List<Integer> old = before.attacksFrom(from);
            for (int sq : after.attacksFrom(from)) {
                Piece target = after.pieceAt(sq);
                if (target == null || target.color() != enemy || target.type() == PieceType.PAWN) continue;
                if (old.contains(sq)) continue;
                if (target.type() == PieceType.KING
                        || target.type().value() > slider.type().value()
                        || !after.isAttacked(sq, enemy)) return true;
            }
        }
        return false;
    }

    /**
     * HANGING_PIECE: 보호받지 않는 상대 기물(폰·킹 제외)을 잡는다 (docs/DECISIONS.md).
     * "보호받지 않음" = 잡은 뒤 그 칸을 상대가 공격하지 않음 (내 장거리 기물 뒤에 숨어 있던 보호도 잡은 뒤 포지션에서 보이므로 함께 셈).
     * 상대 킹만 공격하는데 그 칸을 내 다른 기물이 지키면 킹은 되잡을 수 없으므로 보호 없음으로 본다.
     * 실제로 공짜인지(되잡기 말고 다른 반격)는 결과 축(Stockfish 득실)이 본다.
     */
    boolean capturesHangingPiece(Board before, Board after, Move move) {
        Piece captured = before.pieceAt(move.to());
        Piece mover = before.pieceAt(move.from());
        if (captured == null || captured.color() == mover.color()
                || captured.type() == PieceType.PAWN || captured.type() == PieceType.KING) return false;
        Color enemy = mover.color().opposite();
        List<Integer> recapturers = after.attackers(move.to(), enemy);
        if (recapturers.isEmpty()) return true;
        boolean onlyKing = recapturers.size() == 1 && after.pieceAt(recapturers.get(0)).type() == PieceType.KING;
        return onlyKing && after.isAttacked(move.to(), mover.color());
    }

    /** by 편이 target을 보호하는가 (except 칸의 기물은 빼고 — 스큐어 앞 기물은 비켜야 하므로). */
    private static boolean defendedExcept(Board b, int target, Color by, int except) {
        for (int s : b.attackers(target, by)) {
            if (s != except) return true;
        }
        return false;
    }

    private static boolean isSlider(PieceType t) {
        return t == PieceType.BISHOP || t == PieceType.ROOK || t == PieceType.QUEEN;
    }

    /**
     * from → through 방향으로 through 다음에 처음 나오는 기물 칸 (없으면 -1).
     * through는 from의 장거리 기물 attacksFrom 결과이므로 같은 줄(가로·세로·대각선) 위에 있다.
     */
    private static int nextPieceOnLine(Board b, int from, int through) {
        int df = Integer.signum(Square.file(through) - Square.file(from));
        int dr = Integer.signum(Square.rank(through) - Square.rank(from));
        int f = Square.file(through) + df, r = Square.rank(through) + dr;
        while (Square.onBoard(f, r)) {
            int s = Square.of(f, r);
            if (b.pieceAt(s) != null) return s;
            f += df;
            r += dr;
        }
        return -1;
    }
}
