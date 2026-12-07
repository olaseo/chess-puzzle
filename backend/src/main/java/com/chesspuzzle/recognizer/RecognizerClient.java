package com.chesspuzzle.recognizer;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 브라우저의 POST /api/recognize 를 인식 서버의 POST /recognize 로 그대로 넘긴다.
 * 인식 서버의 200·4xx 응답(JSON)은 상태 코드와 본문을 바꾸지 않고 돌려준다 — 형식은 docs/API.md.
 * 이유: docs/DECISIONS.md "브라우저 → 인식 서버: Spring 중계"
 */
@Component
public class RecognizerClient {
    private final RestClient rest;

    public RecognizerClient(RestClient.Builder builder, RecognizerProperties props) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.connectTimeoutMs()))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(props.readTimeoutMs()));
        this.rest = builder.baseUrl(props.url()).requestFactory(factory).build();
    }

    public ResponseEntity<byte[]> recognize(byte[] image, String filename, String contentType, String orientation) {
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(contentType != null ? MediaType.parseMediaType(contentType)
                : MediaType.APPLICATION_OCTET_STREAM);
        String name = filename == null || filename.isBlank() ? "image" : filename;
        ByteArrayResource file = new ByteArrayResource(image) {
            @Override
            public String getFilename() {
                return name;
            }
        };
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("image", new HttpEntity<>(file, fileHeaders));
        if (orientation != null) {
            parts.add("orientation", orientation);
        }
        try {
            ResponseEntity<byte[]> res = rest.post().uri("/recognize")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .exchange((req, r) -> ResponseEntity.status(r.getStatusCode())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(r.getBody().readAllBytes()));
            if (res.getStatusCode().is5xxServerError()) {
                throw new RecognizerUnavailableException(
                        "인식 서버 내부 오류 (HTTP " + res.getStatusCode().value() + ")", true, null);
            }
            return res;
        } catch (ResourceAccessException e) {
            throw new RecognizerUnavailableException("인식 서버에 연결할 수 없거나 응답이 너무 늦습니다", false, e);
        }
    }
}
