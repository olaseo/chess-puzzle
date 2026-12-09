package com.chesspuzzle.puzzles;

/** 퍼즐 요청 값 오류 (minRating &gt; maxRating 등) → 400 BAD_REQUEST */
public class InvalidPuzzleQueryException extends RuntimeException {
    public InvalidPuzzleQueryException(String message) {
        super(message);
    }
}
