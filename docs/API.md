# API 형식 (초안 — 구현하며 확정)

## 공통 표기
- 포지션: FEN
- 수: UCI 표기 (`e2e4`, 프로모션은 `e7e8q`)
- 평가값: `"M3"`(3수 메이트, 음수면 당하는 쪽) 또는 `"+2.50"`(폰 단위, 백 기준)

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
  "playedEval": "M1",
  "bestMove": "d1d8",
  "bestEval": "M1",
  "acceptedMoves": ["d1d8", "b2b8"],   // 정답으로 인정되는 수 전부
  "materialGain": null,          // WIN_MATERIAL일 때 득실 (폰=1 기준)
  "themesFound": [],             // 둔 수에서 감지된 전술
  "opponentReply": null,         // 퍼즐이 이어지면 엔진의 응수 (UCI)
  "puzzleFinished": true,
  "feedback": "정답입니다. 다른 정답: Qb8#"
}
```

## 에러
- 400: 잘못된 FEN / 불법 수
- 503: 엔진 사용 불가 (풀이 모두 사용 중 등)

## 미정
- BEST 목표의 허용 평가값 차이
- WIN_MATERIAL의 "같은 수준" 기준 (득실 차이 몇 점까지 인정)
- 분석 시간 (기본 1초, MATE는 더 길게?)
