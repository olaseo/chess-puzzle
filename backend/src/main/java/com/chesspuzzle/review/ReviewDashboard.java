package com.chesspuzzle.review;

import com.chesspuzzle.review.ReviewResult.MoveReview;
import com.chesspuzzle.review.ReviewSummary.Ref;
import com.chesspuzzle.review.ReviewSummary.Side;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 여러 대국을 묶은 "내 기록" 대시보드 숫자 (규칙 기반, 엔진 호출 없음).
 * - 점수 = 100 − 수마다 잃은 기대 승률 평균(%p) × SCORE_SCALE
 * - 감점 내역: 잃은 기대 승률을 원인별로 합산 — 수마다 원인은 하나(첫 이유)만 세므로 합계가 정확히 맞는다
 * - 단계별 손실, 마무리(이기는 형세를 만든 판의 결과), 훈련할 포지션 목록, 커리큘럼 판정(Curriculum)
 * 기준 값과 근거: docs/DECISIONS.md "대시보드 · 커리큘럼".
 */
public final class ReviewDashboard {
    /** 점수 눈금: 수마다 평균 1%p를 잃으면 10점 감점. 보기 좋게 정한 값 (평균 손실 10%p 이상이면 0점). */
    public static final double SCORE_SCALE = 10.0;
    /** 내 수 뒤 기대 승률이 이 이상이면 "이기는 형세를 만든 판" (ReviewOverview.CONVERT_FROM과 같은 값). */
    static final double CONVERTED = ReviewOverview.CONVERT_FROM;
    /** 이기는 형세에서 흔들린 수로 보는 기준: 두기 전(최선수 기준) 기대 승률 (ReviewJudge.WINNING_PERCENT와 같은 값). */
    static final double WINNING = ReviewJudge.WINNING_PERCENT;
    static final int MAX_EXAMPLES = 6;
    /** 훈련 영역마다 보내는 포지션 수 (손실이 큰 순). */
    static final int MAX_POSITIONS = 12;

    private ReviewDashboard() {
    }

    /** 감점 원인 하나. points: 깎인 점수, count: 해당 수 개수, examples: 손실이 큰 순. */
    public record Deduction(String key, String label, double points, int count, List<Ref> examples) {
    }

    public record PhaseStat(Phase phase, double avgLoss, int moves) {
    }

    /** 이기는 형세를 만든 판 수와 그 결과 (unknown: 결과를 받지 못한 판). slips: 못 이긴 판마다 가장 크게 흔들린 수. */
    public record Conversion(int reached, int won, int drawn, int lost, int unknown, List<Ref> slips) {
    }

    /** 대국 하나의 내 쪽 기록. flowKey·flowText: 판의 흐름 총평 (ReviewOverview). outcome: "W"·"D"·"L"·null. */
    public record Game(int game, double score, int goodMoves, String flowKey, String flowText, String outcome) {
    }

    /**
     * score: 0~100. totalPoints: 감점 합계 (= 100 − score, 0점 아래로 내려가지 않는 한).
     * positions: 훈련 영역(SAFETY·OPENING·POSITION·WINNING·ENDGAME·ANY) → 내가 실수한 수 (그 수 직전 포지션을 다시 푼다).
     */
    public record Report(double score, double avgLoss, double totalPoints, List<Deduction> deductions, List<PhaseStat> phases,
                         Conversion conversion, List<Game> games, Map<String, List<Ref>> positions, Curriculum.Progress curriculum) {
    }

    private record Mine(MoveReview move, int game) {
    }

    private static final Map<ReasonCode, String> GROUP = new EnumMap<>(ReasonCode.class);
    private static final Map<String, String> LABEL = new LinkedHashMap<>();

