package com.chesspuzzle.grading;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.InvalidPositionException;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.San;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.EngineProperties;
import com.chesspuzzle.engine.EnginePool;
import com.chesspuzzle.engine.EngineUnavailableException;
import com.chesspuzzle.engine.PvLine;
import com.chesspuzzle.engine.Score;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * 한 수 채점. 판정은 두 축 (docs/DECISIONS.md):
 * - 결과: 둔 뒤 포지션을 Stockfish로 다시 분석해 목표(MATE / WIN_MATERIAL / BEST)를 지키는지
 * - 패턴: 규칙 기반 전술 감지 (theme 지정 시)
 */
@Service
public class GradingService {
    /** WIN_MATERIAL: 최선수 득실과 이만큼(폰 단위) 차이까지는 "같은 수준" (CORRECT). 수순 끝의 폰 득실 흔들림 흡수. */
    static final int SAME_LEVEL_TOLERANCE = 1;
    /** WIN_MATERIAL: 최선수 득실보다 이만큼 적어도 결과 OK (ACCEPTED). 마이너 피스 하나 수준. */
    static final int ACCEPT_TOLERANCE = 3;
    /** WIN_MATERIAL: 이 이상 이득이어야 "기물 이득"으로 본다. 목표 추정에도 사용. */
    static final int MIN_MATERIAL_GAIN = 2;
    /** BEST: 최선 평가값과 차이가 이 이내(센티폰)면 결과 OK. */
    static final int BEST_TOLERANCE_CP = 50;
    /**
     * BEST: 최선 평가가 양수면 허용 범위를 최선의 이 비율(%)까지 넓힌다 — max(BEST_TOLERANCE_CP, 최선 × 10%).
     * 크게 이기는 포지션(+5폰 이상)에서 둔 뒤 재분석 흔들림(0.6~0.8폰)으로 좋은 수가 WRONG 되던 문제 — docs/DECISIONS.md "크게 이기는 포지션에서 좋은 수가 WRONG"
     */
    static final int BEST_RELATIVE_TOLERANCE_PCT = 10;
    /** 득실 계산 시 따라가는 수순 최대 길이 (반수). */
    public static final int MAX_PV_PLIES = 12;
    /**
     * WIN_MATERIAL: 득실이 충분해도 둔 뒤 평가가 최선 평가보다 이만큼(센티폰) 넘게 낮으면 결과 OK가 아니다 (메이트 평가가 끼면 검사 안 함).
     * PV 12반수 득실만 보면 기물을 얻고 지는 수가 인정되던 문제 — docs/DECISIONS.md "WIN_MATERIAL 평가 붕괴"
     */
    static final int MATERIAL_EVAL_DROP_CP = 150;

    /**
     * CONVERT(우세 지키기): 기대 승률 손실(최선 − 둔 수, %p)이 이 미만이면 CORRECT / ACCEPTED, 그 이상이면 WRONG.
     * 대국 분석의 부정확(5)·실수(10) 경계와 같은 값 — 분석에서 "실수"로 나올 수만 오답 (docs/DECISIONS.md "마무리 연습").
     */
    public static final double CONVERT_FULL_LOSS = 5.0;
    public static final double CONVERT_OK_LOSS = 10.0;

    private static final Logger log = LoggerFactory.getLogger(GradingService.class);

    private final EnginePool pool;
    private final TacticDetector tactics;

    public GradingService(EnginePool pool, TacticDetector tactics) {
        this.pool = pool;
        this.tactics = tactics;
    }

