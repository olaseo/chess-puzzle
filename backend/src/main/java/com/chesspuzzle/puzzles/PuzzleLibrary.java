package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Goal;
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
 * 테마 연습 퍼즐 모음. backend 리소스 puzzles/&lt;연습 종류 소문자&gt;.json(experiments/build_theme_puzzles.py가 만듦)을
 * 시작할 때 읽어 메모리에 둔다. 고른 기준은 docs/DECISIONS.md "퍼즐 DB 테마 연습"·"메이트 연습 모드".
 */
@Service
public class PuzzleLibrary {
    /** exclude로 받는 id 최대 개수 (넘는 것은 무시) */
    static final int MAX_EXCLUDE = 50;
    static final String RESOURCE_DIR = "puzzles/";
    /** 메이트 퍼즐 보장 범위 (DECISIONS "메이트 퍼즐 보장 범위") — mateIn 필터·리소스 검사 상한 */
    static final int MAX_MATE_IN = 4;

    private final Map<PracticeKind, List<PracticePuzzle>> byKind;
    private final RandomGenerator random;

    @Autowired
    public PuzzleLibrary(ObjectMapper mapper) {
        this(loadAll(mapper), new Random());
    }

    PuzzleLibrary(Map<PracticeKind, List<PracticePuzzle>> byKind, RandomGenerator random) {
        this.byKind = new EnumMap<>(PracticeKind.class);
        for (PracticeKind k : PracticeKind.values()) this.byKind.put(k, List.copyOf(byKind.getOrDefault(k, List.of())));
        this.random = random;
    }

    public int count(PracticeKind kind) {
        return byKind.get(kind).size();
    }

    /**
     * 연습 종류·레이팅 범위(포함, null이면 제한 없음)·mateIn(null이면 제한 없음, 아니면 목표가 그 수의 메이트인 퍼즐만)에서 무작위 1개.
     * exclude는 범위 안 퍼즐이 남을 때만 적용.
     */
    public PracticePuzzle random(PracticeKind kind, Integer minRating, Integer maxRating, Integer mateIn, Collection<String> exclude) {
        List<PracticePuzzle> inRange = byKind.get(kind).stream()
                .filter(p -> (minRating == null || p.rating() >= minRating) && (maxRating == null || p.rating() <= maxRating))
                .filter(p -> mateIn == null || (p.goal() == Goal.MATE && mateIn.equals(p.mateIn())))
                .toList();
        if (inRange.isEmpty()) {
            throw new PuzzleNotFoundException(kind + " 퍼즐 중 레이팅 " + (minRating == null ? "" : minRating) + "~"
                    + (maxRating == null ? "" : maxRating) + (mateIn == null ? "" : ", " + mateIn + "수 메이트") + " 범위에 맞는 것이 없습니다");
        }
        Set<String> skip = new HashSet<>(exclude.stream().limit(MAX_EXCLUDE).toList());
        List<PracticePuzzle> pool = inRange.stream().filter(p -> !skip.contains(p.id())).toList();
        if (pool.isEmpty()) pool = inRange;
        return pool.get(random.nextInt(pool.size()));
    }

    public PracticePuzzle byId(PracticeKind kind, String id) {
        return byKind.get(kind).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new PuzzleNotFoundException(kind + " 퍼즐에 id " + id + "가 없습니다"));
    }

    // ---------------------------------------------------------------- 리소스 읽기

    /** theme = 연습 종류 이름 (기존 전술 파일과 같은 필드, 메이트 연습은 "MATE") */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PuzzleFile(String theme, String source, List<Entry> puzzles) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Entry(String id, String fen, String moves, int rating, String themes, String gameUrl, Goal goal, Integer mateIn) {
    }

    static String resourcePath(PracticeKind kind) {
        return RESOURCE_DIR + kind.name().toLowerCase(Locale.ROOT) + ".json";
    }

    static Map<PracticeKind, List<PracticePuzzle>> loadAll(ObjectMapper mapper) {
        Map<PracticeKind, List<PracticePuzzle>> out = new EnumMap<>(PracticeKind.class);
        for (PracticeKind k : PracticeKind.values()) {
            ClassPathResource res = new ClassPathResource(resourcePath(k));
            if (!res.exists()) continue;
            try (InputStream in = res.getInputStream()) {
                out.put(k, parse(k, mapper.readValue(in, PuzzleFile.class)));
            } catch (IOException e) {
                throw new IllegalStateException("퍼즐 리소스를 읽을 수 없습니다: " + res.getPath(), e);
            }
        }
        return out;
    }

    /** 리소스 형식 검사: 틀리면 서버 시작 실패 (리소스 생성 버그를 일찍 드러냄). */
    static List<PracticePuzzle> parse(PracticeKind kind, PuzzleFile file) {
        if (!kind.name().equals(file.theme())) {
            throw new IllegalStateException("퍼즐 파일 theme 불일치: " + file.theme() + " ≠ " + kind);
        }
        List<PracticePuzzle> out = new ArrayList<>();
        for (Entry e : file.puzzles()) {
            List<String> moves = Arrays.asList(e.moves().trim().split("\\s+"));
            boolean mateOk = e.goal() == Goal.MATE
                    ? e.mateIn() != null && e.mateIn() == moves.size() / 2
                    : e.goal() == Goal.WIN_MATERIAL && e.mateIn() == null;
            // 메이트 연습은 모두 목표 MATE, 보장 범위(4수) 안
            boolean kindOk = kind != PracticeKind.MATE || (e.goal() == Goal.MATE && e.mateIn() != null && e.mateIn() <= MAX_MATE_IN);
            if (moves.size() < 2 || moves.size() % 2 != 0 || !mateOk || !kindOk || e.id() == null || e.fen() == null) {
                throw new IllegalStateException("퍼즐 형식 오류: " + kind + " " + e.id());
            }
            out.add(new PracticePuzzle(e.id(), kind, kind.theme(), e.fen(), moves.get(0), List.copyOf(moves.subList(1, moves.size())),
                    e.rating(), e.goal(), e.mateIn(), List.of(e.themes().trim().split("\\s+")),
                    "https://lichess.org/training/" + e.id(), e.gameUrl()));
        }
        return out;
    }
}
