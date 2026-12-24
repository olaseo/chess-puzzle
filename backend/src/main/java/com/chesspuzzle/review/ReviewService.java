package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.San;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.EnginePool;
import com.chesspuzzle.engine.EngineProperties;
import com.chesspuzzle.engine.EngineUnavailableException;
import com.chesspuzzle.engine.UciEngine;
import com.chesspuzzle.grading.InvalidMoveException;
import com.chesspuzzle.grading.TacticDetector;
import com.chesspuzzle.review.ReviewJudge.Assessment;
import com.chesspuzzle.review.ReviewResult.MoveReview;
import com.chesspuzzle.review.ReviewResult.Reason;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * 대국 전체 분석. 수가 많아 수십 초 걸리므로 작업으로 돌리고 진행률을 조회하게 한다 (POST → id, GET으로 상태).
 * - 시작할 때: 모든 수가 합법인지 Stockfish(go perft 1)로 확인 → 불법 수면 바로 400
 * - 작업: 포지션마다 채점과 같은 노드 한도로 분석 (빠른 분석은 review.quick-nodes). 포지션마다 엔진 상태를 지우므로 같은 대국은 같은 결과
 * - 엔진 분석 결과는 파일로 저장(ReviewCache) → 같은 대국을 다시 요청하면 엔진을 돌리지 않는다
 * - 한 번에 한 대국만 분석하고(나머지는 대기), 같은 대국을 다시 요청하면 같은 작업을 돌려준다
 * 근거: docs/DECISIONS.md "대국 분석"
 */
@Service
public class ReviewService {
    private static final Logger log = LoggerFactory.getLogger(ReviewService.class);
    static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    /** 풀이 모두 쓰이는 중일 때(채점 요청과 겹침) 포지션 하나를 다시 시도하는 횟수. */
    static final int ENGINE_RETRIES = 5;
    /** 실수 설명에 보여 주는 수순 길이 (반수). */
    static final int LINE_PLIES = 6;
    /** 위협 확인(한 수 쉰 포지션) 분석의 노드 한도. 한두 수 안의 위협만 보면 되므로 작게 (docs/DECISIONS.md "왜 나쁜 수인지"). */
    static final long THREAT_NODES = 100_000;

    private final EnginePool pool;
    private final ReviewProperties props;
    private final ReviewJudge judge;
    private final ReviewCache cache;
    private final long nodes;
    private final int hashMb;
    private final ExecutorService jobRunner = Executors.newSingleThreadExecutor(r -> daemon(r, "review-job"));
    private final ExecutorService workers;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final Map<String, String> idByGame = new ConcurrentHashMap<>();
    private final AtomicInteger waiting = new AtomicInteger();

