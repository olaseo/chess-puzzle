package com.chesspuzzle.chess;

/** 기물 종류와 기물 점수(폰=1). 킹은 득실 계산에서 제외(0). */
public enum PieceType {
    PAWN('p', 1), KNIGHT('n', 3), BISHOP('b', 3), ROOK('r', 5), QUEEN('q', 9), KING('k', 0);

    private final char symbol;
    private final int value;

    PieceType(char symbol, int value) {
        this.symbol = symbol;
        this.value = value;
    }

    public char symbol() {
        return symbol;
    }

    public int value() {
        return value;
    }

    public static PieceType fromSymbol(char c) {
        char lower = Character.toLowerCase(c);
        for (PieceType t : values()) {
            if (t.symbol == lower) return t;
        }
        throw new IllegalArgumentException("알 수 없는 기물: " + c);
    }
}
