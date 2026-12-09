package com.chesspuzzle.puzzles;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PuzzleControllerTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper mapper;

    private JsonNode getJson(String url) throws Exception {
        String body = mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body);
    }

    @Test
    void randomInRange() throws Exception {
        for (int i = 0; i < 10; i++) {
            JsonNode p = getJson("/api/puzzles/random?theme=PIN&minRating=1200&maxRating=1599");
            assertEquals("PIN", p.get("theme").asText());
            int r = p.get("rating").asInt();
            assertTrue(r >= 1200 && r <= 1599, "rating " + r);
            assertTrue(p.get("opponentFirstMove").asText().matches("[a-h][1-8][a-h][1-8][qrbn]?"));
            assertTrue(p.get("solution").size() % 2 == 1, "내 수로 시작·끝");
            assertTrue(p.get("puzzleUrl").asText().endsWith("/" + p.get("id").asText()));
            assertTrue(p.get("lichessThemes").toString().contains("pin"));
        }
    }

    @Test
    void tacticPuzzleKindEqualsTheme() throws Exception {
        JsonNode p = getJson("/api/puzzles/random?theme=FORK");
        assertEquals("FORK", p.get("kind").asText());
        assertEquals("FORK", p.get("theme").asText());
    }

    @Test
    void matePuzzleHasNoThemeAndFiltersMateIn() throws Exception {
        for (int n = 1; n <= 4; n++) {
            for (int i = 0; i < 5; i++) {
                JsonNode p = getJson("/api/puzzles/random?theme=MATE&minRating=1600&maxRating=1999&mateIn=" + n);
                assertEquals("MATE", p.get("kind").asText());
                assertTrue(p.get("theme").isNull(), "메이트 연습은 채점 theme 없음");
                assertEquals("MATE", p.get("goal").asText());
                assertEquals(n, p.get("mateIn").asInt());
                assertEquals(2 * n - 1, p.get("solution").size());
                int r = p.get("rating").asInt();
                assertTrue(r >= 1600 && r <= 1999, "rating " + r);
            }
        }
        JsonNode p = getJson("/api/puzzles/random?theme=MATE");
        assertEquals(p, getJson("/api/puzzles/" + p.get("id").asText() + "?theme=MATE"));
    }

    @Test
    void byIdReturnsSamePuzzle() throws Exception {
        JsonNode p = getJson("/api/puzzles/random?theme=FORK");
        JsonNode q = getJson("/api/puzzles/" + p.get("id").asText() + "?theme=FORK");
        assertEquals(p, q);
    }

    @Test
    void excludeAvoidsPuzzle() throws Exception {
        JsonNode p = getJson("/api/puzzles/random?theme=SKEWER&minRating=2000");
        for (int i = 0; i < 10; i++) {
            assertNotEquals(p.get("id"), getJson("/api/puzzles/random?theme=SKEWER&minRating=2000&exclude=" + p.get("id").asText()).get("id"));
        }
    }

    @Test
    void badQueriesAre400() throws Exception {
        for (String url : new String[]{"/api/puzzles/random", "/api/puzzles/random?theme=MATE_IN_2", "/api/puzzles/random?theme=fork",
                "/api/puzzles/random?theme=FORK&minRating=abc", "/api/puzzles/random?theme=FORK&minRating=1600&maxRating=1200",
                "/api/puzzles/random?theme=MATE&mateIn=0", "/api/puzzles/random?theme=MATE&mateIn=5", "/api/puzzles/random?theme=MATE&mateIn=x",
                "/api/puzzles/abcde"}) {
            mvc.perform(get(url)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        }
        mvc.perform(get("/api/puzzles/random?theme=fork")).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("MATE")));
    }

    @Test
    void noPuzzleIs404() throws Exception {
        for (String url : new String[]{"/api/puzzles/random?theme=FORK&minRating=4001", "/api/puzzles/zzzzz?theme=FORK"}) {
            mvc.perform(get(url)).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("PUZZLE_NOT_FOUND"));
        }
    }
}
