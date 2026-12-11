package com.chesspuzzle.review;

import com.chesspuzzle.review.ReviewJudge.PraiseCode;
import com.chesspuzzle.review.ReviewResult.Feedback;
import com.chesspuzzle.review.ReviewResult.MoveReview;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 판 전체에 대한 한쪽의 총평 (규칙 기반). 수마다의 분석 결과(기대 승률·판정·좋은 수·수 표기)만 보고 만든다.
 * 종류: 판의 흐름 → 좋았던 수 → 최선수 일치 → 단계별 손실 → 마무리 → 오프닝 원칙. 기준 값의 근거는 docs/DECISIONS.md "판 전체 총평".
 */
public final class ReviewOverview {
    /** 기대 승률(%)이 이 이상이면 이기는 형세 / 이 이하면 지는 형세로 본다. */
    static final double WINNING = 80.0, LOSING = 20.0;
    /** 흐름 판단에 쓰는 "앞섬/밀림" 경계. */
    static final double AHEAD = 60.0, BEHIND = 40.0;
    /** "줄곧 주도"로 보려면 끝이 이 이상이고 한 번도 DOMINATE_FLOOR 아래로 내려가지 않아야 한다. */
    static final double DOMINATE_END = 70.0, DOMINATE_FLOOR = 35.0;
    /** "줄곧 밀림"으로 보려면 끝이 이 이하이고 한 번도 OUTPLAYED_CEIL 위로 올라가지 않아야 한다. */
    static final double OUTPLAYED_END = 30.0, OUTPLAYED_CEIL = 65.0;
    /** 마무리(CONVERSION): 내 수 뒤 기대 승률이 이 이상이 된 때부터 본다. */
    static final double CONVERT_FROM = 85.0;
    /** 단계별 손실: 그 단계에 내 수가 이만큼은 있어야 센다. 단계 사이 차이가 PHASE_GAP 이상이면 약한 단계를 짚는다. */
    static final int PHASE_MIN_MOVES = 3;
    static final double PHASE_GAP = 2.0;
    /** 오프닝 원칙: 내 수가 이만큼은 있어야 본다 / 이 수까지 캐슬링·전개를 본다 / 이 수까지 퀸을 QUEEN_MOVES번 이상 움직이면 짚는다. */
    static final int OPENING_MOVES = 10, QUEEN_WINDOW = 8, QUEEN_MOVES = 3;
    /** 캐슬링을 안 했다고 짚으려면 내 수가 이만큼은 있어야 한다 (짧은 판은 제외). */
    static final int NO_CASTLE_MIN_MOVES = 15;
    static final int MAX_EXAMPLES = 4;

    private ReviewOverview() {
    }

    public static List<Feedback> build(List<MoveReview> all, String color, boolean standardStart) {
        List<MoveReview> mine = all.stream().filter(m -> m.color().equals(color)).toList();
        List<Feedback> out = new ArrayList<>();
        if (mine.isEmpty()) return out;
        add(out, flow(all, color));
        add(out, goodMoves(mine));
        add(out, bestRate(mine));
        add(out, phases(mine));
        add(out, conversion(all, mine, color));
        if (standardStart && mine.size() >= OPENING_MOVES) out.addAll(opening(all, mine, color));
        return List.copyOf(out);
    }

    private static void add(List<Feedback> out, Feedback f) {
        if (f != null) out.add(f);
    }

    /** 그 수를 둔 뒤 color 쪽의 기대 승률(%). */
    static double win(MoveReview m, String color) {
        return color.equals("w") ? m.winWhite() : 100.0 - m.winWhite();
    }

    private static boolean isError(MoveReview m) {
        return m.judgment() == Judgment.MISTAKE || m.judgment() == Judgment.BLUNDER;
    }

    private static String pct(double v) {
        return Math.round(v) + "%";
    }

    // ---------- 판의 흐름 ----------

