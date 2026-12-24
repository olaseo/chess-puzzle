package com.chesspuzzle.review;

import com.chesspuzzle.chess.Board;
import com.chesspuzzle.chess.Color;
import com.chesspuzzle.chess.Move;
import com.chesspuzzle.chess.Piece;
import com.chesspuzzle.chess.PieceType;
import com.chesspuzzle.chess.Square;
import com.chesspuzzle.engine.Analysis;
import com.chesspuzzle.engine.Score;
import com.chesspuzzle.grading.GradingService;
import com.chesspuzzle.grading.TacticDetector;
import com.chesspuzzle.grading.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 대국의 한 수를 평가한다 (엔진 호출 없음 — 분석 결과를 받아 판단만).
 * 등급: 기대 승률이 얼마나 떨어졌는가. 이유: 엔진 수순의 기물 득실 + 규칙 기반 전술 감지.
 * 기준 값과 근거: docs/DECISIONS.md "대국 분석".
 */
public final class ReviewJudge {
    /** 기대 승률 손실(%p)이 이 이상이면 부정확한 수 / 실수 / 블런더. */
    static final double INACCURACY_LOSS = 5.0;
    static final double MISTAKE_LOSS = 10.0;
    static final double BLUNDER_LOSS = 15.0;
    /** 기물 득실 차이가 이 이상(폰 단위)이어야 "기물을 잃었다/얻을 수 있었다"로 본다. 채점의 MIN_MATERIAL_GAIN과 같은 값. */
    static final int MATERIAL_SWING = 2;
    /** 옮긴 기물이 잡혔다고 말하는 최소 기물 값 (폰이 잡히는 것은 대개 교환의 일부). */
    static final int MIN_CAPTURED_VALUE = 3;
    /**
     * 기물 득실을 세는 두 구간 (반수): 긴 구간은 채점과 같은 12반수, 짧은 구간은 바로 이어지는 교환만.
     * 구간 끝이 맞바꾸는 도중이면 그 앞의 교환이 끝난 지점까지만 센다 (MaterialLine).
     * 긴 구간만 보면 최선 수순 뒤쪽의 다른 교환이 섞여 "지금 잃은 기물"이 가려진다 (docs/DECISIONS.md "대국 분석").
     */
    static final int SHORT_PLIES = 6;
    /** 형세 표현 경계 (센티폰, 둔 쪽 기준): 이 이상 이기는 형세 / 유리한 형세. 음수 쪽은 대칭. */
    static final int WINNING_CP = 300;
    static final int BETTER_CP = 100;
    /** 좋은 수로 꼽으려면 기대 승률 손실이 이 이하여야 한다 (%p). */
    static final double GOOD_LOSS = 2.0;
    /** 희생으로 보는 구간(반수): 내 수 → 상대가 잡음 → 내 수 → 상대 수. 여기와 6반수 모두에서 기물이 줄어 있어야 한다. */
    static final int SACRIFICE_PLIES = 4;
    /** 최선수의 기대 승률이 이 이상이면 "이기는 형세" — 여기서 흔들린 수는 어긴 원칙을 따로 짚는다. */
    static final double WINNING_PERCENT = 80.0;
    /** "기물이 앞선다"고 보는 기물 점수 차 (교환을 권하는 기준). */
    static final int AHEAD_MATERIAL = 2;
    /** 이 수(풀무브)까지는 오프닝. */
    static final int OPENING_MOVES = 10;
    /** 양쪽 모두 폰·킹을 뺀 기물 점수가 이 이하면 엔드게임 (룩 2 + 마이너 1). */
    static final int ENDGAME_MATERIAL = 13;

    private static final List<Theme> REPLY_TACTICS =
            List.of(Theme.FORK, Theme.PIN, Theme.SKEWER, Theme.DISCOVERED_ATTACK);
    /**
     * 내 수(놓친 수·좋은 수)의 전술 이름 순서. 공짜 기물이 먼저: 함께 감지되면 실제 대국에서는 거의 항상 공짜 기물이 득실의 이유였다
     * (90판 27건, docs/DECISIONS.md "대국 분석의 전술 이름").
     */
    private static final List<Theme> MISSED_TACTICS =
            List.of(Theme.HANGING_PIECE, Theme.FORK, Theme.PIN, Theme.SKEWER, Theme.DISCOVERED_ATTACK);

    private final TacticDetector tactics;

    public ReviewJudge(TacticDetector tactics) {
        this.tactics = tactics;
    }

    /** 이유 하나 (문장 만들기 전). mateIn·square·piece·amount는 코드에 따라 쓰인다. evidence: 위협 수순·주고받은 기물 (PositionExplainer가 붙임). */
    public record Finding(ReasonCode code, Theme theme, Integer mateIn, String square, PieceType piece, Integer amount,
                          PositionExplainer.Evidence evidence) {
        public Finding(ReasonCode code, Theme theme, Integer mateIn, String square, PieceType piece, Integer amount) {
            this(code, theme, mateIn, square, piece, amount, null);
        }

        static Finding of(ReasonCode code, PositionExplainer.Evidence evidence) {
            return new Finding(code, null, null, null, null, null, evidence);
        }

        Finding withEvidence(PositionExplainer.Evidence e) {
            return new Finding(code, theme, mateIn, square, piece, amount, e);
        }
    }