    /**
     * 분석 전용 엔진 풀을 따로 만든다 (채점용 풀과 섞지 않음 — 여러 판을 분석하는 동안에도 채점이 기다리지 않게).
     * 엔진 수는 CPU 코어 수(review.engines 0) — 포지션마다 엔진 상태를 지우고 노드 한도로 멈추므로 엔진 수와 결과는 무관.
     */
    public ReviewService(EngineProperties engine, ReviewProperties props, TacticDetector tactics, ObjectMapper json) {
        int n = props.engineCount();
        this.pool = new EnginePool(new EngineProperties(engine.path(), n, 60_000, props.timeMs(), 1, engine.hashMb(),
                engine.analysisNodes()));
        this.props = props;
        this.judge = new ReviewJudge(tactics);
        this.cache = ReviewCache.of(props.cacheDir(), json, props.cacheMaxFiles());
        this.nodes = engine.analysisNodes();
        this.hashMb = engine.hashMb();
        this.workers = Executors.newFixedThreadPool(n, r -> daemon(r, "review-worker"));
        log.info("대국 분석: 엔진 {}개, 노드 한도 {} (빠른 분석 {}), 저장 폴더 {}", n, nodes, props.quickNodes(),
                props.cacheDir() == null || props.cacheDir().isBlank() ? "(없음)" : props.cacheDir());
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    /** 작업 하나. positions[i] = i번째 수를 두기 전 포지션 (마지막은 대국이 끝난 포지션). */
    private static final class Job {
        final String id = UUID.randomUUID().toString();
        final String gameKey;
        final String fen;
        final List<String> moves;
        final List<Board> boards;
        final List<List<String>> legal;
        final long nodes;
        final boolean quick;
        volatile boolean cached;
        final int total;
        final AtomicInteger done = new AtomicInteger();
        volatile String status = "QUEUED";
        volatile ReviewResult result;
        volatile String error;
        volatile String message;
        volatile boolean cancelled;
        volatile long finishedAt;

        Job(String gameKey, String fen, List<String> moves, List<Board> boards, List<List<String>> legal,
            long nodes, boolean quick) {
            this.nodes = nodes;
            this.quick = quick;
            this.gameKey = gameKey;
            this.fen = fen;
            this.moves = moves;
            this.boards = boards;
            this.legal = legal;
            // 분석할 포지션 수: 둘 수가 있는 포지션만 (대국이 메이트·스테일메이트로 끝났으면 마지막은 제외)
            this.total = (int) legal.stream().filter(l -> !l.isEmpty()).count();
        }

        ReviewStatus view() {
            return new ReviewStatus(id, status, done.get(), total, quick, cached, result, error, message);
        }
    }

    public ReviewStatus start(ReviewRequest req) {
        evictOld();
        Board root = Board.fromFen(req.fen() == null || req.fen().isBlank() ? START_FEN : req.fen());
        String fen = root.toFen();
        List<String> moves = req.moves().stream().map(m -> m == null ? "" : m.trim().toLowerCase()).toList();
        for (int i = 0; i < moves.size(); i++) {
            if (!Move.isUciSyntax(moves.get(i))) {
                throw new InvalidMoveException((i + 1) + "번째 수는 UCI 표기여야 합니다 (예: e2e4, e7e8q): " + req.moves().get(i));
            }
        }
        boolean quick = Boolean.TRUE.equals(req.quick());
        long jobNodes = quick ? props.quickNodes() : nodes;
        String gameKey = jobNodes + " " + fen + " " + String.join(" ", moves);
        String existing = idByGame.get(gameKey);
        Job known = existing == null ? null : jobs.get(existing);
        if (known != null && !known.status.equals("FAILED") && !known.status.equals("CANCELLED")) return known.view();

        if (waiting.get() >= props.maxQueued()) {
            throw new ReviewBusyException("분석을 기다리는 대국이 많습니다. 잠시 후 다시 시도하세요");
        }
        // 합법수 확인 + 보드 따라가기 (SAN 표기에도 합법수 목록을 쓴다)
        List<Board> boards = new ArrayList<>();
        List<List<String>> legal = pool.withEngine(engine -> {
            List<List<String>> out = new ArrayList<>();
            Board b = root;
            for (int i = 0; i <= moves.size(); i++) {
                boards.add(b);
                List<String> l = engine.legalMoves(fen, moves.subList(0, i));
                out.add(l);
                if (i == moves.size()) break;
                if (!l.contains(moves.get(i))) {
                    throw new InvalidMoveException((i + 1) + "번째 수가 불법 수입니다: " + moves.get(i));
                }
                b = b.apply(Move.fromUci(moves.get(i)));
            }
            return out;
        });
        Job job = new Job(gameKey, fen, moves, boards, legal, jobNodes, quick);
        jobs.put(job.id, job);
        idByGame.put(gameKey, job.id);
        waiting.incrementAndGet();
        jobRunner.submit(() -> run(job));
        return job.view();
    }

    public ReviewStatus status(String id) {
        Job job = jobs.get(id);
        if (job == null) throw new ReviewNotFoundException(id);
        return job.view();
    }

    /** 끝난 분석 여러 개를 한 사람 기준으로 묶는다 (엔진 호출 없음). */
    public ReviewSummary summarize(ReviewSummaryRequest req) {
        List<ReviewSummary.Side> sides = new ArrayList<>();
        for (ReviewSummaryRequest.Item item : req.items()) {
            Job job = jobs.get(item.id());
            if (job == null) throw new ReviewNotFoundException(item.id());
            ReviewResult result = job.result;
            if (result == null) throw new ReviewNotReadyException(item.id(), job.status);
            sides.add(new ReviewSummary.Side(item.id(), item.color(), result, item.outcome()));
        }
        return ReviewAdvisor.combine(sides, req.lessonsDone() == null ? Map.of() : req.lessonsDone());
    }

    /** 진행 중이거나 기다리는 작업을 멈춘다. 끝난 작업에는 아무 일도 하지 않는다. */
    public ReviewStatus cancel(String id) {
        Job job = jobs.get(id);
        if (job == null) throw new ReviewNotFoundException(id);
        if (job.status.equals("QUEUED") || job.status.equals("RUNNING")) job.cancelled = true;
        return job.view();
    }

    private void run(Job job) {
        waiting.decrementAndGet();
        try {
            if (job.cancelled) {
                finish(job, "CANCELLED");
                return;
            }
            job.status = "RUNNING";
            // 저장해 둔 엔진 분석이 있으면 그대로 쓴다 (판정·충고는 지금 규칙으로 다시 만든다)
            ReviewCache.Saved saved = cache.load(job.fen, job.moves, job.nodes, hashMb);
            Analysis[] analyses = saved == null ? null : saved.analyses();
            Map<String, Analysis> probes = new ConcurrentHashMap<>();
            if (saved != null) {
                saved.probes().forEach((k, a) -> {
                    if (a != null) probes.put(k, a);
                });
                job.cached = true;
                job.done.set(job.total);
            } else {
                analyses = analyseAll(job);
                if (job.cancelled) {
                    finish(job, "CANCELLED");
                    return;
                }
                cache.save(job.fen, job.moves, job.nodes, hashMb, analyses, probes);   // 여기서 멈춰도 긴 분석은 남게
            }
            List<Assessment> assessments = assess(job, analyses);
            if (probeThreats(job, assessments, probes)) {
                if (job.cancelled) {
                    finish(job, "CANCELLED");
                    return;
                }
                cache.save(job.fen, job.moves, job.nodes, hashMb, analyses, probes);
            }
            job.result = assemble(job, analyses, assessments, probes);
            finish(job, "DONE");
        } catch (EngineUnavailableException e) {
            job.error = "ENGINE_UNAVAILABLE";
            job.message = e.getMessage();
            finish(job, "FAILED");
        } catch (RuntimeException e) {
            log.warn("대국 분석 실패", e);
            job.error = "INTERNAL_ERROR";
            job.message = "분석 중 오류가 났습니다";
            finish(job, "FAILED");
        }
    }

    private void finish(Job job, String status) {
        job.finishedAt = System.currentTimeMillis();
        job.status = status;
    }

    private Analysis[] analyseAll(Job job) {
        EngineProperties ep = pool.properties();
        int n = job.moves.size();
        Analysis[] out = new Analysis[n + 1];
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i <= n; i++) {
            if (job.legal.get(i).isEmpty()) continue;
            final int idx = i;
            futures.add(workers.submit(() -> {
                if (job.cancelled) return;
                Analysis a = withEngineRetry(e ->
                        e.analyse(job.fen, job.moves.subList(0, idx), 1, ep.analysisTimeMs(), job.nodes));
                if (a.best() == null) throw new EngineUnavailableException("엔진 분석 결과가 없습니다");
                out[idx] = a;
                job.done.incrementAndGet();
            }));
        }
        waitAll(job, futures);
        return out;
    }

