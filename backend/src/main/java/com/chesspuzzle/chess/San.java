package com.chesspuzzle.chess;

import java.util.List;

/**
 * UCI 수 → SAN 표기 (Rxd8#, Nbd7, exd5, O-O, e8=Q+).
 * 체스 규칙을 다시 구현하지 않는다: 합법수 목록과 "응수 합법수가 있는가"는 Stockfish(go perft 1) 결과를 받는다.
 * 보드에서는 기물 종류·잡기 여부와 체크(Board.inCheck)만 본다.
 */
public final class San {
    private San() {
    }

    /**
     * @param before       수를 두기 전 보드
     * @param uci          둘 수 (합법수여야 함)
     * @param legalBefore  before 포지션의 합법수 전체 (UCI) — 같은 칸으로 가는 같은 기물 구분용
     * @param replyExists  수를 둔 뒤 상대에게 합법수가 있는가 — 없고 체크면 메이트(#)
     */
    public static String of(Board before, String uci, List<String> legalBefore, boolean replyExists) {
        Move m = Move.fromUci(uci);
        Piece p = before.pieceAt(m.from());
        if (p == null) throw new IllegalArgumentException("출발 칸에 기물이 없습니다: " + uci);
        int ff = Square.file(m.from()), tf = Square.file(m.to());

        StringBuilder sb = new StringBuilder();
        if (p.type() == PieceType.KING && Math.abs(tf - ff) == 2) {
            sb.append(tf > ff ? "O-O" : "O-O-O");
        } else if (p.type() == PieceType.PAWN) {
            if (ff != tf) sb.append((char) ('a' + ff)).append('x'); // 대각선 이동 = 잡기 (앙파상 포함)
            sb.append(Square.name(m.to()));
            if (m.promotion() != null) sb.append('=').append(Character.toUpperCase(m.promotion().symbol()));
        } else {
            sb.append(Character.toUpperCase(p.type().symbol()));
            sb.append(disambiguation(before, m, p, legalBefore));
            if (before.pieceAt(m.to()) != null) sb.append('x');
            sb.append(Square.name(m.to()));
        }

        Board after = before.apply(m);
        if (after.inCheck(p.color().opposite())) sb.append(replyExists ? '+' : '#');
        return sb.toString();
    }

    /** 같은 칸으로 갈 수 있는 같은 종류 기물이 있으면: 열이 다르면 열, 아니면 줄, 둘 다 겹치면 칸 전체. */
    private static String disambiguation(Board before, Move m, Piece p, List<String> legalBefore) {
        boolean ambiguous = false, sameFile = false, sameRank = false;
        for (String u : legalBefore) {
            Move o = Move.fromUci(u);
            if (o.to() != m.to() || o.from() == m.from() || !p.equals(before.pieceAt(o.from()))) continue;
            ambiguous = true;
            if (Square.file(o.from()) == Square.file(m.from())) sameFile = true;
            if (Square.rank(o.from()) == Square.rank(m.from())) sameRank = true;
        }
        if (!ambiguous) return "";
        String from = Square.name(m.from());
        if (!sameFile) return from.substring(0, 1);
        if (!sameRank) return from.substring(1);
        return from;
    }
}
