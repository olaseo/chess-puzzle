package com.chesspuzzle.engine;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 엔진 테스트 기대값(StockfishGradingTest 등)은 이 버전 기준으로 맞춘 것.
 * 버전을 바꾸면 클라우드 환경 setup script, backend/Dockerfile, 이 상수를 함께 바꾼다 (docs/DECISIONS.md "Stockfish 버전 고정").
 */
class EngineVersionTest {
    static final String EXPECTED = "Stockfish 19";
    static final String PATH = System.getenv().getOrDefault("STOCKFISH_PATH", "/usr/games/stockfish");

    @Test
    void engineIsPinnedVersion() throws Exception {
        assumeTrue(Files.isExecutable(Path.of(PATH)), "Stockfish 없음: " + PATH);
        Process p = new ProcessBuilder(PATH).redirectErrorStream(true).start();
        try (Writer w = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.US_ASCII);
             BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.US_ASCII))) {
            w.write("uci\n");
            w.flush();
            String name = null;
            for (String line; (line = r.readLine()) != null && !line.equals("uciok"); ) {
                if (line.startsWith("id name ")) name = line.substring("id name ".length());
            }
            w.write("quit\n");
            w.flush();
            // "Stockfish 19" 뒤에 공백·끝만 허용 (Stockfish 190 같은 오인 방지). 개발 빌드는 "Stockfish dev-..."라 실패한다
            assertThat(name).as("엔진 id name").matches(java.util.regex.Pattern.quote(EXPECTED) + "( .*)?");
        } finally {
            if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroyForcibly();
        }
    }
}
