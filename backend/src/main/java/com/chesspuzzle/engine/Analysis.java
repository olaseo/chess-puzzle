package com.chesspuzzle.engine;

import java.util.List;

/**
 * 한 번의 분석 결과. lines는 MultiPV 순위 순서.
 * nodes·timeMs는 bestmove 직전 마지막 info의 값 (모르면 -1).
 */
public record Analysis(List<PvLine> lines, String bestMove, long nodes, long timeMs) {
    public Analysis(List<PvLine> lines, String bestMove) {
        this(lines, bestMove, -1, -1);
    }

    public PvLine best() {
        return lines.isEmpty() ? null : lines.get(0);
    }

    /**
     * 노드 한도 전에 시간 상한에 먼저 닿아 멈췄는가. 이때 탐색량이 그때그때의 CPU 속도에 따라 달라
     * 같은 요청도 실행마다 결과(응수·평가)가 달라질 수 있다 (docs/DECISIONS.md "서버 응수가 실행마다 바뀌는 원인").
     * 노드 한도가 없거나(0) 값을 모르면 false.
     */
    public boolean stoppedByTime(long nodeLimit, long movetimeMs) {
        return nodeLimit > 0 && nodes >= 0 && nodes < nodeLimit && timeMs >= movetimeMs;
    }
}