    /** 좋은 수 종류. */
    public enum PraiseCode {
        /** 강제 메이트 수순을 찾아 들어감 (수순의 첫 수만) */
        FOUND_MATE,
        /** 기물을 내주고도 형세를 지키는 희생 */
        SACRIFICE,
        /** 전술(포크·핀·스큐어·디스커버드 어택·공짜 기물)로 기물을 얻음 */
        FOUND_TACTIC,
        /** 상대의 실수(기물·메이트를 내준 수)를 놓치지 않음 */
        PUNISHED
    }

    /** 좋은 수 하나 (문장 만들기 전). */
    public record Praise(PraiseCode code, Theme theme, Integer mateIn, PieceType piece, Integer amount) {
    }

    /**
     * 한 수의 평가. praise: 좋은 수 후보(이웃 수를 봐야 하는 판단은 praises()에서 마무리).
     * captured: 이 수가 잡은 기물 값(안 잡았으면 0). best·played: 둔 쪽 기준 평가 (최선수 / 둔 수). loss: 기대 승률 손실(%p).
     * reply: 둔 뒤 상대의 최선 응수 (없으면 null). findings는 judgment가 있을 때만 채운다.
     */
    public record Assessment(Color mover, Score best, Score played, double loss, Judgment judgment, boolean playedIsBest,
                             String bestMove, String reply, int bestGain, int playedGain, List<Finding> findings,
                             Praise praise, int captured) {
        Assessment withFindings(List<Finding> f) {
            return new Assessment(mover, best, played, loss, judgment, playedIsBest, bestMove, reply, bestGain, playedGain,
                    f, praise, captured);
        }
    }

    /** 둔 쪽 기준 평가 → 기대 승률(%). 메이트는 100 / 0. */
    public static double winPercent(Score s) {
        return s.winPercent();
    }

    static Judgment judgment(double loss) {
        return loss >= BLUNDER_LOSS ? Judgment.BLUNDER
                : loss >= MISTAKE_LOSS ? Judgment.MISTAKE
                : loss >= INACCURACY_LOSS ? Judgment.INACCURACY : null;
    }

    /** 대국 단계: 수 번호와 남은 기물로 정한다. */
    public static Phase phase(Board before, int moveNumber) {
        if (moveNumber <= OPENING_MOVES) return Phase.OPENING;
        return nonPawnMaterial(before, Color.WHITE) <= ENDGAME_MATERIAL
                && nonPawnMaterial(before, Color.BLACK) <= ENDGAME_MATERIAL ? Phase.ENDGAME : Phase.MIDDLEGAME;
    }

    private static int nonPawnMaterial(Board b, Color c) {
        int sum = 0;
        for (int s = 0; s < 64; s++) {
            Piece p = b.pieceAt(s);
            if (p != null && p.color() == c && p.type() != PieceType.PAWN) sum += p.type().value();
        }
        return sum;
    }

