package com.chesspuzzle.review;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 대국 분석 API. 엔진이 필요한 테스트는 Stockfish가 없으면 건너뜀. */
@SpringBootTest
@AutoConfigureMockMvc
class ReviewControllerTest {
    static final String PATH = System.getenv().getOrDefault("STOCKFISH_PATH", "/usr/games/stockfish");
    /** 1.e4 e5 2.Bc4 Nc6 3.Qh5 Nf6?? 4.Qxf7# */
    static final String SCHOLARS_MATE = """
            {"moves": ["e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7"]}""";

    /** 저장 폴더는 테스트마다 새 임시 폴더 (개발 PC의 저장분이 테스트 결과에 섞이지 않게). */
    static final Path CACHE = tempDir();

    private static Path tempDir() {
        try {
            return Files.createTempDirectory("review-cache-test");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void cacheDir(org.springframework.test.context.DynamicPropertyRegistry r) {
        r.add("review.cache-dir", CACHE::toString);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    private ResultActions start(String body) throws Exception {
        return mvc.perform(post("/api/review").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private JsonNode waitUntilDone(String id) throws Exception {
        for (int i = 0; i < 300; i++) {
            JsonNode st = body(mvc.perform(get("/api/review/" + id)).andExpect(status().isOk()));
            String s = st.path("status").asText();
            if (!s.equals("QUEUED") && !s.equals("RUNNING")) return st;
            Thread.sleep(100);
        }
        throw new AssertionError("분석이 30초 안에 끝나지 않음");
    }

    @Test
    void emptyOrMalformedRequestIs400() throws Exception {
        start("{\"moves\": []}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        start("{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        start("{\"moves\": [\"e4\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ILLEGAL_MOVE"));
        start("{\"fen\": \"not a fen\", \"moves\": [\"e2e4\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_FEN"));
    }

    @Test
    void tooManyMovesIs400() throws Exception {
        List<String> moves = new ArrayList<>();
        for (int i = 0; i <= ReviewRequest.MAX_PLIES; i++) moves.add("\"e2e4\"");
        start("{\"moves\": [" + String.join(",", moves) + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void unknownIdIs404() throws Exception {
        mvc.perform(get("/api/review/nope")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("REVIEW_NOT_FOUND"));
        mvc.perform(delete("/api/review/nope")).andExpect(status().isNotFound());
    }

    @Test
    void summaryNeedsFinishedReviews() throws Exception {
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON).content("{\"items\": []}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"id\": \"x\", \"color\": \"white\"}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"id\": \"nope\", \"color\": \"w\"}]}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("REVIEW_NOT_FOUND"));
    }

    @Test
    void illegalMoveIs400AndSaysWhichMove() throws Exception {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        start("{\"moves\": [\"e2e4\", \"e7e5\", \"e1e3\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ILLEGAL_MOVE"))
                .andExpect(jsonPath("$.message").value("3번째 수가 불법 수입니다: e1e3"));
    }

    @Test
    void reviewsWholeGameAndExplainsTheBlunder() throws Exception {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        JsonNode started = body(start(SCHOLARS_MATE).andExpect(status().isAccepted()));
        // 포지션 8개 중 마지막(메이트)은 분석하지 않음
        assertThat(started.path("total").asInt()).isEqualTo(7);
        String id = started.path("id").asText();
        assertThat(started.path("quick").asBoolean()).isFalse();
        // 같은 대국을 다시 요청하면 같은 작업
        assertThat(body(start(SCHOLARS_MATE).andExpect(status().isAccepted())).path("id").asText()).isEqualTo(id);
        // 빠른 분석은 다른 작업 (노드 한도가 다름)
        JsonNode quick = body(start(SCHOLARS_MATE.replace("]}", "], \"quick\": true}")).andExpect(status().isAccepted()));
        assertThat(quick.path("id").asText()).isNotEqualTo(id);
        assertThat(quick.path("quick").asBoolean()).isTrue();
        JsonNode quickDone = waitUntilDone(quick.path("id").asText());
        assertThat(quickDone.path("status").asText()).isEqualTo("DONE");
        assertThat(quickDone.path("result").path("moves").get(5).path("judgment").asText()).isEqualTo("BLUNDER");

        JsonNode st = waitUntilDone(id);
        assertThat(st.path("status").asText()).as(st.toString()).isEqualTo("DONE");
        assertThat(st.path("done").asInt()).isEqualTo(7);
        JsonNode moves = st.path("result").path("moves");
        assertThat(moves).hasSize(7);

        JsonNode nf6 = moves.get(5);
        assertThat(nf6.path("san").asText()).isEqualTo("Nf6");
        assertThat(nf6.path("moveNumber").asInt()).isEqualTo(3);
        assertThat(nf6.path("color").asText()).isEqualTo("b");
        assertThat(nf6.path("judgment").asText()).isEqualTo("BLUNDER");
        assertThat(nf6.path("eval").asText()).isEqualTo("M1");
        assertThat(nf6.path("winWhite").asDouble()).isEqualTo(100.0);
        assertThat(nf6.path("phase").asText()).isEqualTo("OPENING");
        assertThat(nf6.path("refutation").get(0).asText()).isEqualTo("Qxf7#");
        assertThat(nf6.path("bestSan").asText()).isEqualTo(nf6.path("bestLine").get(0).asText());
        assertThat(nf6.path("reasons")).hasSize(1);
        assertThat(nf6.path("reasons").get(0).path("code").asText()).isEqualTo("ALLOWED_MATE");
        assertThat(nf6.path("reasons").get(0).path("text").asText()).isEqualTo("이 수 뒤에 상대가 Qxf7#부터 1수 안에 메이트시킬 수 있습니다.");

        JsonNode mate = moves.get(6);
        assertThat(mate.path("san").asText()).isEqualTo("Qxf7#");
        assertThat(mate.path("judgment").isNull()).isTrue();
        assertThat(mate.path("loss").asDouble()).isZero();
        // 좋은 수: 메이트를 찾음 / 실수에는 praise 없음
        assertThat(mate.path("praise").path("code").asText()).isEqualTo("FOUND_MATE");
        assertThat(mate.path("praise").path("text").asText()).isEqualTo("메이트를 찾았습니다.");
        assertThat(nf6.path("praise").isNull()).isTrue();
        // 판 전체 총평
        JsonNode white = st.path("result").path("white").path("overview");
        assertThat(white.findValuesAsText("key")).contains("FLOW_DOMINATED", "GOOD_MOVES", "BEST_RATE");
        assertThat(st.path("result").path("black").path("overview").findValuesAsText("key")).contains("FLOW_OUTPLAYED");

        // 여러 대국 요약: 같은 분석을 흑·백으로 두 번 묶음
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"id\": \"" + id + "\", \"color\": \"b\"}, {\"id\": \"" + id + "\", \"color\": \"w\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.games").value(2))
                .andExpect(jsonPath("$.moves").value(7))
                .andExpect(jsonPath("$.blunders").value(1))
                .andExpect(jsonPath("$.advice[0].key").value("ALLOWED_MATE"))
                .andExpect(jsonPath("$.advice[0].examples[0].game").value(0))
                .andExpect(jsonPath("$.advice[0].examples[0].ply").value(6))
                .andExpect(jsonPath("$.advice[0].examples[0].label").value("3… Nf6"))
                .andExpect(jsonPath("$.perGame[1].color").value("w"))
                .andExpect(jsonPath("$.perGame[1].blunders").value(0))
                // 대시보드: 감점 1순위는 메이트 허용, 커리큘럼 7단계 (수가 7개뿐이라 지표는 표본 부족)
                .andExpect(jsonPath("$.dashboard.deductions[0].key").value("ALLOWED_MATE"))
                .andExpect(jsonPath("$.dashboard.deductions[0].label").value("메이트 허용"))
                .andExpect(jsonPath("$.dashboard.games[0].flowKey").value("FLOW_OUTPLAYED"))
                .andExpect(jsonPath("$.dashboard.positions.ANY[0].ply").value(6))
                .andExpect(jsonPath("$.dashboard.curriculum.steps.length()").value(7))
                .andExpect(jsonPath("$.dashboard.curriculum.studyStep").value(1));
        // 결과·읽은 카드 수를 함께 보내면 마무리 통계와 커리큘럼에 반영
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"id\": \"" + id + "\", \"color\": \"w\", \"outcome\": \"W\"}], \"lessonsDone\": {\"1\": 3}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dashboard.conversion.reached").value(1))
                .andExpect(jsonPath("$.dashboard.conversion.won").value(1))
                .andExpect(jsonPath("$.dashboard.games[0].outcome").value("W"))
                .andExpect(jsonPath("$.dashboard.curriculum.studyStep").value(2));
        mvc.perform(post("/api/review/summary").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [{\"id\": \"" + id + "\", \"color\": \"w\", \"outcome\": \"X\"}]}"))
                .andExpect(status().isBadRequest());

        JsonNode black = st.path("result").path("black");
        assertThat(black.path("moves").asInt()).isEqualTo(3);
        assertThat(black.path("blunders").asInt()).isEqualTo(1);
        assertThat(black.path("advice").get(0).path("key").asText()).isEqualTo("ALLOWED_MATE");
        assertThat(black.path("advice").get(0).path("practice").asText()).isEqualTo("MATE");
        assertThat(black.path("advice").get(0).path("examples").get(0).asText()).isEqualTo("3… Nf6");
    }

    @Test
    void startsFromGivenPositionWithBlackToMove() throws Exception {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        // 흑 차례 22수째에서 시작: 수 번호·색이 FEN을 따름
        JsonNode started = body(start("""
                {"fen": "6k1/5ppp/8/8/8/8/5PPP/3R2K1 b - - 0 22", "moves": ["h7h6", "d1d8"]}""")
                .andExpect(status().isAccepted()));
        JsonNode st = waitUntilDone(started.path("id").asText());
        assertThat(st.path("status").asText()).as(st.toString()).isEqualTo("DONE");
        JsonNode moves = st.path("result").path("moves");
        assertThat(moves.get(0).path("moveNumber").asInt()).isEqualTo(22);
        assertThat(moves.get(0).path("color").asText()).isEqualTo("b");
        assertThat(moves.get(1).path("moveNumber").asInt()).isEqualTo(23);
        assertThat(moves.get(1).path("san").asText()).isEqualTo("Rd8+");
    }
}
