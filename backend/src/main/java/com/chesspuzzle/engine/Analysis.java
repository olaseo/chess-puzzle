package com.chesspuzzle.engine;

import java.util.List;

/** 한 번의 분석 결과. lines는 MultiPV 순위 순서. */
public record Analysis(List<PvLine> lines, String bestMove) {
    public PvLine best() {
        return lines.isEmpty() ? null : lines.get(0);
    }
}
