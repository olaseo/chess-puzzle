package com.chesspuzzle.puzzles;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/** 테마 연습 퍼즐 (docs/API.md "GET /api/puzzles/random") */
@RestController
@RequestMapping("/api/puzzles")
public class PuzzleController {
    private final PuzzleLibrary library;

    public PuzzleController(PuzzleLibrary library) {
        this.library = library;
    }

    /** 쿼리 theme = 연습 종류(PracticeKind, MATE 포함). 이름은 하위 호환으로 그대로 */
    @GetMapping("/random")
    public PracticePuzzle random(@RequestParam("theme") PracticeKind kind,
                                 @RequestParam(required = false) Integer minRating,
                                 @RequestParam(required = false) Integer maxRating,
                                 @RequestParam(required = false) Integer mateIn,
                                 @RequestParam(required = false) String exclude) {
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new InvalidPuzzleQueryException("minRating(" + minRating + ")이 maxRating(" + maxRating + ")보다 큽니다");
        }
        if (mateIn != null && (mateIn < 1 || mateIn > PuzzleLibrary.MAX_MATE_IN)) {
            throw new InvalidPuzzleQueryException("mateIn은 1~" + PuzzleLibrary.MAX_MATE_IN + "이어야 합니다");
        }
        List<String> ex = exclude == null ? List.of()
                : Arrays.stream(exclude.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return library.random(kind, minRating, maxRating, mateIn, ex);
    }

    @GetMapping("/{id}")
    public PracticePuzzle byId(@PathVariable String id, @RequestParam("theme") PracticeKind kind) {
        return library.byId(kind, id);
    }
}