    public GradeResponse grade(GradeRequest req) {
        Board root = Board.fromFen(req.fen());
        String fen = root.toFen();
        String move = req.move().trim().toLowerCase();
        if (!Move.isUciSyntax(move)) {
            throw new InvalidMoveException("수는 UCI 표기여야 합니다 (예: e2e4, e7e8q): " + req.move());
        }
        EngineProperties props = pool.properties();
        long time = props.analysisTimeMs();
        long nodes = props.analysisNodes();

        return pool.withEngine(engine -> {
            List<String> legal = engine.legalMoves(fen, List.of());
            if (legal.isEmpty()) {
                throw new InvalidPositionException("둘 수 있는 수가 없는 포지션입니다 (메이트 또는 스테일메이트)");
            }
            if (!legal.contains(move)) {
                throw new InvalidMoveException("불법 수입니다: " + move);
            }
            Analysis rootAnalysis = engine.analyse(fen, List.of(), props.multiPv(), time, nodes);
            if (rootAnalysis.best() == null) throw new EngineUnavailableException("엔진 분석 결과가 없습니다");

            boolean noReply = engine.legalMoves(fen, List.of(move)).isEmpty();
            Analysis afterAnalysis = noReply ? null : engine.analyse(fen, List.of(move), 1, time, nodes);
            if (!noReply && afterAnalysis.best() == null) throw new EngineUnavailableException("엔진 분석 결과가 없습니다");
            warnIfStoppedByTime("루트", rootAnalysis, fen, move, nodes, time);
            warnIfStoppedByTime("둔 뒤", afterAnalysis, fen, move, nodes, time);

            // feedback 문장의 수 표기(SAN): 구분 표기는 루트 합법수, 메이트(#)는 둔 뒤 응수 합법수 유무로 판단
            UnaryOperator<String> san = m -> m == null || !legal.contains(m) ? m : San.of(root, m, legal,
                    m.equals(move) ? !noReply : !engine.legalMoves(fen, List.of(m)).isEmpty());
            return judge(req, root, move, rootAnalysis, afterAnalysis, san);
        });
    }

    /**
     * 분석이 노드 한도 전에 시간 상한에 닿았으면 경고 로그. 이때 결과는 CPU 속도·부하에 따라 실행마다 달라질 수 있다
     * (docs/DECISIONS.md "서버 응수가 실행마다 바뀌는 원인"). 판정은 바꾸지 않는다.
     */
    private static void warnIfStoppedByTime(String which, Analysis a, String fen, String move, long nodes, long time) {
        if (a != null && a.stoppedByTime(nodes, time)) {
            log.warn("분석이 노드 한도 전에 시간 상한에 닿음 — 결과가 실행마다 다를 수 있음: {} nodes={} / {} time={}ms fen=\"{}\" move={}",
                    which, a.nodes(), nodes, a.timeMs(), fen, move);
        }
    }

    /** 엔진 분석 결과로 판정한다 (엔진 호출 없음). feedback의 수는 UCI 그대로. */
    GradeResponse judge(GradeRequest req, Board root, String move, Analysis rootAnalysis, Analysis afterAnalysis) {
        return judge(req, root, move, rootAnalysis, afterAnalysis, UnaryOperator.identity());
    }

