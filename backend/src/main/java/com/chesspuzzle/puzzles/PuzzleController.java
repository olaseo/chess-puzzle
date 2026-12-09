package com.chesspuzzle.puzzles;

import com.chesspuzzle.grading.Theme;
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

    @GetMapping("/random")
    public PracticePuzzle random(@RequestParam Theme theme,
                                 @RequestParam(required = false) Integer minRating,
                                 @RequestParam(required = false) Integer maxRating,
                                 @RequestParam(required = false) String exclude) {
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new InvalidPuzzleQueryException("minRating(" + minRating + ")이 maxRating(" + maxRating + ")보다 큽니다");
        }
        List<String> ex = exclude == null ? List.of()
                : Arrays.stream(exclude.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return library.random(theme, minRating, maxRating, ex);
    }

    @GetMapping("/{id}")
    public PracticePuzzle byId(@PathVariable String id, @RequestParam Theme theme) {
        return library.byId(theme, id);
    }
}
