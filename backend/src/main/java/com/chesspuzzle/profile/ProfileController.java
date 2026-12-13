package com.chesspuzzle.profile;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/** GET /api/profile (저장된 내 기록, 없으면 {}) · PUT /api/profile (전체 교체) — 형식은 docs/API.md */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    private final ProfileStore store;

    public ProfileController(ProfileStore store) {
        this.store = store;
    }

    @GetMapping
    public JsonNode get() {
        return store.load();
    }

    @PutMapping
    public ResponseEntity<?> put(@RequestBody JsonNode doc) throws IOException {
        if (doc == null || !doc.isObject()) {
            return ResponseEntity.badRequest().body(Map.of("error", "BAD_REQUEST", "message", "내 기록은 JSON 객체여야 합니다"));
        }
        if (doc.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > store.maxBytes()) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(Map.of("error", "PROFILE_TOO_LARGE", "message", "내 기록이 너무 큽니다 (최대 " + store.maxBytes() / 1024 + "KB)"));
        }
        boolean saved = store.save(doc);
        return ResponseEntity.ok(Map.of("saved", saved));
    }
}