    static Feedback flow(List<MoveReview> all, String color) {
        int n = all.size();
        int peakAt = 0, troughAt = 0;
        for (int i = 1; i < n; i++) {
            if (win(all.get(i), color) > win(all.get(peakAt), color)) peakAt = i;
            if (win(all.get(i), color) < win(all.get(troughAt), color)) troughAt = i;
        }
        double peak = win(all.get(peakAt), color), trough = win(all.get(troughAt), color), end = win(all.get(n - 1), color);

        if (peak >= WINNING && end <= BEHIND && peakAt < n - 1) {
            MoveReview turn = worst(all, peakAt + 1, color);
            String text = "이기던 판을 놓쳤습니다. " + ReviewAdvisor.label(all.get(peakAt)) + " 뒤 기대 승률이 " + pct(peak) + "였지만 "
                    + (turn != null ? ReviewAdvisor.label(turn) + "에서 가장 크게 잃었고(" + turn.loss() + "%p), " : "")
                    + "마지막에는 " + pct(end) + "입니다.";
            return new Feedback("FLOW_THROWN", "bad", text, turn == null ? List.of() : List.of(ReviewAdvisor.label(turn)));
        }
        if (trough <= LOSING && end >= AHEAD && troughAt < n - 1) {
            MoveReview turn = worst(all, troughAt + 1, color.equals("w") ? "b" : "w");
            String text = "불리한 판을 뒤집었습니다. " + ReviewAdvisor.label(all.get(troughAt)) + " 뒤 기대 승률이 " + pct(trough) + "까지 내려갔지만 "
                    + (turn != null ? "상대의 " + ReviewAdvisor.label(turn) + "(" + turn.loss() + "%p 손실) 뒤로 살아나 " : "")
                    + "마지막에는 " + pct(end) + "입니다.";
            return new Feedback("FLOW_COMEBACK", "good", text, turn == null ? List.of() : List.of(ReviewAdvisor.label(turn)));
        }
        if (end >= DOMINATE_END && trough >= DOMINATE_FLOOR) {
            return new Feedback("FLOW_DOMINATED", "good", "처음부터 끝까지 주도한 판입니다. 기대 승률이 " + pct(trough)
                    + " 아래로 내려간 적이 없고 마지막에는 " + pct(end) + "입니다.", List.of());
        }
        if (end <= OUTPLAYED_END && peak <= OUTPLAYED_CEIL) {
            MoveReview first = all.stream().filter(m -> m.color().equals(color) && isError(m)).findFirst().orElse(null);
            return new Feedback("FLOW_OUTPLAYED", "bad", "줄곧 밀린 판입니다 (기대 승률 최고 " + pct(peak) + ", 마지막 " + pct(end) + ")."
                    + (first != null ? " 처음으로 크게 기운 수는 " + ReviewAdvisor.label(first) + "입니다." : ""),
                    first == null ? List.of() : List.of(ReviewAdvisor.label(first)));
        }
        // 주도권이 넘어간 횟수: "앞섬(60% 이상)"과 "밀림(40% 이하)" 사이를 오간 횟수
        int swings = 0, state = 0;
        for (MoveReview m : all) {
            double w = win(m, color);
            int now = w >= AHEAD ? 1 : w <= BEHIND ? -1 : 0;
            if (now != 0 && state != 0 && now != state) swings++;
            if (now != 0) state = now;
        }
        String text = swings == 0
                ? "팽팽한 판입니다. 기대 승률이 " + pct(trough) + "~" + pct(peak) + " 사이에서 움직였고 마지막에는 " + pct(end) + "입니다."
                : "주도권이 " + swings + "번 넘어간 판입니다. 기대 승률 최고 " + pct(peak) + " · 최저 " + pct(trough) + " · 마지막 " + pct(end) + ".";
        return new Feedback(swings == 0 ? "FLOW_EVEN" : "FLOW_SWINGS", "info", text, List.of());
    }

    /** from번째(0부터) 뒤로 color 쪽이 둔 수 중 손실이 가장 큰 수 (부정확 이상만, 없으면 null). */
    private static MoveReview worst(List<MoveReview> all, int from, String color) {
        MoveReview out = null;
        for (int i = from; i < all.size(); i++) {
            MoveReview m = all.get(i);
            if (m.color().equals(color) && m.judgment() != null && (out == null || m.loss() > out.loss())) out = m;
        }
        return out;
    }

