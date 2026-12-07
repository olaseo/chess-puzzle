package com.chesspuzzle.chess;

import java.util.regex.Pattern;

/** UCI 표기 수 (e2e4, e7e8q). 합법성은 여기서 판단하지 않는다 (Stockfish가 판단). */
public record Move(int from, int to, PieceType promotion) {
    private static final Pattern UCI = Pattern.compile("[a-h][1-8][a-h][1-8][nbrq]?");

    public static boolean isUciSyntax(String s) {
        return s != null && UCI.matcher(s).matches();
    }

    public static Move fromUci(String s) {
        if (!isUciSyntax(s)) throw new IllegalArgumentException("잘못된 UCI 수: " + s);
        PieceType promo = s.length() == 5 ? PieceType.fromSymbol(s.charAt(4)) : null;
        return new Move(Square.parse(s.substring(0, 2)), Square.parse(s.substring(2, 4)), promo);
    }

    public String uci() {
        return Square.name(from) + Square.name(to) + (promotion == null ? "" : String.valueOf(promotion.symbol()));
    }
}