    private List<Assessment> assess(Job job, Analysis[] analyses) {
        List<Assessment> out = new ArrayList<>();
        for (int i = 0; i < job.moves.size(); i++) {
            out.add(judge.assess(job.boards.get(i), job.moves.get(i), analyses[i], analyses[i + 1]));
        }
        return out;
    }

    /** 위협 확인 분석의 저장 키: 노드 한도가 바뀌면 다시 분석하게 함께 넣는다. */
    private static String probeKey(String fen) {
        return THREAT_NODES + " " + fen;
    }

    /** 형세 실수마다 "한 수 쉰" 포지션을 분석해 probes에 넣는다 (이미 있는 것은 건너뜀). 새로 분석한 것이 있으면 true. */
    private boolean probeThreats(Job job, List<Assessment> assessments, Map<String, Analysis> probes) {
        Set<String> fens = new LinkedHashSet<>();
        for (int i = 0; i < assessments.size(); i++) {
            PositionExplainer.Probes p = PositionExplainer.probes(job.boards.get(i), Move.fromUci(job.moves.get(i)), assessments.get(i));
            if (p.allowed() != null) fens.add(p.allowed());
            if (p.missed() != null) fens.add(p.missed());
        }
        fens.removeIf(f -> probes.containsKey(probeKey(f)));
        List<Future<?>> futures = new ArrayList<>();
        for (String fen : fens) {
            futures.add(workers.submit(() -> {
                if (job.cancelled) return;
                Analysis a = withEngineRetry(e -> e.analyse(fen, List.of(), 1, pool.properties().analysisTimeMs(), THREAT_NODES));
                if (a.best() != null) probes.put(probeKey(fen), a);
            }));
        }
        waitAll(job, futures);
        return !fens.isEmpty();
    }