    // ---------- 좋았던 수 ----------

    static Feedback goodMoves(List<MoveReview> mine) {
        List<MoveReview> good = mine.stream().filter(m -> m.praise() != null).toList();
        if (good.isEmpty()) return null;
        Map<PraiseCode, Integer> counts = new EnumMap<>(PraiseCode.class);
        for (MoveReview m : good) counts.merge(m.praise().code(), 1, Integer::sum);
        List<String> parts = new ArrayList<>();
        counts.forEach((code, c) -> parts.add(switch (code) {
            case FOUND_MATE -> "메이트 발견";
            case SACRIFICE -> "희생";
            case FOUND_TACTIC -> "전술로 기물 이득";
            case PUNISHED -> "상대 실수 응징";
        } + " " + c));
        return new Feedback("GOOD_MOVES", "good", "좋았던 수 " + good.size() + "개: " + String.join(" · ", parts) + ".",
                good.stream().limit(MAX_EXAMPLES).map(ReviewAdvisor::label).toList());
    }

    static Feedback bestRate(List<MoveReview> mine) {
        long best = mine.stream().filter(m -> m.uci().equals(m.bestUci())).count();
        return new Feedback("BEST_RATE", "info", "둔 " + mine.size() + "수 중 " + best + "수(" + Math.round(100.0 * best / mine.size())
                + "%)가 엔진 최선수와 같았습니다.", List.of());
    }

    // ---------- 단계별 손실 ----------