    /** san: feedback 문장에 쓸 수 표기 변환 (UCI → SAN). 응답의 수 필드는 UCI 그대로 둔다. */
    GradeResponse judge(GradeRequest req, Board root, String move, Analysis rootAnalysis, Analysis afterAnalysis,
                        UnaryOperator<String> san) {
        Color mover = root.sideToMove();
        Board after = root.apply(Move.fromUci(move));
        boolean checkmate = afterAnalysis == null && after.inCheck(mover.opposite());
        boolean stalemate = afterAnalysis == null && !checkmate;

        Score played = checkmate ? Score.mateIn(1)
                : stalemate ? Score.centipawns(0)
                : afterAnalysis.best().score().fromMoverView();
        List<String> playedLine = new ArrayList<>();
        playedLine.add(move);
        if (afterAnalysis != null) playedLine.addAll(afterAnalysis.best().moves());

        PvLine bestLine = rootAnalysis.best();
        Score best = bestLine.score();
        int bestGain = materialGain(root, bestLine.moves());
        // 같은 수라도 분석마다 수순이 달라 득실이 흔들리므로, 루트 후보에 같은 수가 있으면 큰 쪽을 쓴다
        int playedGain = materialGain(root, playedLine);
        for (PvLine l : rootAnalysis.lines()) {
            if (move.equals(l.firstMove())) playedGain = Math.max(playedGain, materialGain(root, l.moves()));
        }
        boolean playedIsBest = move.equals(bestLine.firstMove());

        // 1) 목표 결정 (생략 시 추정)
        Goal goal = req.goal();
        if (goal == null) {
            goal = best.isWinningMate() ? Goal.MATE : bestGain >= MIN_MATERIAL_GAIN ? Goal.WIN_MATERIAL : Goal.BEST;
        }
        List<String> notes = new ArrayList<>();
        if (goal == Goal.WIN_MATERIAL && bestGain < MIN_MATERIAL_GAIN && !best.isWinningMate()) {
            goal = Goal.BEST;
            notes.add("엔진이 기물을 이득 보는 수를 찾지 못해 최선수 기준으로 채점했습니다.");
        }
        Integer mateIn = null;
        if (goal == Goal.MATE) {
            mateIn = req.mateIn() != null ? req.mateIn() : best.isWinningMate() ? best.mate() : null;
            if (req.mateIn() != null && !(best.isWinningMate() && best.mate() <= req.mateIn())) {
                notes.add("엔진은 이 포지션에서 " + req.mateIn() + "수 메이트를 찾지 못했습니다. 포지션과 차례를 확인하세요.");
            }
        }

        // 2) 결과 판정: 목표를 지키는가(ok), 최선과 같은 수준인가(full)
        final Integer limit = mateIn;
        Predicate<Score> mateOk = s -> s.isWinningMate() && (limit == null || s.mate() <= limit);
        boolean ok;
        boolean full;
        boolean evalCollapsed = false;
        Predicate<PvLine> lineOk;
        switch (goal) {
            case MATE -> {
                ok = mateOk.test(played);
                full = ok;
                lineOk = l -> mateOk.test(l.score());
            }
            case WIN_MATERIAL -> {
                int need = Math.max(MIN_MATERIAL_GAIN, bestGain - ACCEPT_TOLERANCE);
                // 최선수 자체는 검사하지 않음 (둔 뒤 재분석 평가가 루트 평가와 흔들려도 같은 수를 떨어뜨리지 않게 — BEST와 같은 원칙)
                evalCollapsed = !played.isWinningMate() && !playedIsBest && !evalHolds(played, best);
                boolean sameEval = evalMatchesBest(played, best);
                ok = played.isWinningMate() || sameEval
                        || (playedGain >= need && !isLosingMate(played) && !evalCollapsed);
                full = played.isWinningMate() || sameEval
                        || (ok && (playedIsBest || playedGain >= bestGain - SAME_LEVEL_TOLERANCE));
                lineOk = l -> l.score().isWinningMate() || evalMatchesBest(l.score(), best)
                        || (materialGain(root, l.moves()) >= need && !isLosingMate(l.score()) && evalHolds(l.score(), best));
            }
            case CONVERT -> {
                // 최선수는 손실 0 (둔 뒤 재분석이 흔들려도 같은 수를 떨어뜨리지 않음 — BEST와 같은 원칙)
                double loss = playedIsBest ? 0.0 : best.winPercent() - played.winPercent();
                ok = loss < CONVERT_OK_LOSS;
                full = loss < CONVERT_FULL_LOSS;
                lineOk = l -> best.winPercent() - l.score().winPercent() < CONVERT_OK_LOSS;
            }
            default -> {
                // 엔진 최선수는 항상 결과 OK: 둔 뒤 재분석 평가가 루트 평가와 허용 범위 넘게 흔들려도
                // 같은 수를 WRONG으로 하지 않는다 (docs/DECISIONS.md "BEST: 최선수면 결과 OK")
                ok = playedIsBest || closeToBest(played, best);
                full = ok;
                lineOk = l -> closeToBest(l.score(), best);
            }
        }

        // 3) 패턴 판정
        List<Theme> themesFound = tactics.detect(root, Move.fromUci(move));
        Theme theme = req.theme();
        boolean themeChecked = theme != null && TacticDetector.SUPPORTED.contains(theme);
        boolean themeMissing = themeChecked && !themesFound.contains(theme);
        if (theme != null && !themeChecked) {
            notes.add(theme + " 전술 감지는 아직 지원하지 않아 결과만으로 채점했습니다.");
        }

        Verdict verdict = !ok ? Verdict.WRONG : (full && !themeMissing) ? Verdict.CORRECT : Verdict.ACCEPTED;

        // 4) 응답 조립
        Set<String> accepted = new LinkedHashSet<>();
        for (PvLine l : rootAnalysis.lines()) {
            if (l.firstMove() != null && lineOk.test(l)) accepted.add(l.firstMove());
        }
        if (ok) accepted.add(move);

        // 이어 두기: MATE는 메이트 완료 전까지, 그 밖은 요청한 남은 수(movesLeft)가 있을 때만 (docs/DECISIONS.md "정답 수순 끝까지")
        boolean moreMoves = goal == Goal.MATE || (req.movesLeft() != null && req.movesLeft() >= 2);
        boolean continues = moreMoves && ok && !checkmate && !stalemate;
        String reply = continues ? afterAnalysis.bestMove() : null;

        String feedback = feedback(verdict, goal, move, bestLine.firstMove(), checkmate, played, best, theme,
                themeMissing, playedGain, bestGain, evalCollapsed, accepted, notes, san);

        boolean materialGoal = goal == Goal.WIN_MATERIAL;
        return new GradeResponse(
                verdict, goal, mateIn,
                played.format(mover),
                bestLine.firstMove(),
                best.format(mover),
                List.copyOf(accepted),
                materialGoal ? playedGain : null,
                materialGoal ? bestGain : null,
                themesFound,
                reply,
                !continues,
                feedback);
    }

