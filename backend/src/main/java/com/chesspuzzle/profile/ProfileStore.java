package com.chesspuzzle.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 내 기록 저장소: JSON 문서 하나(profile.json). 혼자 쓰는 앱이라 사용자 구분·로그인이 없다 — 문서 구조는 화면(dashboard.js)이 정한다.
 * 서버는 "JSON 객체인가"와 크기만 확인한다. 이유: docs/DECISIONS.md "대시보드 · 커리큘럼".
 */
@Component
public class ProfileStore {
    private static final Logger log = LoggerFactory.getLogger(ProfileStore.class);
    private final Path file;
    private final ObjectMapper json;
    private final int maxBytes;

    public ProfileStore(ProfileProperties props, ObjectMapper json) {
        this.file = props.dir() == null || props.dir().isBlank() ? null : Path.of(props.dir()).resolve("profile.json");
        this.json = json;
        this.maxBytes = props.maxBytes();
    }

    public int maxBytes() {
        return maxBytes;
    }

    /** 저장된 문서 (없거나 읽을 수 없으면 빈 객체). */
    public synchronized JsonNode load() {
        if (file == null || !Files.isRegularFile(file)) return json.createObjectNode();
        try {
            JsonNode node = json.readTree(file.toFile());
            return node != null && node.isObject() ? node : json.createObjectNode();
        } catch (IOException e) {
            log.warn("내 기록을 읽지 못했습니다 (빈 기록으로 시작): {}", e.toString());
            return json.createObjectNode();
        }
    }

    /** 문서 전체를 바꿔 저장한다. 저장 폴더가 없으면(설정 비움) false. */
    public synchronized boolean save(JsonNode doc) throws IOException {
        if (file == null) return false;
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), "saving", ".tmp");
        json.writeValue(tmp.toFile(), doc);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);   // 쓰다 만 파일이 남지 않게
        return true;
    }
}