    /**
     * @param before  수를 두기 전 보드
     * @param move    둔 수 (UCI, 합법수)
     * @param root    before 포지션 분석 (최선수)
     * @param after   둔 뒤 포지션 분석 (상대 차례). 둘 수가 없는 포지션(메이트·스테일메이트)이면 null
     */
    public Assessment assess(Board before, String move, Analysis root, Analysis after) {
        Color mover = before.sideToMove();
        Move played = Move.fromUci(move);
        Board afterBoard = before.apply(played);
        boolean checkmate = after == null && afterBoard.inCheck(mover.opposite());
        boolean stalemate = after == null && !checkmate;

        Score best = root.best().score();
        String bestMove = root.best().firstMove();
        Score playedScore = checkmate ? Score.mateIn(1)
                : stalemate ? Score.centipawns(0)
                : after.best().score().fromMoverView();
        // 엔진 최선수는 손실 0: 둔 뒤 재분석 평가가 흔들려도 같은 수를 실수로 만들지 않는다 (채점 BEST와 같은 원칙)
        boolean playedIsBest = move.equals(bestMove);
        double loss = playedIsBest ? 0.0 : Math.max(0.0, winPercent(best) - winPercent(playedScore));
        Judgment judgment = judgment(loss);

        List<String> playedLine = new ArrayList<>();
        playedLine.add(move);
        if (after != null) playedLine.addAll(after.best().moves());
        int bestGain = MaterialLine.far(before, root.best().moves()).gain();
        int playedGain = MaterialLine.far(before, playedLine).gain();
        int bestShort = MaterialLine.near(before, root.best().moves()).gain();
        int playedShort = MaterialLine.near(before, playedLine).gain();
        String reply = after == null ? null : after.best().firstMove();

        List<Finding> findings = new ArrayList<>();
        if (judgment != null) {
            if (stalemate) findings.add(new Finding(ReasonCode.STALEMATE, null, null, null, null, null));
            boolean allowedMate = playedScore.isMate() && playedScore.mate() <= 0;
            boolean missedMate = best.isWinningMate() && !playedScore.isWinningMate();
            if (allowedMate) {
                findings.add(new Finding(ReasonCode.ALLOWED_MATE, null, -playedScore.mate(), null, null, null));
            }
            if (missedMate) findings.add(new Finding(ReasonCode.MISSED_MATE, null, best.mate(), null, null, null));

            // 긴 구간(12반수)을 먼저 보고, 거기서 안 보이면 짧은 구간(바로 이어지는 교환)을 본다
            boolean longSwing = bestGain - playedGain >= MATERIAL_SWING;
            boolean shortSwing = bestShort - playedShort >= MATERIAL_SWING;
            Integer lost = longSwing && playedGain <= -MATERIAL_SWING ? Integer.valueOf(-playedGain)
                    : shortSwing && playedShort <= -MATERIAL_SWING ? Integer.valueOf(-playedShort) : null;
            Integer missed = longSwing && bestGain >= MATERIAL_SWING ? Integer.valueOf(bestGain)
                    : shortSwing && bestShort >= MATERIAL_SWING ? Integer.valueOf(bestShort) : null;
            if (!allowedMate && !stalemate && reply != null && lost != null) {
                findings.add(gaveAway(afterBoard, played, Move.fromUci(reply), lost));
            }
            if (!missedMate && bestMove != null && missed != null) {
                Theme theme = firstOf(themes(before, Move.fromUci(bestMove)), MISSED_TACTICS);
                findings.add(new Finding(theme != null ? ReasonCode.MISSED_TACTIC : ReasonCode.MISSED_MATERIAL,
                        theme, null, null, null, missed));
            }
            if (findings.isEmpty() && winPercent(best) >= WINNING_PERCENT && bestMove != null) {
                findings.add(winningSlip(before, afterBoard, played, Move.fromUci(bestMove),
                        reply == null ? null : Move.fromUci(reply)));
            }
            if (findings.isEmpty()) {
                Move bm = bestMove == null ? null : Move.fromUci(bestMove);
                Finding detail = bm == null ? null
                        : positionDetail(before, afterBoard, played, bm, reply == null ? null : Move.fromUci(reply));
                if (detail != null) {
                    findings.add(detail);
                } else {
                    // 형세 실수: 최선수가 잡는 수였으면 무엇을 잡을 수 있었는지 함께 알려 준다
                    // amount 0 = 같은 종류끼리 잡는 수(교환)
                    Piece target = bm == null ? null : before.pieceAt(bm.to());
                    boolean capture = target != null && target.color() != mover;
                    boolean trade = capture && before.pieceAt(bm.from()).type() == target.type();
                    findings.add(new Finding(ReasonCode.POSITION, null, null, null,
                            capture ? target.type() : null, trade ? Integer.valueOf(0) : null));
                }
            }
        }
        Praise praise = judgment == null && loss <= GOOD_LOSS
                ? praise(before, afterBoard, played, reply, best, playedScore, playedLine, playedGain, playedShort) : null;
        Piece taken = before.pieceAt(played.to());
        return new Assessment(mover, best, playedScore, loss, judgment, playedIsBest, bestMove, reply,
                bestGain, playedGain, List.copyOf(findings), praise, taken == null ? 0 : taken.type().value());
    }

    /** 좋은 수 후보: 메이트 발견 → 희생 → 전술 순으로 하나만. */
    private Praise praise(Board before, Board afterBoard, Move played, String reply, Score best, Score playedScore,
                          List<String> playedLine, int playedGain, int playedShort) {
        if (best.isWinningMate() && playedScore.isWinningMate()) {
            return new Praise(PraiseCode.FOUND_MATE, null, playedScore.mate(), null, null);
        }
        if (reply != null && playedLine.size() >= SACRIFICE_PLIES) {
            Move r = Move.fromUci(reply);
            Piece offered = afterBoard.pieceAt(played.to());
            int sacGain = GradingService.materialGain(before, playedLine.subList(0, SACRIFICE_PLIES));
            if (r.to() == played.to() && offered != null && offered.type().value() >= MIN_CAPTURED_VALUE
                    && sacGain <= -MATERIAL_SWING && playedShort <= -MATERIAL_SWING
                    && winPercent(playedScore) >= 50.0) {
                return new Praise(PraiseCode.SACRIFICE, null, null, offered.type(), -sacGain);
            }
        }
        // 프로모션은 제외: 득실이 승격에서 나온 것이라 전술로 얻은 기물이 아님
        int gain = playedShort >= MATERIAL_SWING ? playedShort : playedGain;
        if (gain >= MATERIAL_SWING && played.promotion() == null) {
            Theme theme = firstOf(themes(before, played), MISSED_TACTICS);
            if (theme != null) {
                Piece captured = before.pieceAt(played.to());
                return new Praise(PraiseCode.FOUND_TACTIC, theme, null, captured == null ? null : captured.type(), gain);
            }
        }
        return null;
    }

