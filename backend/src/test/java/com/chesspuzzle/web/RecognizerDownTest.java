package com.chesspuzzle.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.ServerSocket;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 인식 서버가 꺼져 있으면 503 RECOGNIZER_UNAVAILABLE */
@SpringBootTest(properties = "recognizer.url=http://127.0.0.1:${test.closed-port}")
@AutoConfigureMockMvc
class RecognizerDownTest {
    static {
        try (ServerSocket s = new ServerSocket(0)) {   // 잠깐 열었다 닫은 포트 = 아무도 듣지 않는 포트
            System.setProperty("test.closed-port", String.valueOf(s.getLocalPort()));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired
    MockMvc mvc;

    @Test
    void recognizerDownIs503() throws Exception {
        mvc.perform(multipart("/api/recognize").file(new MockMultipartFile("image", "x.png", "image/png", new byte[]{1})))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("RECOGNIZER_UNAVAILABLE"));
    }
}
