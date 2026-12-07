package com.chesspuzzle.chess;

import java.util.ArrayList;
import java.util.List;

/**
 * 가벼운 보드 모델: FEN 파싱·검증, 공격 계산, 기물 점수, 수 적용(기물 배치).
 * 합법수 생성은 하지 않는다 — 합법성·메이트 판정은 Stockfish에 맡긴다 (docs/DECISIONS.md).
 */
public final class Board {
    private static final int[][] KNIGHT_STEPS = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] KING_STEPS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final int[][] ROOK_DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] BISHOP_DIRS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private final Piece[] squares;
    private final Color sideToMove;
    private final String castling;
    private final String enPassant;
    private final int halfmove;
    private final int fullmove;

    private Board(Piece[] squares, Color sideToMove, String castling, String enPassant, int halfmove, int fullmove) {
        this.squares = squares;
        this.sideToMove = sideToMove;
        this.castling = castling;
        this.enPassant = enPassant;
        this.halfmove = halfmove;
        this.fullmove = fullmove;
    }

    /** FEN을 파싱하고 엔진에 넘겨도 안전한 포지션인지 검증한다. 문제가 있으면 InvalidPositionException. */
    public static Board fromFen(String fen) {
        if (fen == null || fen.isBlank()) throw new InvalidPositionException("FEN이 비어 있습니다");
        String[] f = fen.trim().split("\\s+");
        if (f.length != 4 && f.length != 6) {
            throw new InvalidPositionException("FEN 필드 개수가 잘못되었습니다 (4개 또는 6개)");
        }
        Piece[] sq = parsePlacement(f[0]);

        Color side = switch (f[1]) {
            case "w" -> Color.WHITE;
            case "b" -> Color.BLACK;
            default -> throw new InvalidPositionException("차례는 w 또는 b여야 합니다");
        };
        int half = 0, full = 1;
        if (f.length == 6) {
            try {
                half = Integer.parseInt(f[4]);
                full = Integer.parseInt(f[5]);
            } catch (NumberFormatException e) {
                throw new InvalidPositionException("반수/수 번호가 숫자가 아닙니다");
            }
            if (half < 0 || full < 1) throw new InvalidPositionException("반수/수 번호 범위가 잘못되었습니다");
        }
        Board b = new Board(sq, side, f[2], f[3], half, full);
        b.validate();
        return b;
    }

    private static Piece[] parsePlacement(String placement) {
        String[] ranks = placement.split("/", -1);
        if (ranks.length != 8) throw new InvalidPositionException("FEN의 줄 수가 8이 아닙니다");
        Piece[] sq = new Piece[64];
        for (int i = 0; i < 8; i++) {
            int rank = 7 - i;
            int file = 0;
            for (char c : ranks[i].toCharArray()) {
                if (c >= '1' && c <= '8') {
                    file += c - '0';
                } else if ("pnbrqkPNBRQK".indexOf(c) >= 0) {
                    if (file > 7) throw new InvalidPositionException((rank + 1) + "번째 줄의 칸 수가 8을 넘습니다");
                    sq[Square.of(file, rank)] = Piece.fromFenChar(c);
                    file++;
                } else {
                    throw new InvalidPositionException("FEN에 알 수 없는 문자: " + c);
                }
            }
            if (file != 8) throw new InvalidPositionException((rank + 1) + "번째 줄의 칸 수가 8이 아닙니다");
        }
        return sq;
    }

    private void validate() {
        for (Color c : Color.values()) {
            int kings = 0, pawns = 0, total = 0;
            for (int s = 0; s < 64; s++) {
                Piece p = squares[s];
                if (p == null || p.color() != c) continue;
                total++;
                if (p.type() == PieceType.KING) kings++;
                if (p.type() == PieceType.PAWN) {
                    pawns++;
                    if (Square.rank(s) == 0 || Square.rank(s) == 7) {
                        throw new InvalidPositionException("폰이 1번째나 8번째 줄에 있습니다: " + Square.name(s));
                    }
                }
            }
            if (kings != 1) throw new InvalidPositionException(name(c) + " 킹이 정확히 1개가 아닙니다");
            if (pawns > 8) throw new InvalidPositionException(name(c) + " 폰이 8개를 넘습니다");
            if (total > 16) throw new InvalidPositionException(name(c) + " 기물이 16개를 넘습니다");
        }
        validateCastling();
        validateEnPassant();
        if (inCheck(sideToMove.opposite())) {
            throw new InvalidPositionException("차례가 아닌 쪽(" + name(sideToMove.opposite()) + ")이 체크 상태입니다. 차례를 확인하세요");
        }
    }

    private void validateCastling() {
        if (castling.equals("-")) return;
        if (!castling.matches("K?Q?k?q?") || castling.isEmpty()) {
            throw new InvalidPositionException("캐슬링 표기가 잘못되었습니다: " + castling);
        }
        for (char c : castling.toCharArray()) {
            Color color = Character.isUpperCase(c) ? Color.WHITE : Color.BLACK;
            int rank = color == Color.WHITE ? 0 : 7;
            int rookFile = Character.toLowerCase(c) == 'k' ? 7 : 0;
            if (!new Piece(color, PieceType.KING).equals(squares[Square.of(4, rank)])
                    || !new Piece(color, PieceType.ROOK).equals(squares[Square.of(rookFile, rank)])) {
                throw new InvalidPositionException("캐슬링 권리(" + c + ")와 킹/룩 위치가 맞지 않습니다");
            }
        }
    }

    private void validateEnPassant() {
        if (enPassant.equals("-")) return;
        int target;
        try {
            target = Square.parse(enPassant);
        } catch (IllegalArgumentException e) {
            throw new InvalidPositionException("앙파상 칸이 잘못되었습니다: " + enPassant);
        }
        int expectedRank = sideToMove == Color.WHITE ? 5 : 2;
        int pawnRank = sideToMove == Color.WHITE ? 4 : 3;
        Piece pushed = squares[Square.of(Square.file(target), pawnRank)];
        if (Square.rank(target) != expectedRank || squares[target] != null
                || !new Piece(sideToMove.opposite(), PieceType.PAWN).equals(pushed)) {
            throw new InvalidPositionException("앙파상 칸이 포지션과 맞지 않습니다: " + enPassant);
        }
    }

    private static String name(Color c) {
        return c == Color.WHITE ? "백" : "흑";
    }

    // ---------- 조회 ----------

    public Piece pieceAt(int sq) {
        return squares[sq];
    }

    public Color sideToMove() {
        return sideToMove;
    }

    public int kingSquare(Color c) {
        Piece king = new Piece(c, PieceType.KING);
        for (int s = 0; s < 64; s++) {
            if (king.equals(squares[s])) return s;
        }
        throw new IllegalStateException("킹 없음");
    }

    /** 킹을 제외한 기물 점수 합 (폰=1). */
    public int material(Color c) {
        int sum = 0;
        for (Piece p : squares) {
            if (p != null && p.color() == c) sum += p.type().value();
        }
        return sum;
    }

    /** c 쪽 기준 기물 점수 차 (내 점수 - 상대 점수). */
    public int materialBalance(Color c) {
        return material(c) - material(c.opposite());
    }

    // ---------- 공격 계산 ----------

    /** from 칸의 기물이 공격하는 칸 목록 (자기 편 기물이 있는 칸 포함 = 보호). */
    public List<Integer> attacksFrom(int from) {
        Piece p = squares[from];
        List<Integer> out = new ArrayList<>();
        if (p == null) return out;
        int f = Square.file(from), r = Square.rank(from);
        switch (p.type()) {
            case PAWN -> {
                int dir = p.color() == Color.WHITE ? 1 : -1;
                for (int df : new int[]{-1, 1}) {
                    if (Square.onBoard(f + df, r + dir)) out.add(Square.of(f + df, r + dir));
                }
            }
            case KNIGHT -> addSteps(out, f, r, KNIGHT_STEPS);
            case KING -> addSteps(out, f, r, KING_STEPS);
            case BISHOP -> addRays(out, f, r, BISHOP_DIRS);
            case ROOK -> addRays(out, f, r, ROOK_DIRS);
            case QUEEN -> {
                addRays(out, f, r, BISHOP_DIRS);
                addRays(out, f, r, ROOK_DIRS);
            }
        }
        return out;
    }

    private static void addSteps(List<Integer> out, int f, int r, int[][] steps) {
        for (int[] s : steps) {
            if (Square.onBoard(f + s[0], r + s[1])) out.add(Square.of(f + s[0], r + s[1]));
        }
    }

    private void addRays(List<Integer> out, int f, int r, int[][] dirs) {
        for (int[] d : dirs) {
            int nf = f + d[0], nr = r + d[1];
            while (Square.onBoard(nf, nr)) {
                int s = Square.of(nf, nr);
                out.add(s);
                if (squares[s] != null) break;
                nf += d[0];
                nr += d[1];
            }
        }
    }

    /** by 편 기물 중 target 칸을 공격하는 기물의 칸 목록. */
    public List<Integer> attackers(int target, Color by) {
        List<Integer> out = new ArrayList<>();
        for (int s = 0; s < 64; s++) {
            Piece p = squares[s];
            if (p != null && p.color() == by && attacksFrom(s).contains(target)) out.add(s);
        }
        return out;
    }

    public boolean isAttacked(int target, Color by) {
        return !attackers(target, by).isEmpty();
    }

    public boolean inCheck(Color c) {
        return isAttacked(kingSquare(c), c.opposite());
    }

    // ---------- 수 적용 ----------

    /**
     * 수를 적용한 새 보드. 합법수(엔진이 확인한 수)라고 가정한다.
     * 캐슬링(킹 2칸 이동 → 룩 이동), 앙파상, 프로모션을 반영한다.
     * 캐슬링 권리·앙파상 칸은 배치에 맞게 갱신하지만 득실·전술 계산용이므로 엄밀성은 보장하지 않는다.
     */
    public Board apply(Move m) {
        Piece moving = squares[m.from()];
        if (moving == null) throw new IllegalArgumentException("출발 칸에 기물이 없습니다: " + m.uci());
        Piece[] next = squares.clone();
        int ff = Square.file(m.from()), tf = Square.file(m.to());
        int fr = Square.rank(m.from()), tr = Square.rank(m.to());

        if (moving.type() == PieceType.PAWN && ff != tf && next[m.to()] == null) {
            next[Square.of(tf, fr)] = null; // 앙파상으로 잡힌 폰
        }
        if (moving.type() == PieceType.KING && Math.abs(tf - ff) == 2) {
            int rookFrom = Square.of(tf > ff ? 7 : 0, fr);
            int rookTo = Square.of(tf > ff ? 5 : 3, fr);
            next[rookTo] = next[rookFrom];
            next[rookFrom] = null;
        }
        next[m.to()] = m.promotion() != null ? new Piece(moving.color(), m.promotion()) : moving;
        next[m.from()] = null;

        String ep = "-";
        if (moving.type() == PieceType.PAWN && Math.abs(tr - fr) == 2) {
            ep = Square.name(Square.of(ff, (fr + tr) / 2));
        }
        StringBuilder rights = new StringBuilder();
        for (char c : castling.replace("-", "").toCharArray()) {
            Color color = Character.isUpperCase(c) ? Color.WHITE : Color.BLACK;
            int rank = color == Color.WHITE ? 0 : 7;
            int rookSq = Square.of(Character.toLowerCase(c) == 'k' ? 7 : 0, rank);
            if (new Piece(color, PieceType.KING).equals(next[Square.of(4, rank)])
                    && new Piece(color, PieceType.ROOK).equals(next[rookSq])
                    && m.from() != Square.of(4, rank) && m.from() != rookSq) {
                rights.append(c);
            }
        }
        boolean resetsClock = moving.type() == PieceType.PAWN || squares[m.to()] != null;
        return new Board(next, sideToMove.opposite(), rights.isEmpty() ? "-" : rights.toString(), ep,
                resetsClock ? 0 : halfmove + 1, sideToMove == Color.BLACK ? fullmove + 1 : fullmove);
    }

    public String toFen() {
        StringBuilder sb = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                Piece p = squares[Square.of(file, rank)];
                if (p == null) {
                    empty++;
                } else {
                    if (empty > 0) sb.append(empty);
                    empty = 0;
                    sb.append(p.fenChar());
                }
            }
            if (empty > 0) sb.append(empty);
            if (rank > 0) sb.append('/');
        }
        return sb + " " + (sideToMove == Color.WHITE ? "w" : "b") + " " + castling + " " + enPassant
                + " " + halfmove + " " + fullmove;
    }
}