    private static final List<ReasonCode> GIFTS = List.of(ReasonCode.ALLOWED_MATE, ReasonCode.MOVED_INTO_CAPTURE,
            ReasonCode.LEFT_HANGING, ReasonCode.ALLOWED_TACTIC, ReasonCode.LOST_MATERIAL);

    /**
     * 대국 전체를 보고 좋은 수를 확정한다 (수마다 하나, 없으면 null).
     * - 전술로 기물 이득: 바로 앞 상대 수가 잡아 간 기물 값을 빼고도 기준(2점) 이상일 때만 (되잡기 제외)
     * - 메이트 발견은 수순의 첫 수만: 바로 앞 내 수에서 이미 메이트 수순에 들어가 있었으면 뺀다
     * - 후보가 없는 수라도, 바로 앞 상대 수가 기물·메이트를 내준 실수·블런더였고 내 수의 손실이 작으면 "응징"
     */
    public static List<Praise> praises(List<Assessment> all) {
        List<Praise> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Assessment a = all.get(i);
            Praise p = a.praise();
            if (p != null && p.code() == PraiseCode.FOUND_MATE && i >= 2 && all.get(i - 2).played().isWinningMate()) {
                out.add(null);
                continue;
            }
            // 되잡기: 바로 앞에서 상대가 잡아 간 기물을 빼면 얻은 것이 기준에 못 미침 → 교환의 일부일 뿐
            if (p != null && p.code() == PraiseCode.FOUND_TACTIC && i >= 1
                    && p.amount() - all.get(i - 1).captured() < MATERIAL_SWING) {
                p = null;
            }
            if (p == null && i >= 1 && a.judgment() == null && a.loss() <= GOOD_LOSS) {
                Assessment prev = all.get(i - 1);
                boolean gift = (prev.judgment() == Judgment.MISTAKE || prev.judgment() == Judgment.BLUNDER)
                        && prev.findings().stream().anyMatch(f -> GIFTS.contains(f.code()));
                boolean continuingMate = i >= 2 && all.get(i - 2).played().isWinningMate();
                if (gift && !continuingMate) p = new Praise(PraiseCode.PUNISHED, null, null, null, null);
            }
            out.add(p);
        }
        return out;
    }

    /** 좋은 수 문장. previous: 바로 앞 상대 수 표기 (PUNISHED에서 씀). */
    public static String describe(Praise p, String previous) {
        return switch (p.code()) {
            case FOUND_MATE -> p.mateIn() <= 1 ? "메이트를 찾았습니다." : p.mateIn() + "수 메이트 수순을 찾았습니다.";
            case SACRIFICE -> pieceObject(p.piece()) + " 내주는 희생입니다. 기물은 " + p.amount()
                    + "점 줄지만 엔진 평가는 여전히 좋습니다.";
            case FOUND_TACTIC -> p.theme() == Theme.HANGING_PIECE
                    ? "보호 없는 " + (p.piece() == null ? "기물을" : pieceObject(p.piece())) + " 잡았습니다 (기물 +" + p.amount() + ")."
                    : themeName(p.theme()) + (p.theme() == Theme.PIN || p.theme() == Theme.DISCOVERED_ATTACK ? "으로" : "로")
                    + " 기물 " + p.amount() + "점을 얻습니다.";
            case PUNISHED -> "상대의 실수(" + previous + ")를 놓치지 않고 정확히 응수했습니다.";
        };
    }

    /**
     * 이기는 형세에서 (기물·메이트 문제 없이) 우세를 줄인 수: 어떤 원칙을 어겼는지 하나를 고른다.
     * 교환 회피 → 욕심 → 필요 없는 체크 → 반격(체크) 허용 → 엔드게임 기본 → (해당 없음) 일반.
     */
    private Finding winningSlip(Board before, Board afterBoard, Move played, Move best, Move reply) {
        Color mover = before.sideToMove();
        Piece bestTarget = before.pieceAt(best.to());
        Piece bestPiece = before.pieceAt(best.from());
        Piece taken = before.pieceAt(played.to());
        boolean bestCaptures = bestTarget != null && bestTarget.color() != mover;
        // 1) 기물이 앞서는데 같은 값끼리의 교환(마이너 이상)을 피함
        if (bestCaptures && bestTarget.type().value() >= MIN_CAPTURED_VALUE
                && bestTarget.type().value() == bestPiece.type().value()
                && before.materialBalance(mover) >= AHEAD_MATERIAL) {
            return new Finding(ReasonCode.WINNING_AVOIDED_TRADE, null, null, null, bestTarget.type(), null);
        }
        // 2) 최선은 잡지 않는 수였는데 더 잡으러 감
        if (taken != null && taken.color() != mover && !bestCaptures) {
            return new Finding(ReasonCode.WINNING_GREED, null, null, null, taken.type(), null);
        }
        // 3) 체크를 걸었지만 최선은 체크가 아니었음 — 체크가 상대 킹을 안전한 곳으로 보내거나 기물을 바꿔 줌
        if (afterBoard.inCheck(mover.opposite()) && !before.apply(best).inCheck(mover.opposite())) {
            return new Finding(ReasonCode.WINNING_CHECK, null, null, null, null, null);
        }
        // 4) 상대 최선 응수가 체크 → 반격을 줌. (잡는 응수는 여기서 세지 않는다: 이 가지에는 기물 손해가 없으므로 교환일 뿐)
        if (reply != null && afterBoard.apply(reply).inCheck(mover)) {
            return new Finding(ReasonCode.WINNING_COUNTERPLAY, null, null, null, null, null);
        }
        // 5) 엔드게임: 최선이 킹 전진이거나 통과한 폰 전진
        if (nonPawnMaterial(before, Color.WHITE) <= ENDGAME_MATERIAL && nonPawnMaterial(before, Color.BLACK) <= ENDGAME_MATERIAL) {
            boolean kingStep = bestPiece.type() == PieceType.KING && Math.abs(Square.file(best.to()) - Square.file(best.from())) < 2;
            boolean passedPush = bestPiece.type() == PieceType.PAWN && !bestCaptures && isPassedPawn(before, best.from(), mover);
            if (kingStep || passedPush) {
                return new Finding(ReasonCode.WINNING_ENDGAME, null, null, null, bestPiece.type(), null);
            }
        }
        // 해당 없음: 최선이 잡는 수였으면 무엇을 잡는지 함께 알려 준다 (piece)
        return new Finding(ReasonCode.WINNING_SLIP, null, null, null, bestCaptures ? bestTarget.type() : null, null);
    }

    /**
     * 형세 실수(기물·메이트 문제 없음, 이기는 형세도 아님)의 세부 이유를 하나 고른다. 해당 없으면 null (일반 POSITION).
     * 엔드게임 킹(둔 수도 킹이면 칸 선택, 아니면 킹 활용) → 통과한 폰(내 폰 밀기 / 상대 폰 막기) → 상대 최선 응수가 체크 → 같은 칸을 잡는 기물 선택.
     * 실제 대국 20판의 형세 실수 83개를 보고 정한 순서·조건 (docs/DECISIONS.md "형세 실수 세분화").
     */
    private Finding positionDetail(Board before, Board afterBoard, Move played, Move best, Move reply) {
        Color mover = before.sideToMove();
        Piece bestPiece = before.pieceAt(best.from());
        Piece playedPiece = before.pieceAt(played.from());
        Piece bestTarget = before.pieceAt(best.to());
        boolean bestCaptures = bestTarget != null && bestTarget.color() != mover;
        boolean endgame = nonPawnMaterial(before, Color.WHITE) <= ENDGAME_MATERIAL
                && nonPawnMaterial(before, Color.BLACK) <= ENDGAME_MATERIAL;
        // 1) 엔드게임: 최선이 킹 한 칸 이동 (캐슬링 제외, 잡는 수 제외)
        if (endgame && bestPiece.type() == PieceType.KING && !bestCaptures
                && Math.abs(Square.file(best.to()) - Square.file(best.from())) < 2) {
            boolean kingMoved = playedPiece.type() == PieceType.KING;
            return new Finding(kingMoved ? ReasonCode.POSITION_KING_SQUARE : ReasonCode.POSITION_KING_ACTIVITY,
                    null, null, Square.name(best.to()), null, null);
        }
        // 2) 통과한 폰: 최선이 내 통과한 폰 전진 / 상대 최선 응수가 상대 통과한 폰 전진
        if (bestPiece.type() == PieceType.PAWN && !bestCaptures && isPassedPawn(before, best.from(), mover)) {
            return new Finding(ReasonCode.POSITION_PASSER_PUSH, null, null, Square.name(best.from()), null, null);
        }
        if (reply != null) {
            Piece replyPiece = afterBoard.pieceAt(reply.from());
            Piece replyTarget = afterBoard.pieceAt(reply.to());
            if (replyPiece != null && replyPiece.type() == PieceType.PAWN && replyTarget == null
                    && Square.file(reply.from()) == Square.file(reply.to())
                    && isPassedPawn(afterBoard, reply.from(), mover.opposite())) {
                return new Finding(ReasonCode.POSITION_PASSER_STOP, null, null, Square.name(reply.from()), null, null);
            }
            // 3) 상대 최선 응수가 체크
            if (afterBoard.apply(reply).inCheck(mover)) {
                return new Finding(ReasonCode.POSITION_CHECK, null, null, null, null, null);
            }
        }
        // 4) 같은 칸을 다른 기물로 잡는 것이 최선 (잡는 기물 선택)
        Piece taken = before.pieceAt(played.to());
        if (bestCaptures && taken != null && taken.color() != mover && best.to() == played.to()
                && best.from() != played.from()) {
            return new Finding(ReasonCode.POSITION_RECAPTURE, null, null, Square.name(best.to()), bestPiece.type(), null);
        }
        return null;
    }

    /** 통과한 폰: 같은 줄과 양옆 줄의 앞쪽(승급 방향)에 상대 폰이 없다. */
    static boolean isPassedPawn(Board b, int sq, Color c) {
        int file = Square.file(sq), rank = Square.rank(sq), dir = c == Color.WHITE ? 1 : -1;
        for (int f = Math.max(0, file - 1); f <= Math.min(7, file + 1); f++) {
            for (int r = rank + dir; r >= 0 && r < 8; r += dir) {
                Piece p = b.pieceAt(Square.of(f, r));
                if (p != null && p.type() == PieceType.PAWN && p.color() != c) return false;
            }
        }
        return true;
    }

    /** 형세 표현이 바뀌었으면 " (유리한 형세 → 비슷한 형세)", 같으면 빈 문자열. */
    private static String change(Assessment a) {
        String from = band(a.best()), to = band(a.played());
        return from.equals(to) ? "" : " (" + from + " → " + to + ")";
    }

    /** 둔 쪽 기준 평가를 말로: 이기는 / 유리한 / 비슷한 / 불리한 / 지는 형세. */
    static String band(Score s) {
        int v = s.isMate() ? (s.mate() > 0 ? WINNING_CP : -WINNING_CP) : s.cp();
        return v >= WINNING_CP ? "이기는 형세" : v >= BETTER_CP ? "유리한 형세"
                : v > -BETTER_CP ? "비슷한 형세" : v > -WINNING_CP ? "불리한 형세" : "지는 형세";
    }

    /** 기물을 잃는 수: 상대 최선 응수가 무엇을 하는지로 유형을 나눈다. */
    private Finding gaveAway(Board afterBoard, Move played, Move reply, int lost) {
        Piece victim = afterBoard.pieceAt(reply.to());
        List<Theme> themes = themes(afterBoard, reply);
        if (victim != null && reply.to() == played.to() && victim.type().value() >= MIN_CAPTURED_VALUE) {
            return new Finding(ReasonCode.MOVED_INTO_CAPTURE, null, null, Square.name(reply.to()), victim.type(), lost);
        }
        if (victim != null && themes.contains(Theme.HANGING_PIECE)) {
            return new Finding(ReasonCode.LEFT_HANGING, null, null, Square.name(reply.to()), victim.type(), lost);
        }
        Theme theme = firstOf(themes, REPLY_TACTICS);
        if (theme != null) return new Finding(ReasonCode.ALLOWED_TACTIC, theme, null, null, null, lost);
        return new Finding(ReasonCode.LOST_MATERIAL, null, null, null, null, lost);
    }

    /** 대국 분석에서 쓰는 감지 결과: 채점과 같은 감지기에서 의미 없는 폰 핀만 뺀다 (TacticDetector.createsMeaningfulPin). */
    private List<Theme> themes(Board before, Move move) {
        List<Theme> found = new ArrayList<>(tactics.detect(before, move));
        if (found.contains(Theme.PIN) && !tactics.createsMeaningfulPin(before, move)) found.remove(Theme.PIN);
        return found;
    }

    private static Theme firstOf(List<Theme> found, List<Theme> order) {
        for (Theme t : order) {
            if (found.contains(t)) return t;
        }
        return null;
    }

    // ---------- 문장 ----------

    static final String[] PIECE_NAMES = {"폰", "나이트", "비숍", "룩", "퀸", "킹"};

    static String pieceName(PieceType t) {
        return PIECE_NAMES[t.ordinal()];
    }

    /** 목적격 조사를 붙인 기물 이름: 폰을, 나이트를. */
    static String pieceObject(PieceType t) {
        return pieceName(t) + (t == PieceType.KNIGHT ? "를" : "을");
    }

    public static String themeName(Theme t) {
        return switch (t) {
            case FORK -> "포크";
            case PIN -> "핀";
            case SKEWER -> "스큐어";
            case DISCOVERED_ATTACK -> "디스커버드 어택";
            case HANGING_PIECE -> "공짜 기물 잡기";
            default -> t.name();
        };
    }

    /** 목적격 조사를 붙인 전술 이름: 포크를, 핀을. */
    public static String themeObject(Theme t) {
        return themeName(t) + (t == Theme.PIN || t == Theme.DISCOVERED_ATTACK ? "을" : "를");
    }

    /** 이유 문장. best·reply: 최선수·상대 최선 응수 표기 (SAN, 없으면 UCI). */
    public static String describe(Finding f, Assessment a, String best, String reply) {
        return describe(f, a, best, reply, null);
    }

    /** threat: 위협 수순의 첫 수 표기 (POSITION_THREAT_*에서만 씀). */
    static String describe(Finding f, Assessment a, String best, String reply, String threat) {
        // 형세 변화·더 나은 수는 첫 이유에서만 말한다 (이유가 여럿일 때 되풀이하지 않게)
        boolean main = a.findings().isEmpty() || a.findings().get(0).equals(f);
        String better = main ? " 더 나은 수: " + best + "." : "";
        return switch (f.code()) {
            case STALEMATE -> "이 수로 스테일메이트(무승부)가 됩니다. 상대 킹이 갈 칸이나 상대가 둘 다른 수를 남겨야 합니다.";
            case ALLOWED_MATE -> "이 수 뒤에 상대가 " + reply + "부터 " + f.mateIn() + "수 안에 메이트시킬 수 있습니다.";
            case MISSED_MATE -> best + "부터 " + f.mateIn() + "수 메이트가 있었습니다.";
            case MOVED_INTO_CAPTURE -> "옮긴 기물(" + pieceName(f.piece()) + ")이 " + f.square() + "에서 " + reply
                    + "로 잡힙니다. 수순 끝에 기물 " + f.amount() + "점 손해입니다.";
            case LEFT_HANGING -> f.square() + "의 " + pieceObject(f.piece()) + " 보호 없이 두었습니다. 상대가 " + reply
                    + "로 공짜로 잡습니다 (기물 " + f.amount() + "점 손해).";
            case ALLOWED_TACTIC -> "상대에게 " + themeObject(f.theme()) + " 허용했습니다 (" + reply + "). 수순 끝에 기물 "
                    + f.amount() + "점 손해입니다.";
            case LOST_MATERIAL -> "상대의 " + reply + " 뒤 수순에서 " + (f.evidence() == null ? "기물 " + f.amount() + "점을 잃습니다"
                    : PositionExplainer.losing(f.evidence()) + " (기물 " + f.amount() + "점 손해)") + ". 잡고 잡히는 순서를 끝까지 세어 보세요.";
            case MISSED_TACTIC -> f.theme() == Theme.HANGING_PIECE
                    ? best + "로 보호 없는 기물을 공짜로 잡을 수 있었습니다 (기물 +" + f.amount() + ")."
                    : best + "로 " + themeObject(f.theme()) + " 걸어 기물 " + f.amount() + "점을 얻을 수 있었습니다.";
            case MISSED_MATERIAL -> best + "부터 시작하는 수순으로 " + (f.evidence() == null ? "기물 " + f.amount() + "점을 얻을 수 있었습니다."
                    : PositionExplainer.winning(f.evidence()) + " 있었습니다 (기물 +" + f.amount() + ").");
            case POSITION_THREAT_ALLOWED -> "상대의 최선 응수 " + reply + "에는 위협이 있습니다" + (main ? change(a) : "") + ": 그냥 두면 다음에 " + threat
                    + "부터 " + PositionExplainer.goal(f.evidence()) + "입니다." + better;
            case POSITION_THREAT_MISSED -> "더 나은 수 " + best + "에는 위협이 있습니다" + (main ? change(a) : "") + ": 상대가 그냥 두면 다음에 " + threat
                    + "부터 " + PositionExplainer.goal(f.evidence()) + "입니다.";
            case POSITION_PAWN_LOST -> "상대의 최선 응수 " + reply + " 뒤 수순에서 " + PositionExplainer.losing(f.evidence())
                    + (main ? change(a) : "") + "." + better;
            case POSITION_PAWN_MISSED -> best + "부터 시작하는 수순으로 " + PositionExplainer.winning(f.evidence()) + " 있었습니다"
                    + (main ? change(a) : "") + ".";
            case POSITION_CASTLING_LOST -> "이 수 뒤 수순에서 내 킹이 캐슬링하지 못하고 움직입니다" + change(a) + ". 킹을 먼저 안전하게 하는 수를 찾아보세요. 더 나은 수: " + best + ".";
            case POSITION_CASTLING_DENIED -> "상대 킹을 캐슬링 전에 움직이게 할 기회를 놓쳤습니다" + change(a) + ". 더 나은 수: " + best + ".";
            case POSITION_TRADE -> {
                PieceType theirs = f.evidence().gained().keySet().iterator().next();
                yield f.square() + "에서 내 " + pieceName(f.piece()) + (f.piece() == PieceType.KNIGHT ? "와" : "과") + " 상대 " + pieceObject(theirs)
                        + " 맞바꾸게 됩니다" + change(a) + ". 값이 같아도 교환 뒤 형세가 나빠질 수 있습니다. 더 나은 수: " + best + ".";
            }
            case POSITION_CENTER_PUSH -> "중앙 폰을 " + f.square() + "로 밀 때를 놓쳤습니다" + change(a) + ". 더 나은 수: " + best + ".";
            case POSITION_CENTER_ALLOWED -> "상대가 중앙 폰을 " + f.square() + "로 밀게 해 줬습니다" + change(a) + ". 상대의 최선 응수가 " + reply + "입니다. 더 나은 수: " + best + ".";
            case POSITION_DEVELOPMENT -> (f.piece() == PieceType.KING ? "캐슬링할" : "아직 제자리에 있는 " + pieceObject(f.piece()) + " 낼")
                    + " 때였습니다" + change(a) + ". 더 나은 수: " + best + ".";
            case POSITION_ROOK_FILE -> "룩을 내 폰이 없는 줄로 옮길 때를 놓쳤습니다" + change(a) + ". 더 나은 수: 룩을 " + f.square() + "로 옮기는 " + best + ".";
            case WINNING_AVOIDED_TRADE -> "기물이 앞서는데 " + pieceName(f.piece()) + " 교환(" + best + ")을 피했습니다. "
                    + "앞설 때는 기물을 바꿀수록 상대의 반격 수단이 줄어듭니다.";
            case WINNING_GREED -> pieceObject(f.piece()) + " 더 잡으러 가다 우세를 줄였습니다. 이미 이기고 있으면 더 얻는 것보다 "
                    + "지키는 것이 먼저입니다. 더 나은 수: " + best + ".";
            case WINNING_CHECK -> "체크를 걸었지만 우세가 줄었습니다. 체크는 상대 킹을 더 안전한 칸으로 보내거나 기물을 바꿔 줄 수 있습니다 — "
                    + "체크 뒤 상대의 응수까지 보고 두세요. 더 나은 수: " + best + ".";
            case WINNING_COUNTERPLAY -> "이기는 형세에서 상대에게 반격을 줬습니다: " + reply + " 체크가 들어옵니다. "
                    + "이길 때는 상대의 체크부터 막으세요. 더 나은 수: " + best + ".";
            case WINNING_ENDGAME -> "이기는 엔드게임에서 " + best + (f.piece() == PieceType.KING ? "(킹 전진)" : "(통과한 폰 전진)")
                    + "이 더 좋았습니다. 엔드게임에서는 킹을 앞으로 내고 통과한 폰을 밀어 주세요.";
            case WINNING_SLIP -> "이기는 형세에서 우세를 줄였습니다"
                    + (band(a.best()).equals(band(a.played())) ? "" : " (" + band(a.best()) + " → " + band(a.played()) + ")")
                    + ". 이길 때일수록 가장 단순하고 안전한 수를 고르세요. 더 나은 수: "
                    + (f.piece() != null ? pieceObject(f.piece()) + " 잡는 " : "") + best + ".";
            case POSITION_KING_ACTIVITY -> "엔드게임에서 킹을 움직일 때를 놓쳤습니다" + change(a) + ". 더 나은 수: 킹을 " + f.square()
                    + " 칸으로 옮기는 " + best + ". 기물이 줄면 킹 이동도 늘 후보 수에 넣으세요.";
            case POSITION_KING_SQUARE -> "킹을 옮길 칸을 잘못 골랐습니다" + change(a) + ". 더 나은 수: 킹을 " + f.square() + " 칸으로 옮기는 "
                    + best + ". 킹을 옮기기 전에 그 칸에서 상대의 체크·폰 전진을 받지 않는지, 어느 폰을 잡거나 지키러 가는지 보세요.";
            case POSITION_PASSER_PUSH -> "통과한 폰을 밀 때를 놓쳤습니다" + change(a) + ". 더 나은 수: " + f.square() + " 폰을 미는 " + best
                    + ". 통과한 폰은 막히기 전에 밀어야 힘이 됩니다.";
            case POSITION_PASSER_STOP -> "이 수 뒤 상대가 " + f.square() + "의 통과한 폰을 밉니다(" + reply + ")" + change(a)
                    + ". 상대의 통과한 폰은 일찍 막으세요. 더 나은 수: " + best + ".";
            case POSITION_CHECK -> "둔 뒤 상대의 최선 응수는 " + reply + " 체크입니다" + change(a)
                    + ". 수를 두기 전에 상대가 둘 수 있는 체크부터 확인하세요. 더 나은 수: " + best + ".";
            case POSITION_RECAPTURE -> f.square() + "의 기물은 다른 기물로 잡는 것이 나았습니다" + change(a) + ". 더 나은 수: "
                    + pieceName(f.piece()) + (f.piece() == PieceType.KNIGHT ? "로" : "으로") + " 잡는 " + best
                    + ". 같은 칸을 잡을 기물이 여럿이면 어느 기물이 빠져도 되는지, 폰 구조가 어떻게 되는지 비교하세요.";
            case POSITION -> {
                String from = band(a.best()), to = band(a.played());
                String change = from.equals(to) ? from + " 안에서 평가가 더 떨어집니다."
                        : from + "에서 " + to + "로 바뀝니다.";
                yield change + (a.playedGain() >= 0 ? " 기물을 바로 잃는 수는 아닙니다. " : " ") + (f.piece() == null ? "더 나은 수: " + best + "."
                        : f.amount() != null ? "더 나은 수: " + best + " (" + pieceName(f.piece()) + " 교환)."
                        : "더 나은 수: " + pieceObject(f.piece()) + " 잡는 " + best + ".")
                        + (reply == null ? "" : " 둔 뒤 상대의 최선 응수는 " + reply + "입니다 — 그 수가 무엇을 노리는지 보세요.");
            }
        };
    }
}
