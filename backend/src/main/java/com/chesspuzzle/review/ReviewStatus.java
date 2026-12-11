package com.chesspuzzle.review;

/**
 * 분석 작업 상태. status: QUEUED·RUNNING·DONE·FAILED·CANCELLED. done/total: 분석한 포지션 수.
 * quick: 빠른 분석인가. cached: 저장해 둔 엔진 분석을 써서 엔진을 돌리지 않았는가.
 * result는 DONE일 때만, error·message는 FAILED일 때만.
 */
public record ReviewStatus(String id, String status, int done, int total, boolean quick, boolean cached,
                           ReviewResult result, String error, String message) {
}
