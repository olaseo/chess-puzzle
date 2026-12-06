package com.chesspuzzle.chess;

public record Piece(Color color, PieceType type) {

    public static Piece fromFenChar(char c) {
        return new Piece(Character.isUpperCase(c) ? Color.WHITE : Color.BLACK, PieceType.fromSymbol(c));
    }

    public char fenChar() {
        return color == Color.WHITE ? Character.toUpperCase(type.symbol()) : type.symbol();
    }
}
