package com.chesspuzzle.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** frontend/ 가 Gradle processResources로 static/에 복사되어 서빙되는지 확인 */
@SpringBootTest
@AutoConfigureMockMvc
class StaticFrontendTest {
    @Autowired
    MockMvc mvc;

    @Test
    void rootForwardsToIndex() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
    }

    @Test
    void indexAndModulesAreServed() throws Exception {
        mvc.perform(get("/index.html")).andExpect(status().isOk())
                .andExpect(content().string(containsString("app.js")));
        mvc.perform(get("/app.js")).andExpect(status().isOk());
        mvc.perform(get("/vendor/chess.js/chess.js")).andExpect(status().isOk());
        mvc.perform(get("/vendor/cm-chessboard/assets/pieces/standard.svg")).andExpect(status().isOk());
    }
}
