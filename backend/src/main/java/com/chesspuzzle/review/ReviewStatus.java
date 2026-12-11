package com.chesspuzzle.review;

/**
 * 분석 작업 상태. status: QUEUED·RUNNING·DONE·FAILED·CANCELLED. done/total: 분석한 포지션 수.
 * result는 DONE일 때만, error·message는 FAILED일 때만.
 */
public record ReviewStatus(String id, String status, int done, int total, ReviewResult result, String error, String message) {
}
