package com.chesspuzzle.review;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 전략 학습 7단계의 진행 판정 (규칙 기반). 개념 카드의 글은 화면(frontend/curriculum.js)에 있고, 여기서는 통과 기준만 본다.
 * 한 단계는 두 가지로 본다: 학습(개념 카드를 모두 읽음) + 실전(최근 대국의 지표가 목표를 넘음 — 측정할 수 있는 단계만).
 * - studyStep: 아직 읽을 카드가 남은 첫 단계 (모두 읽었으면 마지막 단계) → "오늘 10분"의 개념 카드
 * - weakStep: 실전 지표가 목표에 못 미친 첫 단계 (없으면 studyStep) → "오늘 10분"의 연습
 * 단계 구성·목표 값은 이 앱의 설계다 (근거·출처: docs/DECISIONS.md "대시보드 · 커리큘럼").
 */
public final class Curriculum {
    /** 단계마다 개념 카드 수 (frontend/curriculum.js와 같아야 한다). */
    public static final int LESSONS_PER_STEP = 3;
    /** 실전 목표: 안전(기물 내줌 + 상대 전술 허용 + 메이트 허용 감점), 오프닝 평균 손실, 형세 판단 감점, 마무리 승률, 엔드게임 평균 손실. */
    static final double SAFETY_MAX_POINTS = 5.0;
    static final double OPENING_MAX_LOSS = 2.5;
    static final double POSITION_MAX_POINTS = 8.0;
    static final double CONVERSION_MIN_RATE = 75.0;
    static final double ENDGAME_MAX_LOSS = 2.0;
    /** 표본이 이보다 적으면 지표를 내지 않는다 (value null → 실전 미달로 보지 않고 "표본 부족"). */
    static final int MIN_MOVES = 100, MIN_PHASE_MOVES = 30, MIN_CONVERSION_GAMES = 3;

    private Curriculum() {
    }

    /** ReviewDashboard가 계산해 넘기는 지표. conversionGames: 이기는 형세를 만든 판(결과를 아는 판만). */
    public record Metrics(double safetyPoints, double openingLoss, int openingMoves, double positionPoints,
                          int conversionGames, int conversionWon, double endgameLoss, int endgameMoves, int moves) {
    }

    /**
     * 단계 하나. metric: 지표 이름 (측정 못 하는 단계는 null). value: 현재 값 (표본 부족·측정 불가면 null).
     * lowerIsBetter: 목표 방향. metricMet: 지표가 목표를 넘었는가 (value가 null이면 false).
     * learned: 카드를 모두 읽음. passed: learned 이고 (측정 가능하면) metricMet.
     */
    public record Step(int step, String key, String title, String metric, Double value, Double target, String unit,
                       boolean lowerIsBetter, boolean metricMet, int lessonsDone, int lessons, boolean learned, boolean passed) {
    }

    public record Progress(int studyStep, int weakStep, List<Step> steps) {
    }

    public static Progress evaluate(Metrics m, Map<String, Integer> lessonsDone) {
        boolean enough = m.moves() >= MIN_MOVES;
        List<Step> steps = new ArrayList<>();
        steps.add(step(1, "SAFETY", "안전 — 상대의 위협부터", "기물·전술로 내준 감점", enough ? m.safetyPoints() : null,
                SAFETY_MAX_POINTS, "점", true, lessonsDone));
        steps.add(step(2, "ACTIVITY", "기물 활동 — 전개와 나쁜 기물", "오프닝 평균 손실",
                m.openingMoves() >= MIN_PHASE_MOVES ? m.openingLoss() : null, OPENING_MAX_LOSS, "%p", true, lessonsDone));
        steps.add(step(3, "STRUCTURE", "폰 구조와 약한 칸", null, null, null, null, true, lessonsDone));
        steps.add(step(4, "PIECES", "줄과 마이너 피스", null, null, null, null, true, lessonsDone));
        steps.add(step(5, "PLANNING", "계획 세우기", "형세 판단 감점", enough ? m.positionPoints() : null,
                POSITION_MAX_POINTS, "점", true, lessonsDone));
        steps.add(step(6, "CONVERSION", "우세 전환 — 이긴 판 마무리", "이기는 형세를 만든 판의 승률",
                m.conversionGames() >= MIN_CONVERSION_GAMES ? ReviewDashboard.round1(100.0 * m.conversionWon() / m.conversionGames()) : null,
                CONVERSION_MIN_RATE, "%", false, lessonsDone));
        steps.add(step(7, "ENDGAME", "엔드게임 전략", "엔드게임 평균 손실",
                m.endgameMoves() >= MIN_PHASE_MOVES ? m.endgameLoss() : null, ENDGAME_MAX_LOSS, "%p", true, lessonsDone));

        int study = steps.stream().filter(s -> !s.learned()).mapToInt(Step::step).findFirst().orElse(steps.size());
        // 실전에서 약한 단계: 지표가 있는데 목표에 못 미친 첫 단계. 표본 부족·측정 불가 단계는 건너뛴다
        int weak = steps.stream().filter(s -> s.value() != null && !s.metricMet()).mapToInt(Step::step).findFirst().orElse(study);
        return new Progress(study, weak, List.copyOf(steps));
    }

    private static Step step(int n, String key, String title, String metric, Double value, Double target, String unit,
                             boolean lowerIsBetter, Map<String, Integer> lessonsDone) {
        int done = Math.max(0, Math.min(LESSONS_PER_STEP, lessonsDone.getOrDefault(String.valueOf(n), 0)));
        boolean learned = done >= LESSONS_PER_STEP;
        boolean met = value != null && (lowerIsBetter ? value <= target : value >= target);
        boolean measurable = metric != null;
        return new Step(n, key, title, metric, value == null ? null : ReviewDashboard.round2(value), target, unit, lowerIsBetter,
                met, done, LESSONS_PER_STEP, learned, learned && (!measurable || met));
    }
}
