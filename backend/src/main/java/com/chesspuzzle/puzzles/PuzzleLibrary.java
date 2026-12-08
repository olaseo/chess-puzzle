package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Goal;
import com.chesspuzzle.grading.Theme;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * 테마 연습 퍼즐 모음. backend 리소스 puzzles/&lt;theme 소문자&gt;.json(experiments/build_theme_puzzles.py가 만듦)을
 * 시작할 때 읽어 메모리에 둔다. 고른 기준은 docs/DECISIONS.md "퍼즐 DB 테마 연습".
 */
@Service
public class PuzzleLibrary {
    /** exclude로 받는 id 최대 개수 (넘는 것은 무시) */
    static final int MAX_EXCLUDE = 50;
    static final String RESOURCE_DIR = "puzzles/";

    private final Map<Theme, List<PracticePuzzle>> byTheme;
    private final RandomGenerator random;

    @Autowired
    public PuzzleLibrary(ObjectMapper mapper) {
        this(loadAll(mapper), new Random());
    }

    PuzzleLibrary(Map<Theme, List<PracticePuzzle>> byTheme, RandomGenerator random) {
        this.byTheme = new EnumMap<>(Theme.class);
        for (Theme t : Theme.values()) this.byTheme.put(t, List.copyOf(byTheme.getOrDefault(t, List.of())));
        this.random = random;
    }

    public int count(Theme theme) {
        return byTheme.get(theme).size();
    }

    /** theme·레이팅 범위(포함, null이면 제한 없음)에서 무작위 1개. exclude는 범위 안 퍼즐이 남을 때만 적용. */
    public PracticePuzzle random(Theme theme, Integer minRating, Integer maxRating, Collection<String> exclude) {
        List<PracticePuzzle> inRange = byTheme.get(theme).stream()
                .filter(p -> (minRating == null || p.rating() >= minRating) && (maxRating == null || p.rating() <= maxRating))
                .toList();
        if (inRange.isEmpty()) {
            throw new PuzzleNotFoundException(theme + " 퍼즐 중 레이팅 " + (minRating == null ? "" : minRating) + "~"
                    + (maxRating == null ? "" : maxRating) + " 범위에 맞는 것이 없습니다");
        }
        Set<String> skip = new HashSet<>(exclude.stream().limit(MAX_EXCLUDE).toList());
        List<PracticePuzzle> pool = inRange.stream().filter(p -> !skip.contains(p.id())).toList();
        if (pool.isEmpty()) pool = inRange;
        return pool.get(random.nextInt(pool.size()));
    }

    public PracticePuzzle byId(Theme theme, String id) {
        return byTheme.get(theme).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new PuzzleNotFoundException(theme + " 퍼즐에 id " + id + "가 없습니다"));
    }

    // ---------------------------------------------------------------- 리소스 읽기

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PuzzleFile(String theme, String source, List<Entry> puzzles) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Entry(String id, String fen, String moves, int rating, String themes, String gameUrl, Goal goal, Integer mateIn) {
    }

    static Map<Theme, List<PracticePuzzle>> loadAll(ObjectMapper mapper) {
        Map<Theme, List<PracticePuzzle>> out = new EnumMap<>(Theme.class);
        for (Theme t : Theme.values()) {
            ClassPathResource res = new ClassPathResource(RESOURCE_DIR + t.name().toLowerCase(Locale.ROOT) + ".json");
            if (!res.exists()) continue;
            try (InputStream in = res.getInputStream()) {
                out.put(t, parse(t, mapper.readValue(in, PuzzleFile.class)));
            } catch (IOException e) {
                throw new IllegalStateException("퍼즐 리소스를 읽을 수 없습니다: " + res.getPath(), e);
            }
        }
        return out;
    }

    /** 리소스 형식 검사: 틀리면 서버 시작 실패 (리소스 생성 버그를 일찍 드러냄). */
    static List<PracticePuzzle> parse(Theme theme, PuzzleFile file) {
        if (!theme.name().equals(file.theme())) {
            throw new IllegalStateException("퍼즐 파일 theme 불일치: " + file.theme() + " ≠ " + theme);
        }
        List<PracticePuzzle> out = new ArrayList<>();
        for (Entry e : file.puzzles()) {
            List<String> moves = Arrays.asList(e.moves().trim().split("\\s+"));
            boolean mateOk = e.goal() == Goal.MATE
                    ? e.mateIn() != null && e.mateIn() == moves.size() / 2
                    : e.goal() == Goal.WIN_MATERIAL && e.mateIn() == null;
            if (moves.size() < 2 || moves.size() % 2 != 0 || !mateOk || e.id() == null || e.fen() == null) {
                throw new IllegalStateException("퍼즐 형식 오류: " + theme + " " + e.id());
            }
            out.add(new PracticePuzzle(e.id(), theme, e.fen(), moves.get(0), List.copyOf(moves.subList(1, moves.size())),
                    e.rating(), e.goal(), e.mateIn(), List.of(e.themes().trim().split("\\s+")),
                    "https://lichess.org/training/" + e.id(), e.gameUrl()));
        }
        return out;
    }
}
