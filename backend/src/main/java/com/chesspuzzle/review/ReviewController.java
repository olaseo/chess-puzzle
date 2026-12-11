package com.chesspuzzle.review;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 대국 분석: POST /api/review (작업 시작) → GET /api/review/{id} (진행률·결과) — 형식은 docs/API.md */
@RestController
@RequestMapping("/api/review")
public class ReviewController {
    private final ReviewService service;

    public ReviewController(ReviewService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ReviewStatus> start(@Valid @RequestBody ReviewRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(service.start(request));
    }

    @PostMapping("/summary")
    public ReviewSummary summary(@Valid @RequestBody ReviewSummaryRequest request) {
        return service.summarize(request);
    }

    @GetMapping("/{id}")
    public ReviewStatus status(@PathVariable String id) {
        return service.status(id);
    }

    @DeleteMapping("/{id}")
    public ReviewStatus cancel(@PathVariable String id) {
        return service.cancel(id);
    }
}
