package com.chesspuzzle.review;

import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * 엔진 분석 결과(포지션마다 평가·수순)를 파일로 저장해, 같은 대국을 다시 분석하지 않게 한다.
 * 판정·충고가 아니라 엔진 출력만 저장한다 → 판정 규칙을 고쳐도 저장분을 그대로 쓰고 새 규칙이 바로 적용된다.
 * 키: 시작 FEN + 수 전체 + 노드 한도 + 해시 크기 + VERSION. 파일 하나가 대국 하나 (약 10~20KB).
 * 저장·읽기 실패는 분석을 막지 않는다 (경고만 남기고 엔진으로 분석).
 */
public class ReviewCache {
    private static final Logger log = LoggerFactory.getLogger(ReviewCache.class);
    /**
     * 저장 형식·분석 방식 버전. 올리면 예전 저장분은 쓰지 않는다.
     * Stockfish 버전을 바꾸거나(같은 노드 한도라도 결과가 달라짐) 분석 명령(MultiPV 등)을 바꾸면 함께 올린다.
     */
    static final int VERSION = 1;

    /** 포지션 하나: 차례인 쪽 기준 평가(cp 또는 mate), 수순, 엔진 최선수. */
    public record Entry(Integer cp, Integer mate, List<String> pv, String best) {
    }

    /** 파일 내용. analyses[i]: i번째 수를 두기 전 포지션 (둘 수가 없는 포지션은 null). */
    public record Stored(int version, String fen, List<String> moves, long nodes, int hashMb, List<Entry> analyses,
                         Map<String, Entry> probes) {
    }

    /** 읽은 분석. probes: 위협 확인용 분석 (키는 ReviewService가 정함 — 예전 저장분에는 없어 비어 있을 수 있음). */
    public record Saved(Analysis[] analyses, Map<String, Analysis> probes) {
    }

    private final Path dir;
    private final ObjectMapper json;
    private final int maxFiles;

    /** dir이 null이면 아무것도 저장하지 않는다. */
    public ReviewCache(Path dir, ObjectMapper json, int maxFiles) {
        this.dir = dir;
        this.json = json;
        this.maxFiles = maxFiles;
    }

    public static ReviewCache of(String dir, ObjectMapper json, int maxFiles) {
        return new ReviewCache(dir == null || dir.isBlank() ? null : Path.of(dir), json, maxFiles);
    }

    private Path file(String fen, List<String> moves, long nodes, int hashMb) {
        try {
            String key = VERSION + "|" + nodes + "|" + hashMb + "|" + fen + "|" + String.join(" ", moves);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return dir.resolve(HexFormat.of().formatHex(hash) + ".json");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 저장된 분석 (없거나 내용이 맞지 않으면 null). analyses 길이는 moves.size() + 1. */
    public Saved load(String fen, List<String> moves, long nodes, int hashMb) {
        if (dir == null) return null;
        Path f = file(fen, moves, nodes, hashMb);
        if (!Files.isRegularFile(f)) return null;
        try {
            Stored s = json.readValue(f.toFile(), Stored.class);
            if (s.version() != VERSION || s.nodes() != nodes || s.hashMb() != hashMb || !fen.equals(s.fen())
                    || !moves.equals(s.moves()) || s.analyses() == null || s.analyses().size() != moves.size() + 1) {
                return null;
            }
            Analysis[] out = new Analysis[moves.size() + 1];
            for (int i = 0; i < out.length; i++) {
                out[i] = analysis(s.analyses().get(i));
            }
            Map<String, Analysis> probes = new HashMap<>();
            if (s.probes() != null) s.probes().forEach((k, e) -> probes.put(k, analysis(e)));
            return new Saved(out, probes);
        } catch (IOException | RuntimeException e) {
            log.warn("저장된 대국 분석을 읽지 못해 다시 분석합니다: {} ({})", f.getFileName(), e.toString());
            return null;
        }
    }

    private static Analysis analysis(Entry e) {
        if (e == null) return null;
        Score score = e.mate() != null ? Score.mateIn(e.mate()) : Score.centipawns(e.cp());
        return new Analysis(List.of(new PvLine(1, score, List.copyOf(e.pv()))), e.best());
    }

    private static Entry entry(Analysis a) {
        return a == null || a.best() == null ? null
                : new Entry(a.best().score().cp(), a.best().score().mate(), a.best().moves(), a.bestMove());
    }

    public void save(String fen, List<String> moves, long nodes, int hashMb, Analysis[] analyses, Map<String, Analysis> probes) {
        if (dir == null) return;
        try {
            Files.createDirectories(dir);
            List<Entry> entries = new ArrayList<>();
            for (Analysis a : analyses) {
                entries.add(entry(a));
            }
            Map<String, Entry> stored = new TreeMap<>();
            probes.forEach((k, a) -> stored.put(k, entry(a)));
            Path f = file(fen, moves, nodes, hashMb);
            Path tmp = Files.createTempFile(dir, "saving", ".tmp");
            json.writeValue(tmp.toFile(), new Stored(VERSION, fen, moves, nodes, hashMb, entries, stored));
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);   // 쓰다 만 파일이 남지 않게
            prune();
        } catch (IOException | RuntimeException e) {
            log.warn("대국 분석을 저장하지 못했습니다 (분석 결과에는 영향 없음): {}", e.toString());
        }
    }

    /** 파일이 maxFiles를 넘으면 오래된 것부터 지워 90%로 줄인다. */
    private void prune() throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.getFileName().toString().endsWith(".json")).toList();
        }
        if (files.size() <= maxFiles) return;
        List<Path> byAge = new ArrayList<>(files);
        byAge.sort(Comparator.comparingLong(p -> p.toFile().lastModified()));
        int remove = files.size() - (int) (maxFiles * 0.9);
        for (int i = 0; i < remove; i++) Files.deleteIfExists(byAge.get(i));
    }
}