    private static void waitAll(Job job, List<Future<?>> futures) {
        RuntimeException failure = null;
        for (Future<?> f : futures) {
            try {
                f.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                job.cancelled = true;
                failure = new EngineUnavailableException("분석이 중단되었습니다", e);
            } catch (java.util.concurrent.ExecutionException e) {
                job.cancelled = true;   // 남은 포지션은 건너뜀
                if (failure == null) {
                    failure = e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
                }
            }
        }
        if (failure != null) {
            job.cancelled = false;
            throw failure;
        }
    }

    private <T> T withEngineRetry(Function<UciEngine, T> work) {
        EngineUnavailableException last = null;
        for (int attempt = 0; attempt < ENGINE_RETRIES; attempt++) {
            try {
                return pool.withEngine(work);
            } catch (EngineUnavailableException e) {
                last = e;
            }
        }
        throw last;
    }

    private ReviewResult assemble(Job job, Analysis[] analyses, List<Assessment> plain, Map<String, Analysis> probes) {
        int n = job.moves.size();
        String[] fenParts = job.fen.split(" ");
        int startMove = Integer.parseInt(fenParts[5]);
        boolean whiteStarts = fenParts[1].equals("w");

        List<Assessment> assessments = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Board before = job.boards.get(i);
            Move played = Move.fromUci(job.moves.get(i));
            PositionExplainer.Probes p = PositionExplainer.probes(before, played, plain.get(i));
            assessments.add(PositionExplainer.explain(before, played, plain.get(i), analyses[i].best().moves(),
                    analyses[i + 1] == null ? List.of() : analyses[i + 1].best().moves(),
                    p.allowed() == null ? null : probes.get(probeKey(p.allowed())),
                    p.missed() == null ? null : probes.get(probeKey(p.missed()))));
        }
        List<ReviewJudge.Praise> praises = ReviewJudge.praises(assessments);
        String[] sans = new String[n];
        for (int i = 0; i < n; i++) {
            sans[i] = San.of(job.boards.get(i), job.moves.get(i), job.legal.get(i), !job.legal.get(i + 1).isEmpty());
        }
        // 실수로 판정된 수만 최선 수순·반박 수순을 SAN으로 바꾼다 (합법수 조회가 필요해 엔진을 한 번 빌림)
        List<List<String>> bestLines = new ArrayList<>(), refutations = new ArrayList<>();
        Map<String, List<String>> threats = new HashMap<>();   // 위협 수순 (한 수 쉰 FEN → SAN)
        withEngineRetry(engine -> {
            for (int i = 0; i < n; i++) {
                boolean judged = assessments.get(i).judgment() != null;
                bestLines.add(judged ? sanLine(engine, job, i, analyses[i].best().moves()) : List.of());
                refutations.add(judged && analyses[i + 1] != null
                        ? sanLine(engine, job, i + 1, analyses[i + 1].best().moves()) : List.of());
                for (ReviewJudge.Finding f : assessments.get(i).findings()) {
                    if (f.evidence() == null || f.evidence().fen() == null) continue;
                    String fen = f.evidence().fen();
                    threats.put(fen, sanLine(engine, fen, List.of(), Board.fromFen(fen), engine.legalMoves(fen, List.of()), f.evidence().line()));
                }
            }
            return null;
        });

