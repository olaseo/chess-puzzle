package com.chesspuzzle.profile;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 내 기록 저장: 없으면 {}, 저장한 문서를 그대로 돌려줌, 파일로 남음, 객체가 아니거나 너무 크면 거절 */
@SpringBootTest(properties = "profile.max-bytes=2000")
@AutoConfigureMockMvc
class ProfileControllerTest {
    static final Path DIR = tempDir();

    private static Path tempDir() {
        try {
            return Files.createTempDirectory("profile-test");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void dir(DynamicPropertyRegistry r) {
        r.add("profile.dir", DIR::toString);
    }

    @Autowired
    MockMvc mvc;

    @Test
    void savesAndReturnsTheWholeDocument() throws Exception {
        Files.deleteIfExists(DIR.resolve("profile.json"));
        mvc.perform(get("/api/profile")).andExpect(status().isOk()).andExpect(content().json("{}"));
        String doc = "{\"v\":1,\"username\":\"tester\",\"lessons\":{\"1\":[\"a\",\"b\"]},\"log\":{\"2026-12-13\":{\"lesson\":1}}}";
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content(doc))
                .andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(true));
        mvc.perform(get("/api/profile")).andExpect(status().isOk()).andExpect(content().json(doc, org.springframework.test.json.JsonCompareMode.STRICT));
        assertThat(DIR.resolve("profile.json")).exists();
        // 깨진 파일은 빈 기록으로
        Files.writeString(DIR.resolve("profile.json"), "{\"v\":");
        mvc.perform(get("/api/profile")).andExpect(status().isOk()).andExpect(content().json("{}"));
    }

    @Test
    void rejectsNonObjectsAndOversizedDocuments() throws Exception {
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content("[1,2]"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest());
        String big = "{\"x\":\"" + "a".repeat(2100) + "\"}";
        mvc.perform(put("/api/profile").contentType(MediaType.APPLICATION_JSON).content(big))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.error").value("PROFILE_TOO_LARGE"));
    }
}
