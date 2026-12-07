package com.chesspuzzle.chess;

/** 칸 번호: 0 = a1, 7 = h1, 56 = a8, 63 = h8. */
public final class Square {
    private Square() {
    }

    public static int of(int file, int rank) {
        return rank * 8 + file;
    }

    public static int file(int sq) {
        return sq % 8;
    }

    public static int rank(int sq) {
        return sq / 8;
    }

    public static boolean onBoard(int file, int rank) {
        return file >= 0 && file < 8 && rank >= 0 && rank < 8;
    }

    public static int parse(String s) {
        if (s == null || s.length() != 2) throw new IllegalArgumentException("잘못된 칸: " + s);
        int file = s.charAt(0) - 'a';
        int rank = s.charAt(1) - '1';
        if (!onBoard(file, rank)) throw new IllegalArgumentException("잘못된 칸: " + s);
        return of(file, rank);
    }

    public static String name(int sq) {
        return "" + (char) ('a' + file(sq)) + (char) ('1' + rank(sq));
    }
}