    /** WIN_MATERIAL 평가 붕괴 검사: 메이트 평가가 끼면 검사하지 않음(메이트는 기존 규칙), 아니면 최선 − MATERIAL_EVAL_DROP_CP 이상 */
    static boolean evalHolds(Score s, Score best) {
        if (s.isMate() || best.isMate()) return true;
        return s.cp() >= best.cp() - MATERIAL_EVAL_DROP_CP;
    }

    private static boolean isLosingMate(Score s) {
        return s.isMate() && s.mate() <= 0;
    }

    /** BEST: 최선이 메이트면 메이트를 유지해야 하고, 아니면 센티폰 차이가 허용 범위 이내. */
    static boolean closeToBest(Score s, Score best) {
        if (best.isWinningMate()) return s.isWinningMate();
        if (s.isWinningMate()) return true;
        if (s.isMate()) return false;
        if (best.isMate()) return true; // 최선도 메이트 당하는 포지션: 메이트 당하지 않으면 OK
        return s.cp() >= best.cp() - bestTolerance(best);
    }

    /** BEST 허용 범위(센티폰): max(BEST_TOLERANCE_CP, 최선 평가 × BEST_RELATIVE_TOLERANCE_PCT%) — 최선이 0 이하면 고정 50cp */
    static int bestTolerance(Score best) {
        return Math.max(BEST_TOLERANCE_CP, best.cp() * BEST_RELATIVE_TOLERANCE_PCT / 100);
    }

