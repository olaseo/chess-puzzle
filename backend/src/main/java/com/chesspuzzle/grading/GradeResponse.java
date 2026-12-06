package com.chesspuzzle.grading;

import java.util.List;

public record GradeResponse(
        Verdict verdict,
        Goal goal,
        Integer mateIn,
        String playedEval,
        String bestMove,
        String bestEval,
        List<String> acceptedMoves,
        Integer materialGain,
        Integer bestMaterialGain,
        List<Theme> themesFound,
        String opponentReply,
        boolean puzzleFinished,
        String feedback) {
}
