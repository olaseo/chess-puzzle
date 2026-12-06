package com.chesspuzzle.engine;

import java.util.List;

/** MultiPV 한 줄: 순위, 평가(차례인 쪽 기준), 수순(UCI). */
public record PvLine(int rank, Score score, List<String> moves) {
    public String firstMove() {
        return moves.isEmpty() ? null : moves.get(0);
    }
}
