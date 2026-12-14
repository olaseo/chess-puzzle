package com.chesspuzzle.engine;

import com.chesspuzzle.chess.Color;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreAndParseTest {

    @Test
    void convertsOpponentViewToMoverView() {
        assertThat(Score.mateIn(0).fromMoverView()).isEqualTo(Score.mateIn(1));   // 둔 수로 메이트
        assertThat(Score.mateIn(-2).fromMoverView()).isEqualTo(Score.mateIn(3));  // 상대가 2수 뒤 메이트 당함
        assertThat(Score.mateIn(4).fromMoverView()).isEqualTo(Score.mateIn(-4));  // 내가 메이트 당함
        assertThat(Score.centipawns(-250).fromMoverView()).isEqualTo(Score.centipawns(250));
    }

    @Test
    void ordersMatesAboveCentipawns() {
        assertThat(Score.mateIn(1)).isGreaterThan(Score.mateIn(3));
        assertThat(Score.mateIn(3)).isGreaterThan(Score.centipawns(5000));
        assertThat(Score.mateIn(-5)).isGreaterThan(Score.mateIn(-1));
        assertThat(Score.centipawns(-5000)).isGreaterThan(Score.mateIn(-5));
    }

    @Test
    void formatsFromWhitePerspective() {
        assertThat(Score.mateIn(2).format(Color.WHITE)).isEqualTo("M2");
        assertThat(Score.mateIn(2).format(Color.BLACK)).isEqualTo("M-2");
        assertThat(Score.centipawns(250).format(Color.BLACK)).isEqualTo("-2.50");
    }

    @Test
    void parsesInfoLines() {
        PvLine l = UciEngine.parseInfo("info depth 12 seldepth 3 multipv 2 score mate 1 nodes 100 nps 1 pv b1b8 h8g8");
        assertThat(l).isEqualTo(new PvLine(2, Score.mateIn(1), List.of("b1b8", "h8g8")));
        assertThat(UciEngine.parseInfo("info depth 5 score cp 30 lowerbound nodes 1 pv e2e4")).isNull();
        assertThat(UciEngine.parseInfo("info depth 1 currmove e2e4 currmovenumber 1")).isNull();
    }

    @Test
    void goCommandAddsNodeLimitOnlyWhenSet() {
        assertThat(UciEngine.goCommand(1000, 0)).isEqualTo("go movetime 1000");
        assertThat(UciEngine.goCommand(1000, 500000)).isEqualTo("go nodes 500000 movetime 1000");
    }

    @Test
    void readsLastNodesAndTimeFromInfo() {
        long[] nt = {-1, -1};
        UciEngine.readNodesTime("info depth 17 seldepth 34 multipv 1 score cp -664 nodes 489743 nps 489254 hashfull 900 tbhits 0 time 1001 pv d2d4 e3d4", nt);
        assertThat(nt).containsExactly(489743, 1001);
        UciEngine.readNodesTime("info depth 1 currmove e2e4 currmovenumber 1", nt);   // nodes·time 없는 줄은 그대로
        assertThat(nt).containsExactly(489743, 1001);
    }

    @Test
    void stoppedByTimeOnlyWhenTimeCapHitBeforeNodeLimit() {
        assertThat(new Analysis(List.of(), "e2e4", 489_743, 1000).stoppedByTime(500_000, 1000)).isTrue();
        assertThat(new Analysis(List.of(), "e2e4", 500_481, 823).stoppedByTime(500_000, 1000)).isFalse();   // 노드 한도 먼저
        assertThat(new Analysis(List.of(), "e2e4", 1_200, 3).stoppedByTime(500_000, 1000)).isFalse();       // 탐색이 일찍 끝남 (시간도 노드도 아님)
        assertThat(new Analysis(List.of(), "e2e4", 900_000, 1000).stoppedByTime(0, 1000)).isFalse();        // 노드 한도 없음 (시간만)
        assertThat(new Analysis(List.of(), "e2e4").stoppedByTime(500_000, 1000)).isFalse();                // 값 모름
    }
}
