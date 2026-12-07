package com.chesspuzzle.web;

import com.chesspuzzle.grading.GradeRequest;
import com.chesspuzzle.grading.GradeResponse;
import com.chesspuzzle.grading.GradingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class GradeController {
    private final GradingService grading;

    public GradeController(GradingService grading) {
        this.grading = grading;
    }

    @PostMapping("/grade")
    public GradeResponse grade(@Valid @RequestBody GradeRequest request) {
        return grading.grade(request);
    }
}
