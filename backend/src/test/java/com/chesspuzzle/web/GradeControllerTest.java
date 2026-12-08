package com.chesspuzzle.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GradeControllerTest {
    @Autowired
    MockMvc mvc;

    private org.springframework.test.web.servlet.ResultActions grade(String json) throws Exception {
        return mvc.perform(post("/api/grade").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void invalidFenIs400() throws Exception {
        grade("""
                {"fen": "not a fen", "move": "e2e4"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_FEN"));
    }

    @Test
    void malformedMoveIs400() throws Exception {
        grade("""
                {"fen": "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "move": "Ra8"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ILLEGAL_MOVE"));
    }

    @Test
    void missingFieldIs400() throws Exception {
        grade("""
                {"move": "e2e4"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void illegalMoveIs400() throws Exception {
        assumeTrue(Files.isExecutable(Path.of("/usr/games/stockfish")));
        grade("""
                {"fen": "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "move": "a1h8"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("ILLEGAL_MOVE"));
    }

    @Test
    void gradesMate() throws Exception {
        assumeTrue(Files.isExecutable(Path.of("/usr/games/stockfish")));
        grade("""
                {"fen": "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1", "move": "d1d8", "goal": "MATE", "mateIn": 2}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("CORRECT"))
                .andExpect(jsonPath("$.goal").value("MATE"))
                .andExpect(jsonPath("$.playedEval").value("M1"))
                .andExpect(jsonPath("$.puzzleFinished").value(true));
    }

    @Test
    void movesLeftOutOfRangeIs400() throws Exception {
        for (String v : new String[]{"0", "11"}) {
            grade("""
                    {"fen": "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1", "move": "a1a8", "movesLeft": %s}""".formatted(v))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        }
    }
}