    static Feedback phases(List<MoveReview> mine) {
        Map<Phase, double[]> sums = new EnumMap<>(Phase.class);   // [손실 합, 수]
        for (MoveReview m : mine) {
            double[] s = sums.computeIfAbsent(m.phase(), p -> new double[2]);
            s[0] += m.loss();
            s[1]++;
        }
        Map<Phase, Double> avg = new LinkedHashMap<>();
        sums.forEach((p, s) -> {
            if (s[1] >= PHASE_MIN_MOVES) avg.put(p, ReviewAdvisor.round1(s[0] / s[1]));
        });
        if (avg.isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        avg.forEach((p, v) -> parts.add(phaseName(p) + " " + v + "%p"));
        String text = "단계별 평균 손실(낮을수록 좋음): " + String.join(" · ", parts) + ".";
        if (avg.size() >= 2) {
            Phase worst = null, bestPhase = null;
            for (Map.Entry<Phase, Double> e : avg.entrySet()) {
                if (worst == null || e.getValue() > avg.get(worst)) worst = e.getKey();
                if (bestPhase == null || e.getValue() < avg.get(bestPhase)) bestPhase = e.getKey();
            }
            if (avg.get(worst) - avg.get(bestPhase) >= PHASE_GAP) {
                text += " " + phaseName(bestPhase) + "이 가장 좋았고 " + phaseName(worst) + "이 가장 약했습니다.";
            }
        }
        return new Feedback("PHASES", "info", text, List.of());
    }

    private static String phaseName(Phase p) {
        return switch (p) {
            case OPENING -> "오프닝";
            case MIDDLEGAME -> "미들게임";
            case ENDGAME -> "엔드게임";
        };
    }

    // ---------- 마무리 ----------

    static Feedback conversion(List<MoveReview> all, List<MoveReview> mine, String color) {
        int from = -1;
        for (int i = 0; i < mine.size(); i++) {
            if (win(mine.get(i), color) >= CONVERT_FROM) {
                from = i;
                break;
            }
        }
        double end = win(all.get(all.size() - 1), color);
        if (from < 0 || end < CONVERT_FROM || mine.size() - from - 1 < PHASE_MIN_MOVES) return null;
        List<MoveReview> slips = mine.subList(from + 1, mine.size()).stream().filter(ReviewOverview::isError).toList();
        String start = ReviewAdvisor.label(mine.get(from)) + "에서 이기는 형세(기대 승률 " + pct(CONVERT_FROM) + " 이상)를 만든 뒤 ";
        int left = mine.size() - from - 1;
        return slips.isEmpty()
                ? new Feedback("CONVERSION", "good", start + "남은 " + left + "수 동안 큰 실수 없이 마무리했습니다.", List.of())
                : new Feedback("CONVERSION", "info", start + "마무리하는 동안 " + slips.size() + "번 흔들렸습니다. 이긴 판일수록 상대의 반격 수를 먼저 확인하세요.",
                slips.stream().limit(MAX_EXAMPLES).map(ReviewAdvisor::label).toList());
    }

    // ---------- 오프닝 원칙 (표준 시작 포지션, 수 표기만으로 판단) ----------

    static List<Feedback> opening(List<MoveReview> all, List<MoveReview> mine, String color) {
        List<Feedback> out = new ArrayList<>();
        // 캐슬링
        MoveReview castle = mine.stream().filter(m -> m.san().startsWith("O-O")).findFirst().orElse(null);
        if (castle != null && castle.moveNumber() <= OPENING_MOVES) {
            out.add(new Feedback("OPENING_CASTLE", "good", castle.moveNumber() + "수에 캐슬링해 킹을 일찍 안전하게 했습니다.", List.of()));
        } else if (castle != null) {
            out.add(new Feedback("OPENING_CASTLE", "info", "캐슬링은 " + castle.moveNumber() + "수에 했습니다. 보통 "
                    + OPENING_MOVES + "수 안에 끝내는 편이 안전합니다.", List.of(ReviewAdvisor.label(castle))));
        } else if (mine.size() >= NO_CASTLE_MIN_MOVES) {
            out.add(new Feedback("OPENING_CASTLE", "bad", "캐슬링을 하지 않았습니다. 킹이 중앙에 남으면 열린 줄로 공격받기 쉽습니다.", List.of()));
        }
        // 전개: 10수까지 제자리에서 한 번도 움직이지 않은(그리고 그 칸에서 잡히지도 않은) 나이트·비숍
        String rank = color.equals("w") ? "1" : "8";
        String[][] homes = {{"b" + rank, "나이트"}, {"g" + rank, "나이트"}, {"c" + rank, "비숍"}, {"f" + rank, "비숍"}};
        int lastPly = mine.get(OPENING_MOVES - 1).ply();
        List<String> idle = new ArrayList<>();
        for (String[] home : homes) {
            boolean gone = all.stream().filter(m -> m.ply() <= lastPly).anyMatch(m -> m.color().equals(color)
                    ? m.uci().startsWith(home[0]) : m.uci().startsWith(home[0], 2));
            if (!gone) idle.add(home[0] + " " + home[1]);
        }
        if (idle.isEmpty()) {
            out.add(new Feedback("OPENING_DEVELOPMENT", "good", OPENING_MOVES + "수까지 나이트·비숍 4개를 모두 전개했습니다.", List.of()));
        } else if (idle.size() >= 2) {
            out.add(new Feedback("OPENING_DEVELOPMENT", "bad", OPENING_MOVES + "수가 지나도록 전개하지 않은 기물이 " + idle.size()
                    + "개입니다 (" + String.join(", ", idle) + "). 같은 기물을 다시 움직이기 전에 남은 기물을 먼저 꺼내세요.", List.of()));
        }
        // 퀸을 일찍 여러 번 움직임
        List<MoveReview> queen = mine.stream().limit(QUEEN_WINDOW).filter(m -> m.san().startsWith("Q")).toList();
        if (queen.size() >= QUEEN_MOVES) {
            out.add(new Feedback("OPENING_QUEEN", "info", "오프닝(" + QUEEN_WINDOW + "수 이내)에서 퀸을 " + queen.size()
                    + "번 움직였습니다. 퀸이 일찍 나오면 쫓기면서 다른 기물의 전개가 늦어지기 쉽습니다.",
                    queen.stream().limit(MAX_EXAMPLES).map(ReviewAdvisor::label).toList()));
        }
        return out;
    }
}
