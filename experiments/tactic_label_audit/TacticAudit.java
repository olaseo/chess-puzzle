package com.chesspuzzle.grading;

import com.chesspuzzle.chess.*;
import java.io.*;
import java.util.*;

/** 입력 TSV: id \t fen \t uci 수순(첫 수 = 전술 수) \t 고른 이름. 출력: 감지 전술별 목표 칸·실제 잡힌 목표·판정. */
public class TacticAudit {
    static final int PLIES = 12;

    public static void main(String[] a) throws Exception {
        TacticDetector d = new TacticDetector();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        String line;
        while ((line = in.readLine()) != null) {
            String[] f = line.split("\t");
            Board b = Board.fromFen(f[1]);
            List<String> moves = List.of(f[2].split(" "));
            Move m = Move.fromUci(moves.get(0));
            Color me = b.pieceAt(m.from()).color();
            List<Theme> found = d.detect(b, m);
            Map<Theme, Set<Integer>> targets = targets(d, b, m, me, found);
            // 수순을 따라가며 목표 기물(칸으로 시작)이 내 쪽에게 잡히는지
            Set<Integer> wonStart = capturedTargets(b, moves, me, targets.values().stream().flatMap(Set::stream).toList());
            StringBuilder out = new StringBuilder(f[0] + "\t" + f[3] + "\t" + found + "\t");
            List<String> ok = new ArrayList<>();
            for (Theme t : found) {
                boolean hit = targets.get(t).stream().anyMatch(wonStart::contains);
                StringBuilder sq = new StringBuilder();
                for (int s : targets.get(t)) sq.append(Square.name(s)).append(b.apply(m).pieceAt(s) == null ? "" : String.valueOf(b.apply(m).pieceAt(s).fenChar())).append(',');
                out.append(t).append("[").append(sq).append("]").append(hit ? "=WON " : "=no ");
                if (hit) ok.add(t.name());
            }
            StringBuilder won = new StringBuilder();
            for (int s : wonStart) won.append(Square.name(s)).append(' ');
            out.append("\twon:").append(won).append("\tok:").append(ok);
            System.out.println(out);
        }
    }

    static Map<Theme, Set<Integer>> targets(TacticDetector d, Board before, Move m, Color me, List<Theme> found) {
        Board after = before.apply(m);
        Color enemy = me.opposite();
        Map<Theme, Set<Integer>> t = new EnumMap<>(Theme.class);
        for (Theme th : found) t.put(th, new LinkedHashSet<>());
        if (found.contains(Theme.FORK)) {
            Piece forker = after.pieceAt(m.to());
            for (int sq : after.attacksFrom(m.to())) {
                Piece p = after.pieceAt(sq);
                if (p == null || p.color() != enemy || p.type() == PieceType.PAWN) continue;
                if (p.type() == PieceType.KING || p.type().value() > forker.type().value() || !after.isAttacked(sq, enemy)) t.get(Theme.FORK).add(sq);
            }
        }
        if (found.contains(Theme.PIN)) {
            Set<TacticDetector.Pin> old = d.pins(before, me);
            for (TacticDetector.Pin p : d.pins(after, me)) if (!old.contains(p)) { t.get(Theme.PIN).add(p.pinned()); t.get(Theme.PIN).add(p.behind()); }
        }
        if (found.contains(Theme.SKEWER)) {
            Set<TacticDetector.Skewer> old = d.skewers(before, me);
            for (TacticDetector.Skewer k : d.skewers(after, me)) if (!old.contains(k)) { t.get(Theme.SKEWER).add(k.front()); t.get(Theme.SKEWER).add(k.behind()); }
        }
        if (found.contains(Theme.DISCOVERED_ATTACK)) {
            for (int from = 0; from < 64; from++) {
                Piece s = after.pieceAt(from);
                if (s == null || s.color() != me || !(s.type() == PieceType.BISHOP || s.type() == PieceType.ROOK || s.type() == PieceType.QUEEN)) continue;
                if (!s.equals(before.pieceAt(from))) continue;
                List<Integer> old = before.attacksFrom(from);
                for (int sq : after.attacksFrom(from)) {
                    Piece p = after.pieceAt(sq);
                    if (p == null || p.color() != enemy || p.type() == PieceType.PAWN || old.contains(sq)) continue;
                    if (p.type() == PieceType.KING || p.type().value() > s.type().value() || !after.isAttacked(sq, enemy)) t.get(Theme.DISCOVERED_ATTACK).add(sq);
                }
            }
        }
        if (found.contains(Theme.HANGING_PIECE)) t.get(Theme.HANGING_PIECE).add(m.to());
        return t;
    }

    /** 목표 기물(첫 수 뒤 포지션의 칸) 중 PLIES 안에 내 쪽에게 잡힌 것 (시작 칸으로 돌려줌). 첫 수가 잡은 기물은 첫 수 칸. */
    static Set<Integer> capturedTargets(Board b, List<String> moves, Color me, List<Integer> startSquares) {
        Set<Integer> won = new LinkedHashSet<>();
        Map<Integer, Integer> where = new HashMap<>(); // 현재 칸 → 시작 칸
        Move first = Move.fromUci(moves.get(0));
        Piece cap = b.pieceAt(first.to());
        if (cap != null && cap.type().value() >= 3 && startSquares.contains(first.to())) won.add(first.to());
        b = b.apply(first);
        for (int s : startSquares) {
            Piece p = b.pieceAt(s);
            if (s != first.to() && p != null && p.type() != PieceType.PAWN && p.type() != PieceType.KING) where.put(s, s);
        }
        for (int i = 1; i < Math.min(PLIES, moves.size()); i++) {
            Move m = Move.fromUci(moves.get(i));
            Color mover = b.pieceAt(m.from()).color();
            if (where.containsKey(m.to()) && mover == me) won.add(where.remove(m.to()));
            else where.remove(m.to());
            if (where.containsKey(m.from())) where.put(m.to(), where.remove(m.from()));
            b = b.apply(m);
        }
        return won;
    }
}
