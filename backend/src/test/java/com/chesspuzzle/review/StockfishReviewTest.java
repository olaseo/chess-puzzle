package com.chesspuzzle.review;

import com.chesspuzzle.engine.EngineProperties;
import com.chesspuzzle.grading.TacticDetector;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    private static ReviewStatus run(int engines, String cacheDir, boolean quick) throws InterruptedException {
        return run(engines, cacheDir, quick, BLACKBURNE_SHILLING);
    }

    private static ReviewStatus run(int engines, String cacheDir, boolean quick, List<String> moves) throws InterruptedException {
        EngineProperties engine = new EngineProperties(PATH, 1, 5000, 1000, 5, 16, 500_000);
        ReviewService service = new ReviewService(engine, new ReviewProperties(engines, 4, 30, 5000, 100_000, cacheDir, 100),
                new TacticDetector(), new ObjectMapper());
        try {
            ReviewStatus st = service.start(new ReviewRequest(null, moves, quick));
            for (int i = 0; i < 600 && !st.status().equals("DONE") && !st.status().equals("FAILED"); i++) {
                Thread.sleep(100);
                st = service.status(st.id());
            }
            assertThat(st.status()).as(String.valueOf(st.message())).isEqualTo("DONE");
            return st;
        } finally {
            service.shutdown();
        }
    }

    private static ReviewResult review(int engines) throws InterruptedException {
        return run(engines, null, false).result();
    }

    /** 1.e4 c5 2.c3 Nc6 3.d4 cxd4 4.cxd4 d6?! 5.d5 — 폰이 나이트를 위협한다. 위협은 엔진이 확인하고 판에서 볼 수순으로 준다. */
    @Test
    void quietThreatIsExplainedWithALineToPlay(@TempDir Path dir) throws Exception {
        List<String> moves = List.of("e2e4", "c7c5", "c2c3", "b8c6", "d2d4", "c5d4", "c3d4", "d7d6", "d4d5");
        ReviewStatus first = run(2, dir.toString(), false, moves);
        ReviewResult.MoveReview d6 = first.result().moves().get(7);
        assertThat(d6.judgment()).isNotNull();
        ReviewResult.Reason threat = d6.reasons().get(0);
        assertThat(threat.code()).isEqualTo(ReasonCode.POSITION_THREAT_ALLOWED);
        assertThat(threat.demo().fen()).startsWith("r1bqkbnr/pp2pppp/2np4/3P4/4P3/8/PP3PPP/RNBQKBNR w");
        assertThat(threat.demo().line().get(0)).isEqualTo("dxc6");
        assertThat(threat.text()).contains("d5").contains("dxc6").contains("나이트");
        // 위협 확인 분석도 저장되어, 다시 볼 때 같은 이유
        ReviewStatus again = run(2, dir.toString(), false, moves);
        assertThat(again.cached()).isTrue();
        assertThat(again.result()).isEqualTo(first.result());
    }

    @Test
    void savedAnalysisIsReusedAndGivesTheSameResult(@TempDir Path dir) throws Exception {
        ReviewStatus first = run(2, dir.toString(), false);
        assertThat(first.cached()).isFalse();
        try (var files = Files.list(dir)) {
            assertThat(files.filter(p -> p.toString().endsWith(".json"))).hasSize(1);
        }
        // 새 서비스(= 서버를 다시 켠 것): 저장분을 읽어 엔진 분석 없이 같은 결과
        long t0 = System.currentTimeMillis();
        ReviewStatus second = run(2, dir.toString(), false);
        long took = System.currentTimeMillis() - t0;
        assertThat(second.cached()).isTrue();
        assertThat(second.done()).isEqualTo(second.total());
        assertThat(second.result()).isEqualTo(first.result());
        assertThat(took).as("저장분을 쓰면 엔진 분석을 기다리지 않음").isLessThan(3000);

        // 빠른 분석은 노드 한도가 달라 따로 저장되고(파일 2개), 보통 분석 저장분을 쓰지 않는다
        ReviewStatus quick = run(2, dir.toString(), true);
        assertThat(quick.quick()).isTrue();
        assertThat(quick.cached()).isFalse();
        assertThat(quick.result().moves()).hasSize(14);
        try (var files = Files.list(dir)) {
            assertThat(files.filter(p -> p.toString().endsWith(".json"))).hasSize(2);
        }
        assertThat(run(2, dir.toString(), true).cached()).isTrue();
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