    /**
     * WIN_MATERIAL: 득실이 기준에 못 미쳐도 평가가 최선과 BEST_TOLERANCE_CP 이내면 같은 수준으로 본다 (메이트 평가가 끼면 아님).
     * PV 12반수 안에 기물을 덜 얻어도 평가가 같은 수(나중에 얻음·더 나은 형세)가 WRONG 되던 문제 — docs/DECISIONS.md 같은 절
     */
    static boolean evalMatchesBest(Score s, Score best) {
        if (s.isMate() || best.isMate()) return false;
        return s.cp() >= best.cp() - BEST_TOLERANCE_CP;
    }

    /**
     * 수순을 따라갔을 때 둔 쪽의 기물 득실 (폰=1). 첫 수는 둔 쪽의 수.
     * 상대가 마지막으로 응수한 시점에서 센다 (내가 잡고 끝난 수순은 되잡기 전이므로 마지막 수를 버림).
     */
    public static int materialGain(Board root, List<String> line) {
        int plies = Math.min(line.size(), MAX_PV_PLIES);
        if (plies > 1 && plies % 2 == 1) plies--;
        Color mover = root.sideToMove();
        Board b = root;
        for (int i = 0; i < plies; i++) {
            b = b.apply(Move.fromUci(line.get(i)));
        }
        return b.materialBalance(mover) - root.materialBalance(mover);
    }

    private static String feedback(Verdict verdict, Goal goal, String move, String bestMove, boolean checkmate,
                                   Score played, Score best, Theme theme, boolean themeMissing, int playedGain, int bestGain,
                                   boolean evalCollapsed, Set<String> accepted, List<String> notes, UnaryOperator<String> san) {
        StringBuilder sb = new StringBuilder();
        List<String> others = accepted.stream().filter(m -> !m.equals(move)).map(san).toList();
        switch (verdict) {
            case CORRECT -> {
                sb.append(checkmate ? "정답입니다. 체크메이트!" : "정답입니다.");
                if (!others.isEmpty()) sb.append(" 다른 정답: ").append(String.join(", ", others));
            }
            case ACCEPTED -> {
                sb.append("인정합니다.");
                if (themeMissing) {
                    sb.append(" 결과는 좋지만 목표 전술(").append(theme).append(")을 쓰지 않았습니다.");
                } else if (goal == Goal.CONVERT) {
                    sb.append(" 우세는 지키지만 조금 줄었습니다 (기대 승률 ").append(pct(best)).append(" → ").append(pct(played)).append(").");
                } else if (goal == Goal.WIN_MATERIAL) {
                    sb.append(" 기물을 얻지만(").append(signed(playedGain)).append(") 최선은 ")
                            .append(signed(bestGain)).append("입니다.");
                }
                sb.append(" 의도된 수: ").append(san.apply(bestMove));
            }
            case WRONG -> {
                sb.append("오답입니다.");
                switch (goal) {
                    case MATE -> sb.append(played.isWinningMate()
                            ? " 메이트는 되지만 제한 수 안에 끝나지 않습니다."
                            : " 메이트로 이어지지 않습니다.");
                    case WIN_MATERIAL -> sb.append(evalCollapsed
                            ? " 기물은 얻지만(" + signed(playedGain) + ") 그 뒤 형세가 크게 나빠집니다 (평가가 최선보다 크게 낮음)."
                            : " 최선의 방어에 기물 득실이 " + signed(playedGain) + "입니다 (최선 " + signed(bestGain) + ").");
                    case CONVERT -> sb.append(" 우세가 크게 줄었습니다 (기대 승률 ").append(pct(best)).append(" → ").append(pct(played)).append(").");
                    default -> sb.append(" 최선수보다 평가가 크게 떨어집니다.");
                }
                sb.append(" 최선수: ").append(san.apply(bestMove));
            }
        }
        for (String n : notes) sb.append(' ').append(n);
        return sb.toString();
    }

    private static String pct(Score s) {
        return Math.round(s.winPercent()) + "%";
    }

    private static String signed(int v) {
        return (v > 0 ? "+" : "") + v;
    }
}
