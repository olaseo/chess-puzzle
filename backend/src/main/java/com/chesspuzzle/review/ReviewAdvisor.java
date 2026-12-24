package com.chesspuzzle.review;

import com.chesspuzzle.grading.Theme;
import com.chesspuzzle.review.ReviewResult.Advice;
import com.chesspuzzle.review.ReviewResult.MoveReview;
import com.chesspuzzle.review.ReviewResult.Reason;
import com.chesspuzzle.review.ReviewResult.SideSummary;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 한쪽의 실수를 유형별로 세어 "무엇을 고쳐야 하는지" 충고를 만든다 (규칙 기반, 엔진·AI 문장 생성 없음).
 * 실수·블런더의 이유만 센다. 부정확한 수는 개수만 요약에 들어간다. 근거: docs/DECISIONS.md "대국 분석".
 */
public final class ReviewAdvisor {
    /** 충고 하나에 보여 주는 예시 수 개수. */
    static final int MAX_EXAMPLES = 3;
    /** 여러 대국 요약의 충고 하나에 보여 주는 예시 수 개수. */
    static final int MAX_COMBINED_EXAMPLES = 6;
    /** 실수·블런더가 이 이상이고 그 절반 넘게 한 단계에 몰리면 단계 충고를 붙인다. */
    static final int PHASE_MIN_ERRORS = 3;

    private ReviewAdvisor() {
    }

    public static SideSummary summarize(List<MoveReview> all, String color) {
        return summarize(all, color, false);
    }

    /** standardStart: 표준 시작 포지션에서 시작한 대국인가 (오프닝 원칙 총평은 그때만). */
    public static SideSummary summarize(List<MoveReview> all, String color, boolean standardStart) {
        List<MoveReview> mine = all.stream().filter(m -> m.color().equals(color)).toList();
        int inaccuracies = count(mine, Judgment.INACCURACY);
        int mistakes = count(mine, Judgment.MISTAKE);
        int blunders = count(mine, Judgment.BLUNDER);
        double avg = mine.isEmpty() ? 0.0 : round1(mine.stream().mapToDouble(MoveReview::loss).sum() / mine.size());
        return new SideSummary(mine.size(), inaccuracies, mistakes, blunders, avg, advice(mine),
                ReviewOverview.build(all, color, standardStart));
    }

    private static int count(List<MoveReview> moves, Judgment j) {
        return (int) moves.stream().filter(m -> m.judgment() == j).count();
    }

    static List<Advice> advice(List<MoveReview> mine) {
        return raw(mine.stream().map(m -> new Entry(m, 0)).toList()).stream()
                .map(r -> new Advice(r.key(), r.count(), r.text(),
                        r.examples().stream().limit(MAX_EXAMPLES).map(e -> label(e.move())).toList(), r.practice()))
                .toList();
    }

    /** 수 하나와 그 수가 나온 대국 번호 (여러 대국을 묶을 때, 0부터). */
    record Entry(MoveReview move, int game) {
    }

    /** 충고 하나 (예시는 자르기 전 전체). */
    record Raw(String key, int count, String text, List<Entry> examples, String practice) {
    }

    /**
     * 여러 대국에서 한 사람이 둔 수를 묶어 요약한다. sides: 대국마다 (분석 결과, 그 사람의 색 "w"/"b", 분석 id).
     * 충고 규칙은 한 대국과 같고, 예시는 어느 대국의 몇 번째 수인지 함께 준다.
     */
    public static ReviewSummary combine(List<ReviewSummary.Side> sides) {
        return combine(sides, Map.of());
    }

    /** lessonsDone: 커리큘럼 단계 → 읽은 개념 카드 수 (대시보드의 커리큘럼 판정에 쓴다). */
    public static ReviewSummary combine(List<ReviewSummary.Side> sides, Map<String, Integer> lessonsDone) {
        List<Entry> all = new ArrayList<>();
        List<ReviewSummary.GameRow> rows = new ArrayList<>();
        for (int g = 0; g < sides.size(); g++) {
            ReviewSummary.Side side = sides.get(g);
            SideSummary one = summarize(side.result().moves(), side.color());
            rows.add(new ReviewSummary.GameRow(g, side.id(), side.color(), one.moves(), one.inaccuracies(),
                    one.mistakes(), one.blunders(), one.avgLoss()));
            final int game = g;
            side.result().moves().stream().filter(m -> m.color().equals(side.color()))
                    .forEach(m -> all.add(new Entry(m, game)));
        }
        List<MoveReview> moves = all.stream().map(Entry::move).toList();
        double avg = moves.isEmpty() ? 0.0 : round1(moves.stream().mapToDouble(MoveReview::loss).sum() / moves.size());
        List<ReviewSummary.CombinedAdvice> advice = raw(all).stream()
                .map(r -> new ReviewSummary.CombinedAdvice(r.key(), r.count(), r.text(),
                        r.examples().stream().limit(MAX_COMBINED_EXAMPLES)
                                .map(e -> new ReviewSummary.Ref(e.game(), e.move().ply(), label(e.move()))).toList(),
                        r.practice()))
                .toList();
        return new ReviewSummary(sides.size(), moves.size(), count(moves, Judgment.INACCURACY),
                count(moves, Judgment.MISTAKE), count(moves, Judgment.BLUNDER), avg, advice, List.copyOf(rows),
                ReviewDashboard.build(sides, lessonsDone));
    }

