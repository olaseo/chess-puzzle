package com.chesspuzzle.puzzles;

/** 그 theme·레이팅 범위에 퍼즐이 없음, 없는 id → 404 PUZZLE_NOT_FOUND */
public class PuzzleNotFoundException extends RuntimeException {
    public PuzzleNotFoundException(String message) {
        super(message);
    }
}
