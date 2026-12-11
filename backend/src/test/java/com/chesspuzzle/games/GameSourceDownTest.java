package com.chesspuzzle.games;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 사이트에 연결할 수 없으면 503 GAME_SOURCE_UNAVAILABLE (닫힌 포트로 확인) */
@SpringBootTest(properties = {"games.lichess-url=http://127.0.0.1:1", "games.connect-timeout-ms=500"})
@AutoConfigureMockMvc
class GameSourceDownTest {
    @Autowired
    MockMvc mvc;

    @Test
    void unreachableSiteIs503() throws Exception {
        mvc.perform(get("/api/games?platform=LICHESS&username=tester"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("GAME_SOURCE_UNAVAILABLE"));
    }
}
