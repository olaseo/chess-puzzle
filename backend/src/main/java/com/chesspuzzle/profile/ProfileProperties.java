package com.chesspuzzle.profile;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** dir: 내 기록(대시보드 스냅샷·읽은 개념 카드·훈련 기록)을 저장하는 폴더 (비우면 저장 안 함). maxBytes: 저장할 수 있는 최대 크기. */
@ConfigurationProperties(prefix = "profile")
public record ProfileProperties(String dir, int maxBytes) {
}