        List<MoveReview> moves = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Assessment a = assessments.get(i);
            Board before = job.boards.get(i);
            Color mover = a.mover();
            int halfIndex = i + (whiteStarts ? 0 : 1);
            int moveNumber = startMove + halfIndex / 2;
            String san = sans[i];
            ReviewJudge.Praise p = praises.get(i);
            ReviewResult.Praise praise = p == null ? null
                    : new ReviewResult.Praise(p.code(), p.theme(), ReviewJudge.describe(p, i > 0 ? sans[i - 1] : ""));
            double winMover = ReviewJudge.winPercent(a.played());
            double winWhite = mover == Color.WHITE ? winMover : 100.0 - winMover;
            List<String> bestLine = bestLines.get(i), refutation = refutations.get(i);
            String bestSan = bestLine.isEmpty() ? null : bestLine.get(0);
            String replySan = refutation.isEmpty() ? a.reply() : refutation.get(0);
            List<Reason> reasons = a.findings().stream()
                    .map(f -> {
                        String fen = f.evidence() == null ? null : f.evidence().fen();
                        List<String> threat = fen == null ? List.of() : threats.get(fen);
                        return new Reason(f.code(), f.theme(), ReviewJudge.describe(f, a, bestSan != null ? bestSan : a.bestMove(), replySan,
                                threat.isEmpty() ? null : threat.get(0)), fen == null ? null : new ReviewResult.Demo(fen, threat));
                    })
                    .toList();
            moves.add(new MoveReview(i + 1, moveNumber, mover == Color.WHITE ? "w" : "b", job.moves.get(i), san,
                    a.played().format(mover), ReviewAdvisor.round1(winWhite), ReviewAdvisor.round1(a.loss()),
                    a.judgment(), ReviewJudge.phase(before, moveNumber), a.bestMove(), bestSan,
                    a.best().format(mover), bestLine, refutation, reasons, praise));
        }
        boolean standard = job.fen.equals(START_FEN);
        return new ReviewResult(List.copyOf(moves), ReviewAdvisor.summarize(moves, "w", standard),
                ReviewAdvisor.summarize(moves, "b", standard));
    }

    /** from번째 포지션에서 시작하는 엔진 수순(UCI)을 SAN으로 (최대 LINE_PLIES 반수, 합법수가 아니면 거기서 끊음). */
    private List<String> sanLine(UciEngine engine, Job job, int from, List<String> pv) {
        return sanLine(engine, job.fen, job.moves.subList(0, from), job.boards.get(from), job.legal.get(from), pv);
    }

    /** fen에서 before를 둔 포지션(보드 b, 합법수 legal)에서 이어지는 수순. */
    private static List<String> sanLine(UciEngine engine, String fen, List<String> before, Board b, List<String> legal, List<String> pv) {
        List<String> prefix = new ArrayList<>(before);
        List<String> out = new ArrayList<>();
        for (int k = 0; k < pv.size() && k < LINE_PLIES; k++) {
            String m = pv.get(k);
            if (!legal.contains(m)) break;
            prefix.add(m);
            List<String> next = engine.legalMoves(fen, prefix);
            out.add(San.of(b, m, legal, !next.isEmpty()));
            b = b.apply(Move.fromUci(m));
            legal = next;
        }
        return List.copyOf(out);
    }

    private void evictOld() {
        long cutoff = System.currentTimeMillis() - props.keepMinutes() * 60_000L;
        jobs.values().removeIf(j -> {
            boolean old = j.finishedAt > 0 && j.finishedAt < cutoff;
            if (old) idByGame.remove(j.gameKey, j.id);
            return old;
        });
    }

    @PreDestroy
    public void shutdown() {
        jobs.values().forEach(j -> j.cancelled = true);
        jobRunner.shutdownNow();
        workers.shutdownNow();
        pool.shutdown();
    }
}
