package com.chesspuzzle.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /api/recognize 중계: 가짜 인식 서버(JDK HttpServer)를 띄워 실제 HTTP로 넘기는지 확인 */
@SpringBootTest
@AutoConfigureMockMvc
class RecognizeControllerTest {
    static final HttpServer fake;
    static final AtomicInteger replyStatus = new AtomicInteger(200);
    static final AtomicReference<String> replyBody = new AtomicReference<>("");
    static final AtomicReference<String> received = new AtomicReference<>("");

    static {
        try {
            fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        fake.createContext("/recognize", ex -> {
            received.set(ex.getRequestMethod() + " " + ex.getRequestHeaders().getFirst("Content-Type") + "\n"
                    + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
            byte[] out = replyBody.get().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(replyStatus.get(), out.length == 0 ? -1 : out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        fake.start();
    }

    @DynamicPropertySource
    static void recognizerUrl(DynamicPropertyRegistry r) {
        r.add("recognizer.url", () -> "http://127.0.0.1:" + fake.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        fake.stop(0);
    }

    @Autowired
    MockMvc mvc;

    final MockMultipartFile png = new MockMultipartFile("image", "page.png", "image/png",
            "PNGDATA-123".getBytes(StandardCharsets.ISO_8859_1));

    @BeforeEach
    void reset() {
        replyStatus.set(200);
        replyBody.set("");
        received.set("");
    }

    @Test
    void forwardsImageAndOrientationAndReturnsBodyUnchanged() throws Exception {
        String body = """
                {"image":{"width":10,"height":10},"boards":[{"placement":"8/8/8/8/8/8/8/K6k","flipped":false,\
                "board":{"x":0,"y":0,"size":8},"uncertain":["a1"],"warnings":["백 킹 없음"]}]}""";
        replyBody.set(body);
        mvc.perform(multipart("/api/recognize").file(png).param("orientation", "black"))
                .andExpect(status().isOk())
                .andExpect(content().json(body, JsonCompareMode.STRICT))
                .andExpect(jsonPath("$.boards[0].warnings[0]").value("백 킹 없음"));
        String req = received.get();
        assertThat(req).startsWith("POST multipart/form-data");
        assertThat(req).contains("name=\"image\"; filename=\"page.png\"", "Content-Type: image/png", "PNGDATA-123",
                "name=\"orientation\"", "black");
    }

    @Test
    void passesRecognizerErrorsThrough() throws Exception {
        replyStatus.set(422);
        replyBody.set("{\"error\":\"BOARD_NOT_FOUND\",\"message\":\"이미지에서 체스판을 찾지 못했습니다\"}");
        mvc.perform(multipart("/api/recognize").file(png))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("BOARD_NOT_FOUND"));
        assertThat(received.get()).doesNotContain("name=\"orientation\"");   // 안 보냈으면 인식 서버 기본값(auto)
    }

    @Test
    void recognizerInternalErrorIs502() throws Exception {
        replyStatus.set(500);
        replyBody.set("Internal Server Error");
        mvc.perform(multipart("/api/recognize").file(png))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("RECOGNIZER_ERROR"));
    }

    @Test
    void missingImageIs400() throws Exception {
        mvc.perform(multipart("/api/recognize").param("orientation", "auto"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        mvc.perform(post("/api/recognize").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        assertThat(received.get()).isEmpty();
    }

    @Test
    void tooLargeIs413WithoutCallingRecognizer() throws Exception {
        MockMultipartFile big = new MockMultipartFile("image", "big.png", "image/png",
                new byte[(int) RecognizeController.MAX_IMAGE_BYTES + 1]);
        mvc.perform(multipart("/api/recognize").file(big))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.error").value("IMAGE_TOO_LARGE"));
        assertThat(received.get()).isEmpty();
    }
}