    static {
        LABEL.put("HANGING", "기물을 그냥 내줌");
        LABEL.put("ALLOWED_TACTIC", "상대 전술 허용");
        LABEL.put("ALLOWED_MATE", "메이트 허용");
        LABEL.put("EXCHANGE", "교환 계산 실수");
        LABEL.put("MISSED_MATE", "메이트 놓침");
        LABEL.put("MISSED_TACTIC", "전술 기회 놓침");
        LABEL.put("MISSED_MATERIAL", "기물 얻을 기회 놓침");
        LABEL.put("WINNING", "이기는 형세에서 흔들림");
        LABEL.put("POSITION", "형세 판단");
        LABEL.put("STALEMATE", "스테일메이트");
        LABEL.put("SMALL", "자잘한 손실");
        for (ReasonCode c : ReasonCode.values()) {
            GROUP.put(c, switch (c) {
                case MOVED_INTO_CAPTURE, LEFT_HANGING -> "HANGING";
                case LOST_MATERIAL -> "EXCHANGE";
                case WINNING_AVOIDED_TRADE, WINNING_GREED, WINNING_CHECK, WINNING_COUNTERPLAY, WINNING_ENDGAME, WINNING_SLIP -> "WINNING";
                // 형세 실수의 세부 이유는 대시보드에서 모두 "형세 판단" (커리큘럼 5단계 지표의 뜻을 바꾸지 않는다)
                case POSITION_KING_ACTIVITY, POSITION_KING_SQUARE, POSITION_PASSER_PUSH, POSITION_PASSER_STOP, POSITION_CHECK,
                        POSITION_RECAPTURE -> "POSITION";
                default -> c.name();
            });
        }
    }

    /** 수의 감점 원인: 판정된 수는 첫 이유의 묶음, 판정 없는 수는 SMALL(자잘한 손실). */
    static String cause(MoveReview m) {
        return m.judgment() == null || m.reasons().isEmpty() ? "SMALL" : GROUP.get(m.reasons().get(0).code());
    }

    private static double win(MoveReview m) {
        return m.color().equals("w") ? m.winWhite() : 100.0 - m.winWhite();
    }

