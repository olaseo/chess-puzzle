package com.chesspuzzle.engine;

import com.chesspuzzle.chess.Color;

/**
 * UCI 평가값. 항상 "그 포지션에서 둘 차례인 쪽" 기준.
 * mate > 0: 차례인 쪽이 mate수 안에 메이트, mate < 0: 당함, mate == 0: 이미 메이트 당한 상태.
 */
public record Score(Integer cp, Integer mate) implements Comparable<Score> {
    private static final int MATE_BASE = 100_000;

    public static Score centipawns(int cp) {
        return new Score(cp, null);
    }

    public static Score mateIn(int moves) {
        return new Score(null, moves);
    }

    public boolean isMate() {
        return mate != null;
    }

    /** 차례인 쪽이 메이트시키는 평가인가. */
    public boolean isWinningMate() {
        return mate != null && mate > 0;
    }

    /** 비교용 정수 (클수록 차례인 쪽에 유리). */
    public int rank() {
        if (mate == null) return cp;
        return mate > 0 ? MATE_BASE - mate : -MATE_BASE - mate;
    }

    @Override
    public int compareTo(Score o) {
        return Integer.compare(rank(), o.rank());
    }

    /**
     * 상대 차례 포지션의 평가를 "그 직전에 수를 둔 쪽" 기준으로 바꾼다.
     * 예: 수를 둔 뒤 상대 기준 mate -2 (상대가 2수 안에 메이트 당함) → 둔 쪽 기준 M3 (방금 둔 수 포함 3수).
     */
    public Score fromMoverView() {
        if (mate == null) return centipawns(-cp);
        if (mate <= 0) return mateIn(-mate + 1);
        return mateIn(-mate);
    }

    /** API 표기: 백 기준. "M3"(백이 메이트), "M-3"(흑이 메이트), "+2.50". */
    public String format(Color pov) {
        int sign = pov == Color.WHITE ? 1 : -1;
        if (mate != null) return "M" + (sign * mate);
        return String.format("%+.2f", sign * cp / 100.0);
    }
}
