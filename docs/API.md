# API 형식 (POST /api/grade 구현됨 — backend/, 웹 UI는 같은 서버의 / 에서 사용)

## 공통 표기
- 포지션: FEN
- 수: UCI 표기 (`e2e4`, 프로모션은 `e7e8q`)
- 평가값: 항상 백 기준. `"M3"`(백이 3수 메이트), `"M-3"`(흑이 3수 메이트), `"+2.50"`(폰 단위)
- 메이트 수는 방금 둔 수를 포함해 센다 (즉시 메이트 = `"M1"`)

## POST /api/grade — 한 수 채점

요청
```json
{
  "fen": "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1",
  "move": "d1d8",
  "goal": "MATE",       // MATE | WIN_MATERIAL | BEST, 생략 시 엔진이 추정
  "mateIn": 2,          // goal=MATE일 때 남은 수 (선택)
  "theme": "FORK"       // 선택: 연습 목표 전술 (FORK | PIN | SKEWER | DISCOVERED_ATTACK | HANGING_PIECE)
}
```

응답
```json
{
  "verdict": "CORRECT",          // CORRECT | ACCEPTED | WRONG
  "goal": "MATE",                // 실제 적용된 목표 (추정 포함)
  "mateIn": 2,                   // MATE일 때 적용된 제한 수 (요청값, 없으면 엔진 최단 메이트)
  "playedEval": "M1",
  "bestMove": "d1d8",
  "bestEval": "M1",
  "acceptedMoves": ["d1d8", "b2b8"],   // 정답으로 인정되는 수 전부
  "materialGain": null,          // WIN_MATERIAL일 때 둔 수의 득실 (폰=1 기준)
  "bestMaterialGain": null,      // WIN_MATERIAL일 때 최선수의 득실
  "themesFound": [],             // 둔 수에서 감지된 전술
  "opponentReply": null,         // MATE 퍼즐이 이어지면 엔진의 응수 (UCI). 다음 요청은 응수 반영 FEN + mateIn-1
  "puzzleFinished": true,        // WRONG이거나 메이트 완료, MATE 외 목표면 true
  "feedback": "정답입니다. 다른 정답: Qb8#"   // 사람이 읽는 문장. 문장 속 수는 SAN (수 필드들은 UCI)
}
```

## 판정 규칙 (구현값, 이유는 DECISIONS.md)
| goal | 결과 OK (WRONG 아님) | CORRECT 조건 |
|---|---|---|
| MATE | 둔 뒤 mateIn 이내 메이트 유지 | 결과 OK면 메이트 방법 무관 |
| WIN_MATERIAL | 득실 ≥ max(2, 최선 득실 − 3), 또는 메이트 | 최선수이거나 득실 ≥ 최선 − 1 |
| BEST | 최선과 50cp 이내 (최선이 메이트면 메이트 유지) | 결과 OK |
- theme 지정 + 감지 지원(FORK, PIN) + 미사용 → CORRECT 대신 ACCEPTED. 감지 미지원 theme(SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)은 판정에 반영 안 함(feedback에 안내).
- theme 감지 기준 (둔 수 직후 포지션만 봄):
  - FORK: 움직인 기물이 상대의 가치 있는 목표(킹 / 더 비싼 기물 / 보호 없는 기물, 폰 제외) 2개 이상 공격
  - PIN: 둔 수가 핀을 새로 만듦 — 내 B/R/Q가 상대 기물을 공격하고 같은 줄 바로 뒤에 상대 킹(절대 핀) 또는 더 비싼 기물(상대 핀). 이미 있던 핀 유지는 제외
- goal 생략 시: 최선이 메이트 → MATE, 최선 득실 ≥ 2 → WIN_MATERIAL, 그 외 BEST.
- WIN_MATERIAL인데 엔진이 득실 ≥ 2 수를 못 찾으면 BEST로 채점.
- acceptedMoves는 MultiPV 상위 5개 후보 중 결과 OK인 수 + 둔 수(OK일 때). 후보 밖의 다른 정답은 빠질 수 있음.

## 에러
형식: `{"error": "INVALID_FEN", "message": "..."}`
- 400 `INVALID_FEN`: FEN 형식 오류, 킹 수, 폰 위치, 캐슬링/앙파상 불일치, 차례 아닌 쪽이 체크, 둘 수 있는 수 없음
- 400 `ILLEGAL_MOVE`: UCI 형식 아님 / 불법 수 (프로모션은 `e7e8q`처럼 기물 필수)
- 400 `BAD_REQUEST`: 필수 필드 누락, JSON 오류, mateIn 범위(1~10) 밖
- 503 `ENGINE_UNAVAILABLE`: 풀이 3초 안에 비지 않음, Stockfish 실행 실패/응답 없음

## 미정
- 분석 시간: 현재 모든 분석 1초(설정 `engine.analysis-time-ms`). 긴 메이트에서 흔들림 여부는 실제 퍼즐로 검증 필요
- 응답 시간: 루트 분석 1초 + 둔 뒤 분석 1초 ≈ 2초+