    public static Report build(List<Side> sides, Map<String, Integer> lessonsDone) {
        List<Mine> all = new ArrayList<>();
        List<Game> games = new ArrayList<>();
        int reached = 0, won = 0, drawn = 0, lost = 0, unknown = 0;
        List<Ref> slips = new ArrayList<>();
        for (int g = 0; g < sides.size(); g++) {
            Side side = sides.get(g);
            List<MoveReview> mine = side.result().moves().stream().filter(m -> m.color().equals(side.color())).toList();
            for (MoveReview m : mine) all.add(new Mine(m, g));
            double loss = mine.stream().mapToDouble(MoveReview::loss).sum();
            ReviewResult.SideSummary summary = side.color().equals("w") ? side.result().white() : side.result().black();
            ReviewResult.Feedback flow = summary == null ? null
                    : summary.overview().stream().filter(f -> f.key().startsWith("FLOW")).findFirst().orElse(null);
            games.add(new Game(g, score(mine.isEmpty() ? 0.0 : loss / mine.size()),
                    (int) mine.stream().filter(m -> m.praise() != null).count(),
                    flow == null ? null : flow.key(), flow == null ? null : flow.text(), side.outcome()));

            // 마무리: 내 수 뒤 기대 승률이 CONVERTED 이상이 된 적이 있는 판
            MoveReview first = mine.stream().filter(m -> win(m) >= CONVERTED).findFirst().orElse(null);
            if (first == null) continue;
            reached++;
            if (side.outcome() == null) unknown++;
            else if (side.outcome().equals("W")) won++;
            else if (side.outcome().equals("D")) drawn++;
            else lost++;
            if (!"W".equals(side.outcome())) {
                final int game = g;
                // 이기는 형세에서(두기 전 WINNING 이상) 가장 크게 잃은 수 — 거기서 마무리 연습을 한다
                mine.stream().filter(m -> m.judgment() != null && win(m) + m.loss() >= WINNING)
                        .max(Comparator.comparingDouble(MoveReview::loss))
                        .ifPresent(m -> slips.add(new Ref(game, m.ply(), ReviewAdvisor.label(m))));
            }
        }
        int n = all.size();
        double total = all.stream().mapToDouble(x -> x.move().loss()).sum();
        double avg = n == 0 ? 0.0 : total / n;

        // 감점 내역
        Map<String, List<Mine>> byCause = new LinkedHashMap<>();
        for (Mine x : all) byCause.computeIfAbsent(cause(x.move()), k -> new ArrayList<>()).add(x);
        List<Deduction> deductions = new ArrayList<>();
        byCause.forEach((key, list) -> {
            double loss = list.stream().mapToDouble(x -> x.move().loss()).sum();
            deductions.add(new Deduction(key, LABEL.getOrDefault(key, key), round1(SCORE_SCALE * loss / n), list.size(),
                    key.equals("SMALL") ? List.of() : refs(list, MAX_EXAMPLES)));
        });
        deductions.sort(Comparator.comparingDouble(Deduction::points).reversed());

        // 단계별
        List<PhaseStat> phases = new ArrayList<>();
        for (Phase p : Phase.values()) {
            List<Mine> in = all.stream().filter(x -> x.move().phase() == p).toList();
            if (!in.isEmpty()) phases.add(new PhaseStat(p, round2(in.stream().mapToDouble(x -> x.move().loss()).sum() / in.size()), in.size()));
        }

        // 훈련할 포지션: 실수·블런더만 (부정확한 수는 정답 폭이 좁아 연습으로 맞지 않음)
        List<Mine> errors = all.stream().filter(x -> x.move().judgment() == Judgment.MISTAKE || x.move().judgment() == Judgment.BLUNDER).toList();
        Map<String, List<Ref>> positions = new LinkedHashMap<>();
        positions.put("SAFETY", refs(errors.stream().filter(x -> List.of("HANGING", "ALLOWED_TACTIC", "ALLOWED_MATE", "EXCHANGE").contains(cause(x.move()))).toList(), MAX_POSITIONS));
        positions.put("OPENING", refs(errors.stream().filter(x -> x.move().phase() == Phase.OPENING).toList(), MAX_POSITIONS));
        positions.put("POSITION", refs(errors.stream().filter(x -> cause(x.move()).equals("POSITION")).toList(), MAX_POSITIONS));
        positions.put("WINNING", refs(errors.stream().filter(x -> win(x.move()) + x.move().loss() >= WINNING).toList(), MAX_POSITIONS));
        positions.put("ENDGAME", refs(errors.stream().filter(x -> x.move().phase() == Phase.ENDGAME).toList(), MAX_POSITIONS));
        positions.put("ANY", refs(errors, MAX_POSITIONS));

        Conversion conversion = new Conversion(reached, won, drawn, lost, unknown, List.copyOf(slips));
        Curriculum.Metrics metrics = new Curriculum.Metrics(
                points(deductions, "HANGING") + points(deductions, "ALLOWED_TACTIC") + points(deductions, "ALLOWED_MATE"),
                phaseLoss(phases, Phase.OPENING), phaseMoves(phases, Phase.OPENING),
                points(deductions, "POSITION"),
                reached - unknown, won,
                phaseLoss(phases, Phase.ENDGAME), phaseMoves(phases, Phase.ENDGAME), n);
        return new Report(score(avg), round2(avg), round1(SCORE_SCALE * avg), List.copyOf(deductions), List.copyOf(phases),
                conversion, List.copyOf(games), positions, Curriculum.evaluate(metrics, lessonsDone == null ? Map.of() : lessonsDone));
    }

    static double score(double avgLoss) {
        return round1(Math.max(0.0, 100.0 - SCORE_SCALE * avgLoss));
    }

    private static List<Ref> refs(List<Mine> list, int max) {
        return list.stream().sorted(Comparator.comparingDouble((Mine x) -> x.move().loss()).reversed()).limit(max)
                .map(x -> new Ref(x.game(), x.move().ply(), ReviewAdvisor.label(x.move()))).toList();
    }

    private static double points(List<Deduction> deductions, String key) {
        return deductions.stream().filter(d -> d.key().equals(key)).mapToDouble(Deduction::points).sum();
    }

    private static double phaseLoss(List<PhaseStat> phases, Phase p) {
        return phases.stream().filter(s -> s.phase() == p).mapToDouble(PhaseStat::avgLoss).findFirst().orElse(0.0);
    }

    private static int phaseMoves(List<PhaseStat> phases, Phase p) {
        return phases.stream().filter(s -> s.phase() == p).mapToInt(PhaseStat::moves).findFirst().orElse(0);
    }

    static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
