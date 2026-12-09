package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Goal;
import com.chesspuzzle.grading.Theme;

import java.util.List;

/**
 * 테마 연습 퍼즐 1개 (Lichess 퍼즐 DB, CC0). 응답 형식은 docs/API.md "GET /api/puzzles/random".
 *
 * @param kind              연습 종류 (요청한 theme 쿼리 값)
 * @param theme             첫 수 채점 요청의 theme. 메이트 연습(kind=MATE)이면 null
 * @param fen               Lichess FEN = 상대 첫 수 전 포지션
 * @param opponentFirstMove 화면이 자동으로 두는 상대 첫 수 (UCI)
 * @param solution          상대 첫 수 뒤 Lichess 정답 수순 (UCI, 내 수로 시작·끝)
 * @param goal              첫 채점 요청의 goal (MATE | WIN_MATERIAL)
 * @param mateIn            goal=MATE일 때 내 수 개수, 아니면 null
 */
public record PracticePuzzle(
        String id,
        PracticeKind kind,
        Theme theme,
        String fen,
        String opponentFirstMove,
        List<String> solution,
        int rating,
        Goal goal,
        Integer mateIn,
        List<String> lichessThemes,
        String puzzleUrl,
        String gameUrl) {
}