    static List<Raw> raw(List<Entry> mine) {
        List<Entry> errors = mine.stream()
                .filter(e -> e.move().judgment() == Judgment.MISTAKE || e.move().judgment() == Judgment.BLUNDER).toList();
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry e : errors) {
            for (Reason r : e.move().reasons()) {
                groups.computeIfAbsent(key(r), k -> new ArrayList<>()).add(e);
            }
        }
        List<Raw> out = new ArrayList<>();
        groups.forEach((key, examples) -> out.add(new Raw(key, examples.size(), text(key, examples.size()),
                List.copyOf(examples), practice(key))));
        out.sort(Comparator.comparingInt(Raw::count).reversed());   // 안정 정렬: 같은 수면 먼저 나온 유형이 앞

        Raw phase = phaseAdvice(errors);
        if (phase != null) out.add(phase);
        if (out.isEmpty()) {
            boolean clean = mine.stream().noneMatch(e -> e.move().judgment() != null);
            out.add(new Raw("NONE", 0, clean
                    ? "눈에 띄는 실수가 없습니다."
                    : "큰 실수(실수·블런더)는 없습니다. 부정확한 수에서 엔진의 더 나은 수를 비교해 보세요.", List.of(), null));
        }
        return List.copyOf(out);
    }

    /** 유형 키: 같은 버릇으로 볼 것끼리 묶는다. */
    static String key(Reason r) {
        return switch (r.code()) {
            case MOVED_INTO_CAPTURE, LEFT_HANGING -> "HANGING";
            case ALLOWED_TACTIC -> "ALLOWED_" + r.theme();
            case MISSED_TACTIC -> "MISSED_" + r.theme();
            default -> r.code().name();
        };
    }

    static String label(MoveReview m) {
        return m.moveNumber() + (m.color().equals("w") ? ". " : "… ") + m.san();
    }

    private static String text(String key, int n) {
        if (key.startsWith("ALLOWED_") && !key.equals("ALLOWED_MATE")) {
            Theme t = Theme.valueOf(key.substring("ALLOWED_".length()));
            return "상대의 " + ReviewJudge.themeObject(t) + " " + n + "번 허용했습니다. 수를 두기 전에 상대의 다음 수 중 체크·잡기·위협을 먼저 찾아보세요. "
                    + allowedHint(t);
        }
        if (key.startsWith("MISSED_") && !key.equals("MISSED_MATE") && !key.equals("MISSED_MATERIAL")) {
            Theme t = Theme.valueOf(key.substring("MISSED_".length()));
            return ReviewJudge.themeName(t) + " 기회를 " + n + "번 놓쳤습니다. 내 차례마다 체크·잡기·위협 순서로 후보 수를 먼저 살펴보세요.";
        }
        return switch (key) {
            case "HANGING" -> "기물을 그냥 내준 수가 " + n + "번입니다. 수를 두기 전에 ① 옮길 칸을 상대가 잡을 수 있는지 "
                    + "② 그 기물이 떠나면 보호를 잃는 기물이 없는지 확인하세요.";
            case "ALLOWED_MATE" -> "메이트를 허용한 수가 " + n + "번입니다. 내 킹 주변에 상대의 체크가 이어지는지, 킹이 달아날 칸이 있는지 먼저 확인하세요.";
            case "MISSED_MATE" -> "메이트를 " + n + "번 놓쳤습니다. 상대 킹이 몰려 있을 때는 체크가 되는 수를 모두 끝까지 읽어 보세요.";
            case "LOST_MATERIAL" -> "교환 계산에서 기물을 잃은 수가 " + n + "번입니다. 한 칸에서 잡고 잡히는 순서를 끝까지 세고, 싼 기물부터 잡는지 확인하세요.";
            case "MISSED_MATERIAL" -> "기물을 얻을 기회를 " + n + "번 놓쳤습니다. 내 차례마다 체크·잡기·위협 순서로 후보 수를 먼저 살펴보세요.";
            case "STALEMATE" -> "이기던 판을 스테일메이트로 만든 수가 " + n + "번입니다. 상대에게 킹 말고 둘 수가 없을 때는 킹이 갈 칸을 남겼는지 확인하세요.";
            case "WINNING_COUNTERPLAY" -> "이기는 형세에서 상대에게 반격을 준 수가 " + n + "번입니다. 이길 때는 수를 두기 전에 상대의 체크를 먼저 찾아 그것부터 막으세요.";
            case "WINNING_CHECK" -> "이기는 형세에서 필요 없는 체크로 우세를 줄인 수가 " + n + "번입니다. 체크는 그 뒤 상대의 응수까지 읽고, 얻는 것이 있을 때만 거세요.";
            case "WINNING_AVOIDED_TRADE" -> "기물이 앞서는데 교환을 피한 수가 " + n + "번입니다. 앞설 때는 기물을 바꿀수록(폰은 남기고) 이기기 쉬워집니다.";
            case "WINNING_GREED" -> "이기는 형세에서 더 잡으러 가다 우세를 줄인 수가 " + n + "번입니다. 이미 이기고 있으면 더 얻는 것보다 내 킹과 기물을 안전하게 하는 수가 먼저입니다.";
            case "WINNING_ENDGAME" -> "이기는 엔드게임에서 킹이나 통과한 폰을 전진시키지 않은 수가 " + n + "번입니다. 엔드게임에서는 킹이 가장 센 기물입니다 — 킹을 앞으로 내고 통과한 폰을 미세요.";
            case "WINNING_SLIP" -> "이기는 형세에서 우세를 줄인 수가 " + n + "번입니다. 이길 때일수록 서두르지 말고 가장 단순한 수를 고르세요. 해당 수에서 \"마무리 연습\"으로 직접 끝까지 둬 보세요.";
            case "POSITION_KING_ACTIVITY" -> "엔드게임에서 킹을 움직여야 할 때를 놓친 수가 " + n + "번입니다. 기물이 줄면 매 수마다 킹 이동도 후보 수에 넣으세요.";
            case "POSITION_KING_SQUARE" -> "엔드게임에서 킹을 옮길 칸을 잘못 고른 수가 " + n + "번입니다. 킹을 옮기기 전에 그 칸에서 상대의 체크를 받지 않는지, 어느 폰을 잡거나 지키러 가는지 먼저 정하세요.";
            case "POSITION_PASSER_PUSH" -> "통과한 폰을 밀 때를 놓친 수가 " + n + "번입니다. 내 통과한 폰이 있으면 매 수마다 밀 수 있는지 먼저 보세요.";
            case "POSITION_PASSER_STOP" -> "상대의 통과한 폰을 내버려 둔 수가 " + n + "번입니다. 상대 통과한 폰의 앞 칸은 기물이나 킹으로 일찍 막으세요.";
            case "POSITION_CHECK" -> "둔 뒤 상대의 최선 응수가 체크였던 수가 " + n + "번입니다. 수를 두기 전에 상대가 둘 수 있는 체크를 모두 찾아보세요.";
            case "POSITION_RECAPTURE" -> "같은 칸을 잡을 기물을 잘못 고른 수가 " + n + "번입니다. 잡기 전에 어느 기물로 잡아야 킹 안전과 폰 구조가 나은지 비교하세요.";
            case "POSITION_THREAT_ALLOWED" -> "상대의 조용한 수에 담긴 위협을 못 본 수가 " + n + "번입니다. 잡거나 체크하는 수가 아니어도, 상대가 한 수 더 두면 무엇을 잡는지 물어보세요.";
            case "POSITION_THREAT_MISSED" -> "위협을 만드는 조용한 수를 놓친 것이 " + n + "번입니다. 바로 잡는 수가 없으면, 다음 수에 잡겠다고 위협하는 수를 후보에 넣으세요.";
            case "POSITION_PAWN_LOST" -> "폰 하나 값만큼 손해 본 수가 " + n + "번입니다. 수를 두기 전에 지키던 폰이 풀리지 않는지, 바꾼 뒤 폰 수가 맞는지 세어 보세요.";
            case "POSITION_PAWN_MISSED" -> "폰 하나 값을 더 얻을 기회를 놓친 수가 " + n + "번입니다. 보호 없는 상대 폰도 매 수마다 확인하세요.";
            case "POSITION_CASTLING_LOST" -> "캐슬링 전에 킹이 움직이게 된 수가 " + n + "번입니다. 오프닝에서는 중앙이 열리기 전에 캐슬링할 길부터 만드세요.";
            case "POSITION_CASTLING_DENIED" -> "상대의 캐슬링을 막을 기회를 놓친 수가 " + n + "번입니다. 상대 킹이 아직 가운데 있으면 체크와 줄을 여는 수를 먼저 보세요.";
            case "POSITION_TRADE" -> "교환을 잘못 고른 수가 " + n + "번입니다. 바꾸기 전에 남는 기물이 어느 쪽이 더 활발한지 비교하세요.";
            case "POSITION_CENTER_PUSH" -> "중앙 폰을 밀 때를 놓친 수가 " + n + "번입니다. d·e 폰을 밀 수 있는지 매 수마다 후보에 넣으세요.";
            case "POSITION_CENTER_ALLOWED" -> "상대의 중앙 폰 전진을 내준 수가 " + n + "번입니다. 상대가 d·e 폰을 밀면 어떻게 되는지 먼저 확인하세요.";
            case "POSITION_DEVELOPMENT" -> "전개를 미룬 수가 " + n + "번입니다. 오프닝에서는 제자리에 있는 나이트·비숍을 내고 캐슬링하는 수를 먼저 보세요.";
            case "POSITION_ROOK_FILE" -> "룩을 쓸 줄을 놓친 수가 " + n + "번입니다. 내 폰이 없는 줄이 있으면 룩을 그 줄로 옮길 수 있는지 보세요.";
            case "POSITION" -> "전술이 아닌 형세 판단 실수가 " + n + "번입니다. 해당 수에서 엔진의 더 나은 수와, 둔 뒤 상대의 최선 응수가 무엇을 노리는지 비교해 보세요.";
            default -> key + " " + n + "번";
        };
    }

    private static String allowedHint(Theme t) {
        return switch (t) {
            case FORK -> "킹·퀸·룩이 상대 나이트나 폰 한 수에 함께 공격받는 칸에 있지 않은지 보세요.";
            case PIN -> "킹이나 퀸과 같은 줄에 내 기물이 하나만 끼어 있지 않은지 보세요.";
            case SKEWER -> "킹·퀸이 다른 내 기물과 같은 줄에 서 있지 않은지 보세요.";
            case DISCOVERED_ATTACK -> "상대 기물이 비키면 열리는 줄(상대 룩·비숍·퀸 뒤)에 내 기물이 있지 않은지 보세요.";
            default -> "";
        };
    }

    /** 이 유형을 연습할 테마 연습 종류 (PracticeKind 이름). */
    private static String practice(String key) {
        if (key.startsWith("POSITION") || key.startsWith("WINNING")) return null;
        return switch (key) {
            case "HANGING" -> "HANGING_PIECE";
            case "MISSED_MATE", "ALLOWED_MATE" -> "MATE";
            case "MISSED_MATERIAL", "LOST_MATERIAL", "STALEMATE" -> null;
            default -> key.substring(key.indexOf('_') + 1);   // ALLOWED_FORK·MISSED_PIN → FORK·PIN
        };
    }

    private static Raw phaseAdvice(List<Entry> errors) {
        if (errors.size() < PHASE_MIN_ERRORS) return null;
        Map<Phase, List<Entry>> byPhase = new EnumMap<>(Phase.class);
        for (Entry e : errors) byPhase.computeIfAbsent(e.move().phase(), p -> new ArrayList<>()).add(e);
        for (Map.Entry<Phase, List<Entry>> e : byPhase.entrySet()) {
            int n = e.getValue().size();
            if (n * 2 <= errors.size()) continue;
            String text = switch (e.getKey()) {
                case OPENING -> "실수·블런더 " + errors.size() + "개 중 " + n + "개가 오프닝(10수 이내)에서 나왔습니다. 기물 전개와 캐슬링을 먼저 끝내고, 같은 기물을 여러 번 움직이지 않는지 보세요.";
                case MIDDLEGAME -> "실수·블런더 " + errors.size() + "개 중 " + n + "개가 미들게임에서 나왔습니다. 위의 유형별 충고를 수를 두기 전 확인 순서로 써 보세요.";
                case ENDGAME -> "실수·블런더 " + errors.size() + "개 중 " + n + "개가 엔드게임에서 나왔습니다. 킹을 적극적으로 쓰고, 통과한 폰과 상대 킹의 거리를 세어 보세요.";
            };
            return new Raw("PHASE_" + e.getKey(), n, text, List.copyOf(e.getValue()), null);
        }
        return null;
    }

    static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
