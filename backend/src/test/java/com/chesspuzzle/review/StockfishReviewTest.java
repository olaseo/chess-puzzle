package com.chesspuzzle.review;

import com.chesspuzzle.engine.EnginePool;
import com.chesspuzzle.engine.EngineProperties;
import com.chesspuzzle.grading.TacticDetector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 실제 Stockfish로 대국 분석. 같은 대국은 실행마다(엔진 1개든 2개든) 같은 결과여야 한다.
 * Stockfish가 없으면 건너뜀.
 */
class StockfishReviewTest {
    static final String PATH = System.getenv().getOrDefault("STOCKFISH_PATH", "/usr/games/stockfish");
    /** 이탈리안 게임 함정: 1.e4 e5 2.Nf3 Nc6 3.Bc4 Nd4 4.Nxe5 Qg5 5.Nxf7 Qxg2 6.Rf1 Qxe4+ 7.Be2 Nf3# */
    static final List<String> BLACKBURNE_SHILLING = List.of("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "c6d4", "f3e5",
            "d8g5", "e5f7", "g5g2", "h1f1", "g2e4", "c4e2", "d4f3");

    @BeforeAll
    static void needsEngine() {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
    }

    private static ReviewResult review(int engines) throws InterruptedException {
        EnginePool pool = new EnginePool(new EngineProperties(PATH, engines, 5000, 1000, 5, 16, 500_000));
        ReviewService service = new ReviewService(pool, new ReviewProperties(engines, 4, 30), new TacticDetector());
        try {
            ReviewStatus st = service.start(new ReviewRequest(null, BLACKBURNE_SHILLING));
            for (int i = 0; i < 600 && !st.status().equals("DONE") && !st.status().equals("FAILED"); i++) {
                Thread.sleep(100);
                st = service.status(st.id());
            }
            assertThat(st.status()).as(String.valueOf(st.message())).isEqualTo("DONE");
            return st.result();
        } finally {
            service.shutdown();
            pool.shutdown();
        }
    }

    @Test
    void sameGameGivesSameResultWithOneOrTwoEngines() throws InterruptedException {
        ReviewResult one = review(1);
        ReviewResult two = review(2);
        assertThat(two).isEqualTo(one);

        // 함정에 걸린 백에게 실수·블런더가 있고, 판정된 수에는 이유·최선 수순이 붙는다
        assertThat(one.moves()).hasSize(14);
        assertThat(one.moves()).filteredOn(m -> m.judgment() != null).isNotEmpty().allSatisfy(m -> {
            assertThat(m.reasons()).isNotEmpty();
            assertThat(m.bestLine()).isNotEmpty();
            assertThat(m.bestSan()).isEqualTo(m.bestLine().get(0));
        });
        // 메이트로 끝난 대국의 마지막 수는 실수 없음
        assertThat(one.moves().get(13).san()).isEqualTo("Nf3#");
        assertThat(one.moves().get(13).judgment()).isNull();
        assertThat(one.white().blunders() + one.white().mistakes()).isGreaterThanOrEqualTo(1);
    }
}
