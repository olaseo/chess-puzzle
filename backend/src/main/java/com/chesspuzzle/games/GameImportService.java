package com.chesspuzzle.games;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 아이디로 최근 대국을 불러온다 (표준 체스만, 최신 순).
 * - Lichess: GET {lichess}/api/games/user/{id}?max=N&pgnInJson=true (NDJSON)
 * - Chess.com: GET {chesscom}/pub/player/{id}/games/archives → 최근 달부터 GET .../games/YYYY/MM
 * 근거와 확인한 응답 형식: docs/DECISIONS.md "대국 분석", docs/VERIFICATION.md 같은 이름
 */
@Service
public class GameImportService {
    /** 두 사이트 아이디에 쓰이는 글자만 허용 — 주소에 그대로 넣으므로 다른 글자는 받지 않는다. */
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_-]{2,30}");
    /** Chess.com: 최근 달에 대국이 모자라면 이전 달을 더 읽는다. 읽는 달 수 상한. */
    static final int MAX_ARCHIVE_MONTHS = 3;
    /** Lichess: 변형 대국을 걸러 내고도 N개가 남도록 넉넉히 요청한다. */
    static final int LICHESS_EXTRA = 10;

    private final RestClient rest;
    private final GameImportProperties props;
    private final ObjectMapper json;

    public GameImportService(RestClient.Builder builder, GameImportProperties props, ObjectMapper json) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.connectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(props.readTimeoutMs()));
        this.rest = builder.requestFactory(factory).defaultHeader("User-Agent", props.userAgent()).build();
        this.props = props;
        this.json = json;
    }

    public GameListResponse recentGames(GameSource platform, String username, Integer max) {
        String user = username == null ? "" : username.trim();
        if (!USERNAME.matcher(user).matches()) {
            throw new GameSourceException(GameSourceException.Kind.BAD_REQUEST,
                    "아이디는 영문·숫자·_·- 2~30자여야 합니다");
        }
        int limit = max == null ? Math.min(10, props.maxGames()) : max;
        if (limit < 1 || limit > props.maxGames()) {
            throw new GameSourceException(GameSourceException.Kind.BAD_REQUEST,
                    "max는 1~" + props.maxGames() + " 사이여야 합니다");
        }
        List<ImportedGame> games = platform == GameSource.LICHESS ? lichess(user, limit) : chesscom(user, limit);
        return new GameListResponse(platform, user, games);
    }

    // ---------- Lichess ----------

    private List<ImportedGame> lichess(String user, int limit) {
        String body = get(props.lichessUrl() + "/api/games/user/" + user + "?max=" + (limit + LICHESS_EXTRA)
                + "&pgnInJson=true", "application/x-ndjson", "Lichess", user);
        List<ImportedGame> out = new ArrayList<>();
        for (String line : body.split("\n")) {
            if (line.isBlank()) continue;
            JsonNode g = parse(line, "Lichess");
            if (!"standard".equals(g.path("variant").asText())) continue;
            String pgn = g.path("pgn").asText("");
            if (pgn.isBlank()) continue;
            JsonNode white = g.path("players").path("white"), black = g.path("players").path("black");
            String whiteName = lichessName(white), blackName = lichessName(black);
            String winner = g.path("winner").asText("");
            String status = g.path("status").asText("");
            String result = winner.equals("white") ? "1-0" : winner.equals("black") ? "0-1"
                    : status.equals("started") || status.equals("created") ? "*" : "1/2-1/2";
            String id = g.path("id").asText();
            out.add(new ImportedGame(id, "https://lichess.org/" + id, whiteName, blackName,
                    rating(white), rating(black), result, g.path("speed").asText(null),
                    Instant.ofEpochMilli(g.path("createdAt").asLong()).toString(),
                    userColor(user, whiteName, blackName), pgn));
            if (out.size() == limit) break;
        }
        return out;
    }

    /** 계정이 없는 상대: 컴퓨터(aiLevel) 또는 익명. */
    private static String lichessName(JsonNode player) {
        if (player.path("user").hasNonNull("name")) return player.path("user").path("name").asText();
        if (player.hasNonNull("aiLevel")) return "Stockfish 레벨 " + player.path("aiLevel").asInt();
        return "익명";
    }

    // ---------- Chess.com ----------

    private List<ImportedGame> chesscom(String user, int limit) {
        String base = props.chesscomUrl() + "/pub/player/" + user.toLowerCase() + "/games/";
        JsonNode archives = parse(get(base + "archives", "application/json", "Chess.com", user), "Chess.com")
                .path("archives");
        List<ImportedGame> out = new ArrayList<>();
        int months = 0;
        for (int i = archives.size() - 1; i >= 0 && out.size() < limit && months < MAX_ARCHIVE_MONTHS; i--, months++) {
            // 응답의 주소를 그대로 따라가지 않고 끝의 YYYY/MM만 쓴다 (설정한 주소 밖으로 요청하지 않게)
            String[] parts = archives.get(i).asText("").split("/");
            if (parts.length < 2) continue;
            String year = parts[parts.length - 2], month = parts[parts.length - 1];
            if (!year.matches("\\d{4}") || !month.matches("\\d{2}")) continue;
            JsonNode games = parse(get(base + year + "/" + month, "application/json", "Chess.com", user), "Chess.com")
                    .path("games");
            for (int k = games.size() - 1; k >= 0 && out.size() < limit; k--) {   // 달 안에서는 오래된 순 → 뒤에서부터
                JsonNode g = games.get(k);
                if (!"chess".equals(g.path("rules").asText())) continue;
                String pgn = g.path("pgn").asText("");
                if (pgn.isBlank()) continue;
                JsonNode white = g.path("white"), black = g.path("black");
                String whiteName = white.path("username").asText("?"), blackName = black.path("username").asText("?");
                String url = g.path("url").asText("");
                out.add(new ImportedGame(url.substring(url.lastIndexOf('/') + 1), url, whiteName, blackName,
                        rating(white), rating(black), chesscomResult(white, black), g.path("time_class").asText(null),
                        Instant.ofEpochSecond(g.path("end_time").asLong()).toString(),
                        userColor(user, whiteName, blackName), pgn));
            }
        }
        return out;
    }

    private static String chesscomResult(JsonNode white, JsonNode black) {
        if ("win".equals(white.path("result").asText())) return "1-0";
        if ("win".equals(black.path("result").asText())) return "0-1";
        return "1/2-1/2";
    }

    // ---------- 공통 ----------

    private static Integer rating(JsonNode player) {
        return player.hasNonNull("rating") ? player.path("rating").asInt() : null;
    }

    private static String userColor(String user, String white, String black) {
        return user.equalsIgnoreCase(white) ? "white" : user.equalsIgnoreCase(black) ? "black" : null;
    }

    private String get(String url, String accept, String site, String user) {
        try {
            return rest.get().uri(url).header("Accept", accept).exchange((req, res) -> {
                int status = res.getStatusCode().value();
                if (status == 404) {
                    throw new GameSourceException(GameSourceException.Kind.USER_NOT_FOUND,
                            site + "에서 아이디 \"" + user + "\"를 찾을 수 없습니다");
                }
                if (status == 429) {
                    throw new GameSourceException(GameSourceException.Kind.RATE_LIMITED,
                            site + "가 요청이 너무 많다고 답했습니다. 1분쯤 뒤에 다시 시도하세요");
                }
                if (status != 200) {
                    throw new GameSourceException(GameSourceException.Kind.UPSTREAM_ERROR,
                            site + " 응답 오류 (HTTP " + status + ")");
                }
                return new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
            });
        } catch (ResourceAccessException e) {
            throw new GameSourceException(GameSourceException.Kind.UNAVAILABLE,
                    site + "에 연결할 수 없거나 응답이 너무 늦습니다", e);
        }
    }

    private JsonNode parse(String text, String site) {
        try {
            return json.readTree(text);
        } catch (JsonProcessingException e) {
            throw new GameSourceException(GameSourceException.Kind.UPSTREAM_ERROR, site + " 응답을 해석할 수 없습니다", e);
        }
    }
}
