package com.chesspuzzle.games;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/games: 가짜 Lichess·Chess.com(JDK HttpServer)을 띄워 실제 HTTP로 불러오는지 확인.
 * 응답 모양은 2026-12-11에 두 사이트에서 받은 것을 줄인 것 (docs/VERIFICATION.md "대국 분석").
 */
@SpringBootTest
@AutoConfigureMockMvc
class GamesControllerTest {
    static final HttpServer fake;
    /** 경로(쿼리 제외) → [상태, 본문]. 없는 경로는 404 */
    static final Map<String, Object[]> replies = new ConcurrentHashMap<>();
    static final List<String> requests = new CopyOnWriteArrayList<>();
    static final List<String> userAgents = new CopyOnWriteArrayList<>();

    static {
        try {
            fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        fake.createContext("/", ex -> {
            requests.add(ex.getRequestURI().toString());
            userAgents.add(String.valueOf(ex.getRequestHeaders().getFirst("User-Agent")));
            Object[] reply = replies.getOrDefault(ex.getRequestURI().getPath(), new Object[]{404, "{\"error\":\"Not found\"}"});
            byte[] out = ((String) reply[1]).getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders((Integer) reply[0], out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        fake.start();
    }

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry r) {
        r.add("games.lichess-url", () -> "http://127.0.0.1:" + fake.getAddress().getPort() + "/li");
        r.add("games.chesscom-url", () -> "http://127.0.0.1:" + fake.getAddress().getPort() + "/cc");
    }

    @AfterAll
    static void stop() {
        fake.stop(0);
    }

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void reset() {
        replies.clear();
        requests.clear();
        userAgents.clear();
    }

    private ResultActions games(String platform, String username, String extra) throws Exception {
        return mvc.perform(get("/api/games?platform=" + platform + "&username=" + username + extra));
    }

    static String lichessGame(String id, String variant, String white, String black, String winner) {
        String w = white == null ? "{\"aiLevel\":3}" : "{\"user\":{\"name\":\"" + white + "\",\"id\":\"x\"},\"rating\":1837}";
        String b = "{\"user\":{\"name\":\"" + black + "\",\"id\":\"y\"},\"rating\":1855}";
        return "{\"id\":\"" + id + "\",\"rated\":true,\"variant\":\"" + variant + "\",\"speed\":\"rapid\",\"perf\":\"rapid\","
                + "\"createdAt\":1796992111159,\"status\":\"resign\",\"players\":{\"white\":" + w + ",\"black\":" + b + "},"
                + (winner == null ? "" : "\"winner\":\"" + winner + "\",")
                + "\"pgn\":\"[Event \\\"x\\\"]\\n\\n1. e4 e5 *\"}";
    }

    @Test
    void lichessGamesNewestFirstStandardOnly() throws Exception {
        replies.put("/li/api/games/user/Tester", new Object[]{200, String.join("\n",
                lichessGame("aaaa1111", "standard", "tester", "other", "black"),
                lichessGame("bbbb2222", "chess960", "tester", "other", "white"),
                lichessGame("cccc3333", "standard", null, "Tester", null),
                lichessGame("dddd4444", "standard", "tester", "other", "white")) + "\n"});
        games("LICHESS", "Tester", "&max=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value("LICHESS"))
                .andExpect(jsonPath("$.games", hasSize(2)))
                .andExpect(jsonPath("$.games[0].id").value("aaaa1111"))
                .andExpect(jsonPath("$.games[0].url").value("https://lichess.org/aaaa1111"))
                .andExpect(jsonPath("$.games[0].result").value("0-1"))
                .andExpect(jsonPath("$.games[0].userColor").value("white"))
                .andExpect(jsonPath("$.games[0].whiteRating").value(1837))
                .andExpect(jsonPath("$.games[0].speed").value("rapid"))
                .andExpect(jsonPath("$.games[0].playedAt").value("2026-12-11T12:28:31.159Z"))
                .andExpect(jsonPath("$.games[0].pgn").value("[Event \"x\"]\n\n1. e4 e5 *"))
                // 변형(chess960)은 건너뛰고, 컴퓨터 상대·무승부도 읽음
                .andExpect(jsonPath("$.games[1].id").value("cccc3333"))
                .andExpect(jsonPath("$.games[1].white").value("Stockfish 레벨 3"))
                .andExpect(jsonPath("$.games[1].whiteRating").doesNotExist())
                .andExpect(jsonPath("$.games[1].result").value("1/2-1/2"))
                .andExpect(jsonPath("$.games[1].userColor").value("black"));
        assertThat(requests).singleElement().asString().contains("pgnInJson=true").contains("max=12");
        // Lichess는 User-Agent가 없으면 404를 준다 → 설정한 값을 보냄
        assertThat(userAgents).containsExactly("chess-puzzle-game-review");
    }

    static String chesscomGame(String id, String rules, String white, String whiteResult, String blackResult) {
        return "{\"url\":\"https://www.chess.com/game/live/" + id + "\",\"pgn\":\"1. d4 d5 *\",\"time_class\":\"blitz\","
                + "\"end_time\":1796959105,\"rules\":\"" + rules + "\","
                + "\"white\":{\"rating\":1500,\"result\":\"" + whiteResult + "\",\"username\":\"" + white + "\"},"
                + "\"black\":{\"rating\":1490,\"result\":\"" + blackResult + "\",\"username\":\"Rival\"}}";
    }

    @Test
    void chesscomReadsNewestMonthThenOlderUntilEnough() throws Exception {
        // 주소는 소문자 아이디, 달 목록은 오래된 순 / 달 안의 대국도 오래된 순
        replies.put("/cc/pub/player/tester/games/archives", new Object[]{200, """
                {"archives":["https://api.chess.com/pub/player/tester/games/2026/10",
                             "https://api.chess.com/pub/player/tester/games/2026/11",
                             "https://api.chess.com/pub/player/tester/games/2026/12"]}"""});
        replies.put("/cc/pub/player/tester/games/2026/12", new Object[]{200, "{\"games\":["
                + chesscomGame("1", "chess", "Tester", "win", "resigned") + ","
                + chesscomGame("2", "chess960", "Tester", "win", "resigned") + ","
                + chesscomGame("3", "chess", "Tester", "stalemate", "stalemate") + "]}"});
        replies.put("/cc/pub/player/tester/games/2026/11", new Object[]{200, "{\"games\":["
                + chesscomGame("4", "chess", "Tester", "timeout", "win") + ","
                + chesscomGame("5", "chess", "Tester", "win", "checkmated") + "]}"});
        games("CHESSCOM", "Tester", "&max=3")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.games", hasSize(3)))
                .andExpect(jsonPath("$.games[0].id").value("3"))
                .andExpect(jsonPath("$.games[0].result").value("1/2-1/2"))
                .andExpect(jsonPath("$.games[1].id").value("1"))
                .andExpect(jsonPath("$.games[1].result").value("1-0"))
                .andExpect(jsonPath("$.games[1].url").value("https://www.chess.com/game/live/1"))
                .andExpect(jsonPath("$.games[1].userColor").value("white"))
                .andExpect(jsonPath("$.games[1].speed").value("blitz"))
                .andExpect(jsonPath("$.games[1].playedAt").value("2026-12-11T03:18:25Z"))
                .andExpect(jsonPath("$.games[2].id").value("5"));
        // 필요한 만큼만 읽음: 10월 달은 요청하지 않음. 달 주소는 응답의 주소가 아니라 설정한 주소로
        assertThat(requests).containsExactly("/cc/pub/player/tester/games/archives",
                "/cc/pub/player/tester/games/2026/12", "/cc/pub/player/tester/games/2026/11");
    }

    @Test
    void unknownUserIs404() throws Exception {
        games("LICHESS", "nobody", "").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("USER_NOT_FOUND"));
        games("CHESSCOM", "nobody", "").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("USER_NOT_FOUND"));
    }

    @Test
    void rateLimitIs503AndServerErrorIs502() throws Exception {
        replies.put("/li/api/games/user/busy", new Object[]{429, "{}"});
        games("LICHESS", "busy", "").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("GAME_SOURCE_UNAVAILABLE"));
        replies.put("/cc/pub/player/broken/games/archives", new Object[]{500, "oops"});
        games("CHESSCOM", "broken", "").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("GAME_SOURCE_ERROR"));
        replies.put("/cc/pub/player/garbled/games/archives", new Object[]{200, "<html>"});
        games("CHESSCOM", "garbled", "").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("GAME_SOURCE_ERROR"));
    }

    @Test
    void badInputIs400WithoutCallingTheSite() throws Exception {
        games("LICHESS", "a/../b", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        games("LICHESS", "x", "").andExpect(status().isBadRequest());
        games("LICHESS", "tester", "&max=0").andExpect(status().isBadRequest());
        games("LICHESS", "tester", "&max=21").andExpect(status().isBadRequest());
        games("OTHER", "tester", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("platform은 [LICHESS, CHESSCOM] 중 하나여야 합니다"));
        mvc.perform(get("/api/games?platform=LICHESS")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("username 값이 필요합니다"));
        assertThat(requests).isEmpty();
    }
}
