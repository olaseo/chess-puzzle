package com.chesspuzzle.review;

import com.chesspuzzle.review.Curriculum.Metrics;
import com.chesspuzzle.review.Curriculum.Progress;
import com.chesspuzzle.review.Curriculum.Step;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 커리큘럼 판정: 학습(카드)과 실전(지표)을 따로 보고, 오늘 읽을 단계·연습할 단계를 정한다. */
class CurriculumTest {
    /** 실제 20판(Lichess thibault, 2026-12-12)의 지표: 안전 9.6점, 오프닝 3.95, 형세 13.9점, 마무리 7/11, 엔드게임 2.33 */
    static final Metrics REAL = new Metrics(9.6, 3.95, 200, 13.9, 11, 7, 2.33, 193, 735);

    @Test
    void freshStartStudiesStepOneAndDrillsTheFirstWeakStep() {
        Progress p = Curriculum.evaluate(REAL, Map.of());
        assertThat(p.steps()).hasSize(7);
        assertThat(p.studyStep()).isEqualTo(1);
        assertThat(p.weakStep()).isEqualTo(1);
        Step safety = p.steps().get(0);
        assertThat(safety.key()).isEqualTo("SAFETY");
        assertThat(safety.value()).isEqualTo(9.6);
        assertThat(safety.target()).isEqualTo(5.0);
        assertThat(safety.metricMet()).isFalse();
        assertThat(safety.passed()).isFalse();
        // 마무리: 7/11 = 63.6% < 75%
        Step conversion = p.steps().get(5);
        assertThat(conversion.value()).isEqualTo(63.6);
        assertThat(conversion.lowerIsBetter()).isFalse();
        assertThat(conversion.metricMet()).isFalse();
        // 측정할 수 없는 단계
        assertThat(p.steps().get(2).metric()).isNull();
        assertThat(p.steps().get(2).value()).isNull();
    }

    @Test
    void readingAdvancesStudyWhileDrillsStayOnTheWeakStep() {
        // 1·2단계 카드를 다 읽고 3단계는 1장 읽음 → 읽을 단계는 3, 연습은 여전히 지표가 못 미친 1단계
        Progress p = Curriculum.evaluate(REAL, Map.of("1", 3, "2", 3, "3", 1));
        assertThat(p.studyStep()).isEqualTo(3);
        assertThat(p.weakStep()).isEqualTo(1);
        assertThat(p.steps().get(0).learned()).isTrue();
        assertThat(p.steps().get(0).passed()).as("카드는 읽었지만 실전 지표가 못 미침").isFalse();
        assertThat(p.steps().get(2).lessonsDone()).isEqualTo(1);
    }

    @Test
    void stepsPassWhenLearnedAndTheMetricIsMet() {
        Metrics good = new Metrics(3.0, 2.0, 200, 6.0, 10, 9, 1.5, 150, 700);
        Progress p = Curriculum.evaluate(good, Map.of("1", 3, "2", 3, "3", 3, "4", 3, "5", 3, "6", 3, "7", 3));
        assertThat(p.steps()).allMatch(Step::passed);
        assertThat(p.studyStep()).as("다 읽었으면 마지막 단계").isEqualTo(7);
        assertThat(p.weakStep()).as("약한 단계가 없으면 읽는 단계").isEqualTo(7);
        // 측정할 수 없는 3·4단계는 카드만 읽으면 통과
        assertThat(Curriculum.evaluate(REAL, Map.of("3", 3)).steps().get(2).passed()).isTrue();
        // 카드 수는 범위 안으로
        assertThat(Curriculum.evaluate(REAL, Map.of("3", 99)).steps().get(2).lessonsDone()).isEqualTo(3);
    }

    @Test
    void tooFewMovesMeansNoMetricRatherThanAFailure() {
        Metrics small = new Metrics(20.0, 9.0, 10, 30.0, 2, 0, 9.0, 5, 40);
        Progress p = Curriculum.evaluate(small, Map.of());
        assertThat(p.steps()).allMatch(s -> s.value() == null);
        assertThat(p.weakStep()).as("표본이 부족하면 약한 단계를 정하지 않고 읽는 단계를 따름").isEqualTo(1);
    }
}
