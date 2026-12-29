# API 형식 (POST /api/grade, GET /api/puzzles(테마 연습), POST /api/recognize(중계) — backend/, 웹 UI는 같은 서버의 / 에서 사용. POST /recognize — recognizer/)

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
  "goal": "MATE",       // MATE | WIN_MATERIAL | BEST | CONVERT(우세 지키기 — 생략 시 추정에는 안 나옴), 생략 시 엔진이 추정
  "mateIn": 2,          // goal=MATE일 때 남은 수 (선택)
  "theme": "FORK",      // 선택: 연습 목표 전술 (FORK | PIN | SKEWER | DISCOVERED_ATTACK | HANGING_PIECE)
  "movesLeft": 2        // 선택(1~10): 이 수를 포함해 남은 내 수. MATE 아닌 목표에서 2 이상이면 응수를 주고 이어 감 (테마 연습용)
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
  "opponentReply": null,         // 퍼즐이 이어지면 엔진의 응수 (UCI). MATE: 다음 요청은 응수 반영 FEN + mateIn-1, 그 밖: movesLeft-1
  "puzzleFinished": true,        // WRONG이거나 체크메이트, MATE 외 목표는 movesLeft가 없거나 1이면 true
  "feedback": "정답입니다. 다른 정답: Qb8#"   // 사람이 읽는 문장. 문장 속 수는 SAN (수 필드들은 UCI)
}
```

## GET /api/puzzles/random — 테마 연습 퍼즐 (2026-12-08 추가)
Lichess 퍼즐 DB(CC0)에서 미리 골라 서버에 넣어 둔 퍼즐 중 하나를 무작위로 준다. 고른 기준·출처는 DECISIONS "퍼즐 DB 테마 연습".

요청 (쿼리)
- `theme` (필수): **연습 종류** `FORK` | `PIN` | `SKEWER` | `DISCOVERED_ATTACK` | `HANGING_PIECE` | `MATE` (2026-12-09 `MATE` 추가 — 메이트 연습, Lichess mateIn1~4.
  이름은 하위 호환으로 그대로. `MATE`는 채점 theme이 아님 — 아래 응답 `theme` 참고)
- `minRating`, `maxRating` (선택): Lichess 퍼즐 레이팅 범위(포함). 생략 시 제한 없음. 화면 난이도: ~1199 / 1200–1599 / 1600–1999 / 2000~
- `mateIn` (선택, 2026-12-09 추가): 1~4 — 목표가 그 수의 메이트인 퍼즐만 (화면은 메이트 연습에서 "몇 수 메이트"로 씀). 범위 밖 → 400
- `exclude` (선택): 빼고 고를 퍼즐 id, 쉼표로 구분(최대 50개 — 넘는 것은 무시). 범위 안 퍼즐이 모두 빠지면 무시하고 고름 (방금 푼 퍼즐 반복 줄이기용)

응답 200 (puzzles/fork.json의 실제 퍼즐)
```json
{
  "id": "5lUr3",
  "kind": "FORK",
  "theme": "FORK",
  "fen": "5r2/5qkp/3N1p2/1Q6/8/5PP1/6K1/8 b - - 2 44",
  "opponentFirstMove": "f7e7",
  "solution": ["d6f5", "g7f7", "f5e7"],
  "rating": 935,
  "goal": "WIN_MATERIAL",
  "mateIn": null,
  "lichessThemes": ["crushing", "endgame", "fork", "master", "short"],
  "puzzleUrl": "https://lichess.org/training/5lUr3",
  "gameUrl": "https://lichess.org/game/jYQXRBTU/black#88"
}
```
- `fen`: Lichess FEN 그대로 = **상대 첫 수 전** 포지션. 화면은 이 판에 `opponentFirstMove`(UCI)를 두고 풀이를 시작한다 (그 뒤 포지션이 첫 채점 요청의 `fen`)
- `solution`: 상대 첫 수 **뒤** Lichess 정답 수순 (UCI, 내 수부터 내 수·상대 응수 번갈아, 내 수로 끝남). 풀이 뒤 참고용 — 채점은 `POST /api/grade`가 함 (다른 정답도 인정)
- 이어 두기(2026-12-08 추가): 화면은 첫 요청에 `movesLeft` = 정답 수순의 내 수 개수(MATE 아닌 퍼즐)를 넣고, 이후 요청마다 1씩 줄인다. 상대 응수는 사용자가
  Lichess 수순대로 두는 동안 `solution`의 응수, 벗어나면 채점 응답의 `opponentReply` (DECISIONS "정답 수순 끝까지")
- `goal`·`mateIn`: 첫 채점 요청에 그대로 넣을 값. Lichess `mate` 태그면 `MATE` + 내 수 개수(1~4), 그 밖은 `WIN_MATERIAL`(`mateIn` null)
- `kind` (2026-12-09 추가): 연습 종류 = 요청한 `theme` 쿼리 값. 전술 퍼즐은 `theme`과 같음
- `theme`: 첫 수 채점 요청의 `theme` (이후 수에는 넣지 않음 — 기존 화면 규칙). 이 퍼즐의 Lichess 정답 첫 수는 이 theme으로 CORRECT임이 확인된 것만 들어 있음.
  **메이트 연습(`kind: "MATE"`)은 `null`** — 채점 요청에 theme을 넣지 않고 goal=MATE·mateIn으로만 채점. 메이트 퍼즐은 Lichess 정답 수순 **전체**가 CORRECT이고
  체크메이트로 끝남이 확인된 것만 들어 있음 (DECISIONS "메이트 연습 모드")
- `lichessThemes`: Lichess 태그 원문, `puzzleUrl`·`gameUrl`: 원본 링크 (출처 표기)

## GET /api/puzzles/{id}?theme= — id로 같은 형식 (다시 풀기·검증용)
- `theme` 필수 = 연습 종류 (같은 퍼즐이 여러 종류에 들어 있을 수 있음). 그 종류에 없는 id → 404

에러 (형식은 아래 "에러"와 같음)
- 400 `BAD_REQUEST`: theme 없음·알 수 없는 값, 레이팅·mateIn이 숫자가 아님, minRating > maxRating, mateIn이 1~4 밖
- 404 `PUZZLE_NOT_FOUND`: 그 종류·레이팅 범위(·mateIn)에 퍼즐이 없음, 없는 id

## 판정 규칙 (구현값, 이유는 DECISIONS.md)
| goal | 결과 OK (WRONG 아님) | CORRECT 조건 |
|---|---|---|
| MATE | 둔 뒤 mateIn 이내 메이트 유지 | 결과 OK면 메이트 방법 무관 |
| WIN_MATERIAL | 득실 ≥ max(2, 최선 득실 − 3) **이고 둔 뒤 평가 ≥ 최선 평가 − 150cp**(엔진 최선수·메이트 평가는 이 검사 제외, 2026-12-09 추가), 또는 메이트, **또는 둔 뒤 평가가 최선과 50cp 이내**(메이트 평가 제외, 2026-12-10 추가) | 최선수이거나 득실 ≥ 최선 − 1, 또는 평가가 최선과 50cp 이내 |
| BEST | 엔진 최선수, 또는 최선과 **max(50cp, 최선 평가의 10%)** 이내 (최선이 메이트면 메이트 유지. 2026-12-10: 최선이 +5.00 넘으면 허용이 넓어짐 — +8.00이면 80cp) | 결과 OK |
| CONVERT | 기대 승률 손실(최선 − 둔 수) **< 10%p**, 또는 엔진 최선수 (2026-12-12 추가 — 대국 분석의 마무리 연습) | 손실 **< 5%p** |
- CONVERT는 `movesLeft`와 함께 쓴다: 결과 OK면 `opponentReply`(Stockfish 최선 응수)를 주고 이어 감. 기대 승률은 대국 분석과 같은 곡선·경계(부정확 5·실수 10)
- theme 지정 + 감지 지원(FORK, PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE — 현재 정의된 theme 전부) + 미사용 → CORRECT 대신 ACCEPTED. theme은 결과 축 WRONG을 바꾸지 않음.
- theme 감지 기준 (둔 수 직후 포지션만 봄):
  - FORK: 움직인 기물이 상대의 가치 있는 목표(킹 / 더 비싼 기물 / 보호 없는 기물, 폰 제외) 2개 이상 공격
  - PIN: 둔 수가 핀을 새로 만듦 — 내 B/R/Q가 상대 기물을 공격하고 같은 줄 바로 뒤에 상대 킹(절대 핀) 또는 더 비싼 기물(상대 핀). 이미 있던 핀 유지는 제외
  - SKEWER: 둔 수가 스큐어를 새로 만듦 — 내 B/R/Q가 상대 킹 또는 뒤보다 비싼 기물을 공격하고 같은 줄 바로 뒤에 잡을 만한 상대 기물(폰·킹 아님, 공격 기물보다 비싸거나 앞 기물 말고 보호 없음). 앞뒤 값이 같으면 PIN·SKEWER 아님. 이미 있던 스큐어 유지는 제외
  - DISCOVERED_ATTACK: 둔 수로 길이 열려 제자리의 내 B/R/Q가 상대의 가치 있는 목표(킹 = 디스커버드 체크 포함 / 그 기물보다 비쌈 / 보호 없음, 폰 제외)를 새로 공격. 움직인 기물 자신의 공격은 제외
  - HANGING_PIECE: 보호받지 않는 상대 기물(폰·킹 제외)을 잡음 — 잡은 뒤 상대가 그 칸을 공격하지 않음(상대 킹만 공격하는데 내 기물이 지키는 칸이면 보호 없음). 더 싼 기물로 보호받는 기물을 잡는 교환은 제외
- goal 생략 시: 최선이 메이트 → MATE, 최선 득실 ≥ 2 → WIN_MATERIAL, 그 외 BEST.
- WIN_MATERIAL인데 엔진이 득실 ≥ 2 수를 못 찾으면 BEST로 채점.
- acceptedMoves는 MultiPV 상위 5개 후보 중 결과 OK인 수 + 둔 수(OK일 때). 후보 밖의 다른 정답은 빠질 수 있음.

## 에러
형식: `{"error": "INVALID_FEN", "message": "..."}`
- 400 `INVALID_FEN`: FEN 형식 오류, 킹 수, 폰 위치, 캐슬링/앙파상 불일치, 차례 아닌 쪽이 체크, 둘 수 있는 수 없음
- 400 `ILLEGAL_MOVE`: UCI 형식 아님 / 불법 수 (프로모션은 `e7e8q`처럼 기물 필수)
- 400 `BAD_REQUEST`: 필수 필드 누락, JSON 오류, mateIn·movesLeft 범위(1~10) 밖
- 503 `ENGINE_UNAVAILABLE`: 풀이 3초 안에 비지 않음, Stockfish 실행 실패/응답 없음

## 인식 서버 — POST /recognize (recognizer/, 기본 포트 8001)
화면 캡쳐·책 페이지 이미지 → 판마다 FEN **배치**와, 책 판 옆 ● 표시를 읽은 경우 **흑 차례**. 캐슬링·앙파상과 ● 없는 판의 차례는 이미지로 알 수 없으므로 돌려주지 않음 (사용자 입력).
브라우저는 이 서버를 직접 부르지 않고 backend의 `POST /api/recognize`를 부른다 (아래).

요청: `multipart/form-data`
- `image` (필수): PNG·JPEG·WebP, 10MB · 4096×4096 픽셀까지. 판만 잘라도, 판이 들어 있는 화면·페이지 전체여도 됨
- `orientation` (선택): `auto`(기본) | `white`(흰 쪽이 아래) | `black`(검은 쪽이 아래) — 모든 판에 같이 적용

응답 200 (2026-12-07 변경: 판이 하나여도 `boards` 배열. 이전의 최상위 `placement` 등은 없앰 — DECISIONS "다중 판 응답"):
```json
{
  "image": {"width": 1280, "height": 860},
  "boards": [
    {
      "placement": "r1b2rk1/pp1nqppp/2p1p3/3pP3/1bPP4/2NB1N2/PP1Q1PPP/R3K2R",
      "flipped": true,
      "board": {"x": 104, "y": 104, "size": 560},
      "uncertain": [],
      "warnings": [],
      "turn": null
    }
  ]
}
```
- `image`: 서버가 읽은 이미지 크기 (픽셀). `board` 좌표의 기준 — 화면에서 잘라 보여 줄 때 브라우저 크기와 비율을 맞춤
- `boards`: 찾은 판 전부 (최대 16개). 순서는 위→아래, 같은 줄이면 왼쪽→오른쪽 (책의 문제 번호 순). 최소 1개 (없으면 422)
- `placement`: FEN 첫 필드 (항상 8랭크부터, 흰 쪽 기준). 화면 방향과 무관
- `flipped`: 화면이 흑 시점이었는지 (auto면 추정 — 폰 위치 기준, 틀릴 수 있음 → 화면에서 뒤집기 제공)
- `board`: 이미지에서 찾은 판 영역 (픽셀). 확인 화면에서 잘라 보여줄 때 사용
- `uncertain`: 판정이 애매한 칸 (1등·2등 후보 오차 차이 25% 미만, 책 경로는 점유·색 판정이 경계값 근처). 확인 화면에서 강조할 칸
- `warnings`: 킹 개수, 1·8랭크 폰 등 (FEN 검증은 채점 API가 최종적으로 함). 화면은 오류로 보여 고치기 전까지 풀이를 막음
- `notices` (2026-12-09 추가): 풀이를 막지 않는 안내. 지금은 **작은 책 판**뿐 — 책 다이어그램 경로이고 칸이 14px 미만(판 약 112px 미만)이면
  "판이 작습니다(칸 약 Npx) — 옅은 흰 폰·빈 칸을 잘못 읽었을 수 있으니 …" 한 줄. 화면 캡쳐 경로는 없음 (DECISIONS "작은 책 판 안내")
- `turn` (2026-12-08 추가): 책 다이어그램 판만. `"b"` = 판 오른쪽 8랭크 옆의 ●(흑 차례 표시)를 읽음.
  `"w"` = ●가 놓일 자리가 모두 보이고 ●와 비슷한 것도 없어 "● 없음"이 확실함 → 백 차례 (사용자 결정: ● 없음 = 백).
  `null` = 모름 — 애매함(●와 비슷한 덩어리·판 옆 속이 찬 잉크·● 자리가 이미지 밖·칸이 작음), 화면 캡쳐(책 경로가 아님), 판이 뒤집힘(흑이 아래).
  화면은 `"b"`/`"w"`를 미리 고르되 "이미지에서 읽음 — 확인하세요"로 표시하고, `null`이면 사용자가 꼭 고르게 비움
  - `"w"`는 돌려주지 않음: ● 없음이 백 차례인지는 확인되지 않음 (DECISIONS "책 판 옆 ● → 흑 차례"). `null`이면 화면이 사용자에게 차례를 고르게 함
  - 자동으로 읽은 값도 사용자가 확인·수정한 뒤 시작 (화면에 "이미지에서 읽음" 표시)

에러 (형식은 위와 같음 `{"error", "message"}`):
- 400 `INVALID_IMAGE`: 이미지로 읽을 수 없음
- 400 `BAD_REQUEST`: image 필드 없음, orientation 값 오류
- 413 `IMAGE_TOO_LARGE`: 10MB 또는 4096×4096 초과
- 422 `BOARD_NOT_FOUND`: 체크무늬 판을 찾지 못함 (판 일부만 보임 등)

`GET /health` → `{"status": "ok"}`

## POST /api/recognize — 인식 중계 (backend/)
브라우저용. 요청·응답·에러 형식은 위 인식 서버 `POST /recognize`와 **같음** (Spring이 multipart를 그대로 넘기고, 인식 서버의 200·4xx 응답을 상태 코드·본문 그대로 돌려줌).
- 인식 서버 주소: 설정 `recognizer.url` (기본 `http://localhost:8001`, 환경 변수 `RECOGNIZER_URL`). 응답 대기 최대 30초
- 중계 쪽에서 먼저 답하는 에러:
  - 400 `BAD_REQUEST`: multipart 아님, image 없음/빈 파일
  - 413 `IMAGE_TOO_LARGE`: 10MB 초과 (인식 서버로 보내지 않음)
  - 503 `RECOGNIZER_UNAVAILABLE`: 인식 서버에 연결 못 함·시간 초과
  - 502 `RECOGNIZER_ERROR`: 인식 서버가 5xx로 답함

## GET /api/games — 아이디로 최근 대국 불러오기 (2026-12-11 추가)
`GET /api/games?platform=LICHESS|CHESSCOM&username=<아이디>&max=10` — 표준 체스 대국만, 최신 순. 공개 API를 키 없이 읽고, 서버에 저장하지 않는다.
- `username`: 영문·숫자·`_`·`-` 2~30자. `max`: 1~50 (기본 10)
- 응답 `{platform, username, games: [...]}` — 대국 하나:
  `id`, `url`(원본), `white`, `black`, `whiteRating`, `blackRating`(없으면 null), `result`(`1-0`·`0-1`·`1/2-1/2`·`*`),
  `speed`(Lichess speed / Chess.com time_class), `playedAt`(ISO-8601 UTC), `userColor`(`white`·`black`·null), `pgn`(사이트가 준 그대로)
- 에러: 400 `BAD_REQUEST`(아이디·max·platform), 404 `USER_NOT_FOUND`, 503 `GAME_SOURCE_UNAVAILABLE`(연결 실패·시간 초과·사이트의 요청 제한 429), 502 `GAME_SOURCE_ERROR`(사이트 오류 응답·해석 불가)
- Chess.com은 최근 달부터 최대 6달을 읽는다 (그보다 오래된 대국은 나오지 않음)

## POST /api/review — 대국 분석 (2026-12-11 추가)
수가 많아 수십 초 걸리므로 작업으로 돌린다: `POST`로 시작 → `GET /api/review/{id}`로 진행률·결과 → (선택) `DELETE /api/review/{id}`로 취소.
- 요청 `{"fen": "<시작 포지션, 생략 시 표준 시작>", "moves": ["e2e4", "e7e5", ...], "quick": false}` — 대국의 수 전체(UCI), 1~600개.
  `quick: true`는 빠른 분석(노드 한도 20만 — 보통 50만. 3판 측정에서 판정 94.7% 일치), 보통 분석과 다른 작업으로 취급
  PGN → UCI는 화면의 chess.js가 한다 (서버는 SAN을 해석하지 않음)
- `POST` 응답 202, `GET`·`DELETE` 응답 200 — 같은 형식:
  `{id, status, done, total, quick, cached, result, error, message}` — `status`: `QUEUED`·`RUNNING`·`DONE`·`FAILED`·`CANCELLED`, `done/total`: 분석한 포지션 수,
  `cached`: 저장해 둔 엔진 분석을 써서 엔진을 돌리지 않았는가, `result`는 `DONE`일 때만, `error`·`message`는 `FAILED`일 때만.
  같은 대국을 다시 `POST`하면 같은 작업(id)을 돌려준다. 작업은 메모리에 120분, 엔진 분석은 파일(`review.cache-dir`)로 계속 보관
- `result.moves[]` (수마다): `ply`(1부터), `moveNumber`, `color`(`w`·`b`), `uci`, `san`, `eval`(둔 뒤 평가, 백 기준), `winWhite`(둔 뒤 백의 기대 승률 %),
  `loss`(이 수로 잃은 기대 승률 %p, 둔 쪽 기준), `judgment`(`INACCURACY`·`MISTAKE`·`BLUNDER`·null), `phase`(`OPENING`·`MIDDLEGAME`·`ENDGAME`),
  `bestUci`, `bestEval`(최선수 평가, 백 기준). `judgment`가 있을 때만: `bestSan`, `bestLine`(추천 수순 SAN, 최대 6반수), `refutation`(둔 뒤 상대 최선 수순), `reasons[]`
- `praise` (수마다, 없으면 null — `judgment`와 함께 오지 않음): `{code, theme, text}` — `code`: `FOUND_MATE`(메이트 수순의 첫 수)·`SACRIFICE`·`FOUND_TACTIC`·`PUNISHED`(상대 실수 응징)
- `reasons[]`: `{code, theme, text, demo}` — `code`: `STALEMATE`·`ALLOWED_MATE`·`MISSED_MATE`·`MOVED_INTO_CAPTURE`·`LEFT_HANGING`·`ALLOWED_TACTIC`·`LOST_MATERIAL`·`MISSED_TACTIC`·`MISSED_MATERIAL`·`WINNING_AVOIDED_TRADE`·`WINNING_GREED`·`WINNING_CHECK`·`WINNING_COUNTERPLAY`·`WINNING_ENDGAME`·`WINNING_SLIP`·`POSITION`·`POSITION_*`(아래 표 "형세 실수 세분화"·"왜 나쁜 수인지"),
  `theme`은 `ALLOWED_TACTIC`·`MISSED_TACTIC`일 때 관련 전술, `text`는 한국어 설명,
  `demo`(없으면 null): `{fen, line}` — 이유를 판에서 보여 줄 위협 수순(SAN, 최대 6반수). `fen`은 한쪽이 한 수를 쉰 포지션 (`POSITION_THREAT_ALLOWED`·`POSITION_THREAT_MISSED`)
- `result.white`·`result.black`의 `overview[]` (판 전체 총평): `{key, tone, text, examples}` — `tone`: `good`·`bad`·`info`,
  `key`: `FLOW_THROWN`·`FLOW_COMEBACK`·`FLOW_DOMINATED`·`FLOW_OUTPLAYED`·`FLOW_SWINGS`·`FLOW_EVEN`(하나만) → `GOOD_MOVES` → `BEST_RATE` → `PHASES` → `CONVERSION` → `OPENING_CASTLE`·`OPENING_DEVELOPMENT`·`OPENING_QUEEN`(표준 시작 포지션·내 수 10개 이상일 때)
- `result.white`·`result.black`: `{moves, inaccuracies, mistakes, blunders, avgLoss, advice[], overview[]}` — `advice[]`: `{key, count, text, examples, practice}`.
  `key`: `HANGING`·`ALLOWED_<전술>`·`MISSED_<전술>`·`ALLOWED_MATE`·`MISSED_MATE`·`LOST_MATERIAL`·`MISSED_MATERIAL`·`STALEMATE`·`POSITION`·`PHASE_<단계>`·`NONE`,
  `examples`: 해당 수("12. Nd5"), `practice`: 이어서 연습할 테마 연습 종류(`GET /api/puzzles/random`의 theme, 없으면 null)
- 에러: 400 `BAD_REQUEST`(수 없음·600개 초과), 400 `ILLEGAL_MOVE`("3번째 수가 불법 수입니다: e1e3"), 400 `INVALID_FEN`, 404 `REVIEW_NOT_FOUND`, 503 `REVIEW_BUSY`(대기 4개 초과), 503 `ENGINE_UNAVAILABLE`

### POST /api/review/summary — 여러 대국 묶기 (2026-12-11 추가)
끝난 분석 여러 개에서 한 사람이 둔 수만 모아 요약한다 (엔진 호출 없음, 바로 응답).
- 요청 `{"items": [{"id": "<분석 id>", "color": "w"|"b", "outcome": "W"|"D"|"L"}, ...], "lessonsDone": {"1": 2, ...}}` — items 1~50개. 순서가 응답의 대국 번호(0부터).
  `outcome`(그 사람 기준 승·무·패, 선택 — 없으면 마무리 통계에서 "결과 모름")·`lessonsDone`(커리큘럼 단계별 읽은 카드 수, 선택)은 2026-12-13 추가
- 응답 `{games, moves, inaccuracies, mistakes, blunders, avgLoss, advice[], perGame[], dashboard}`
  - `advice[]`: `{key, count, text, examples, practice}` — 규칙·`key`는 한 대국과 같음. `examples[]`: `{game, ply, label}` (최대 6개, `count`가 전체 수)
  - `perGame[]`: `{game, id, color, moves, inaccuracies, mistakes, blunders, avgLoss}`
- 에러: 400 `BAD_REQUEST`(빈 목록·50개 초과·color 형식), 404 `REVIEW_NOT_FOUND`(없는 id — 메모리 보관 120분이 지남. 같은 대국을 다시 `POST`하면 저장분으로 바로 끝남), 409 `REVIEW_NOT_READY`(아직 안 끝났거나 실패한 분석)

- `dashboard` (2026-12-13 추가, 화면 "내 기록"): `{score, avgLoss, totalPoints, deductions[], phases[], conversion, games[], positions, curriculum}`
  - `score` = max(0, 100 − `totalPoints`), `totalPoints` = 수마다 잃은 기대 승률 평균(%p) × 10 = `deductions[].points`의 합(반올림 전 기준)
  - `deductions[]`: `{key, label, points, count, examples[]}` 큰 순서. 수마다 원인 하나(첫 이유)로만 셈.
    `key`: `HANGING`·`EXCHANGE`·`ALLOWED_TACTIC`·`ALLOWED_MATE`·`MISSED_MATE`·`MISSED_TACTIC`·`MISSED_MATERIAL`·`WINNING`·`POSITION`·`STALEMATE`·`SMALL`(실수로 판정되지 않은 수의 손실)
  - `phases[]`: `{phase, avgLoss, moves}`, `conversion`: `{reached, won, drawn, lost, unknown, slips[]}` (이기는 형세 = 내 수 뒤 기대 승률 85% 이상, `slips` = 못 이긴 판에서 처음 흔들린 수)
  - `games[]`: `{game, score, goodMoves, flowKey, flowText, outcome}` — 판별 점수(같은 식), 한 줄 총평
  - `positions`: `{SAFETY|OPENING|POSITION|WINNING|ENDGAME|ANY: [{game, ply, label}]}` — 실수·블런더만, 영역별 손실 큰 순서 최대 12개 ("오늘 10분"의 다시 풀 포지션)
  - `curriculum`: `{studyStep, weakStep, steps[]}`, `steps[]`: `{step, key, title, metric, value, target, unit, lowerIsBetter, metricMet, lessonsDone, lessons, learned, passed}`.
    `value` null = 표본 부족(전체 100수·단계 30수·이기는 형세 3판 미만) 또는 측정 불가(3·4단계). `studyStep` = 카드가 남은 첫 단계, `weakStep` = 지표가 목표에 못 미친 첫 단계(없으면 studyStep)

### GET·PUT /api/profile — 내 기록 저장 (2026-12-13 추가)
화면 "내 기록"의 상태(아이디, 마지막 요약, 읽은 카드, 날짜별 한 일, 푼 포지션, 복습장)를 서버의 파일 하나(`profile.dir`/profile.json)에 둔다. 사용자 구분 없음(혼자 쓰는 서버 전제).
- `GET` → 저장된 JSON 객체 (없거나 깨졌으면 `{}`)
- `PUT` 본문 = JSON 객체 통째 → 204. 내용은 화면이 정함(서버는 해석하지 않음)
- 에러: 400 `BAD_REQUEST`(객체가 아님), 413 `PROFILE_TOO_LARGE`(`profile.max-bytes` 기본 2MB 초과)

- `book` (2026-12-24 추가, 복습장 — frontend/book.js): `{cards: {"<대국 주소>#<ply>": {game, ply, label, step, due, seen, passed}}, games: {"<대국 주소>": 대국 정보 + pgn(주석 뺌)}, mastered: ["<대국 주소>#<ply>"]}`.
  `step` 0~3 = 다음 복습까지 1·3·7·21일, `due` = "YYYY-MM-DD"(브라우저 날짜). `games`는 카드가 가리키는 대국만
  카드의 `full: true`(선택) = 복기에서 넣은 카드, 다시 풀 때 보통 분석으로 엶
- `recaps` (2026-12-29 추가, 복기 — frontend/recap.js): `{"<대국 주소 또는 pgn:지문>": {at, side: "w"|"b", picks: [{ply, label, thought}], scenes: null | [장면], done}}`.
  장면 `{ply, label, picked, thought, answered, passed, understood: null|true|false, cause, how, done, solved?}`, `cause`: `MISSED_REPLY`·`MISCALCULATED`·`FIRST_MOVE`·`AMBITION`·`RELAXED`, `solved` = 궁금한 수를 이제 이해함
- `focus`: 지금 고칠 것 하나 `{text, cause, label, game, at}`

### 대시보드 · 커리큘럼 기준값 (구현값 review/ReviewDashboard·Curriculum, 이유는 DECISIONS "대시보드 · 커리큘럼")
| 항목 | 값 |
|---|---|
| 점수 | 100 − 수마다 잃은 기대 승률 평균(%p) × 10, 0 아래는 0 |
| 1단계 안전 | 감점(HANGING + ALLOWED_TACTIC + ALLOWED_MATE) ≤ 5점. 교환 계산 실수(EXCHANGE)는 지표에는 안 넣고 다시 풀 포지션(`positions.SAFETY`)에만 넣음 |
| 2단계 기물 활동 | 오프닝 평균 손실 ≤ 2.5%p |
| 3단계 폰 구조·4단계 줄과 마이너 피스 | 지표 없음 (카드 3장을 읽으면 통과) |
| 5단계 계획 | "형세 판단" 감점 ≤ 8점 |
| 6단계 우세 전환 | 이기는 형세를 만든 판의 승률 ≥ 75% |
| 7단계 엔드게임 | 엔드게임 평균 손실 ≤ 2.0%p |
| 단계 통과 | 카드 3장(`Curriculum.LESSONS_PER_STEP` = frontend/curriculum.js 카드 수) + 지표 달성. 표본이 모자라면 지표는 "미달"로 치지 않음 |

### 대국 분석 판정 규칙 (구현값 review/ReviewJudge, 이유는 DECISIONS "대국 분석")
| 항목 | 값 |
|---|---|
| 기대 승률 | `50 + 50 × (2 / (1 + e^(−0.00368208 × cp)) − 1)` %, 메이트는 100 / 0 |
| 등급 | 손실(최선수 승률 − 둔 수 승률) ≥ 5%p 부정확, ≥ 10%p 실수, ≥ 15%p 블런더. 둔 수가 엔진 최선수면 손실 0 |
| 기물 득실 | 엔진 수순 12반수(채점과 같음), 거기서 안 보이면 6반수. 구간 끝이 주고받는 도중(다음 수가 잡기·승격·체크)이면 그 앞에서 교환이 끝난 마지막 지점까지만 셈(`MaterialLine`). 차이 2점 이상일 때만 "기물을 잃음/얻을 수 있었음" |
| 단계 | 10수까지 오프닝, 양쪽 모두 폰·킹 뺀 기물 13점 이하면 엔드게임 |
| 충고 | 실수·블런더의 이유만 유형별로 셈 (부정확한 수는 개수만) |
| 전술 이름 | 채점과 같은 감지기(TacticDetector)에서 **의미 없는 폰 핀은 뺌**: 새 핀이 폰만 묶고, 그 폰이 방금 움직인 기물을 핀 줄 밖으로 잡을 수 있던 것도 아니면 PIN 아님(`createsMeaningfulPin`). 여럿이면 내 수(놓친 전술·좋은 수)는 공짜 기물 → 포크 → 핀 → 스큐어 → 디스커버드, 상대 응수(허용한 전술)는 포크 → 핀 → 스큐어 → 디스커버드. 이름이 없으면 기물 얻을 기회 놓침 / 그 밖의 기물 손해 / (좋은 수 없음). 채점·테마 연습의 PIN 판정은 그대로 |
| 이기는 형세의 원칙 | 최선수 기대 승률 ≥ 80%이고 기물·메이트 이유가 없는 실수에 하나: 교환 회피(기물 2점 이상 앞서는데 최선이 같은 값 마이너 이상 교환) → 욕심(최선은 안 잡는 수인데 잡음) → 필요 없는 체크(체크했지만 최선은 체크 아님) → 반격 허용(상대 최선 응수가 체크) → 엔드게임 기본(양쪽 기물 13점 이하, 최선이 킹 전진·통과한 폰 전진) → 일반 |
| 형세 실수 세분화 | 기물·메이트 이유도 이기는 형세의 원칙도 없는 실수에 하나: 엔드게임(위 "단계"와 같은 기준)에서 최선이 킹 한 칸 이동(잡기·캐슬링 제외) → 둔 수도 킹이면 킹 칸 선택(`POSITION_KING_SQUARE`), 아니면 킹 활용(`POSITION_KING_ACTIVITY`) → 최선이 내 통과한 폰 전진(`POSITION_PASSER_PUSH`) → 상대 최선 응수가 상대 통과한 폰 전진(`POSITION_PASSER_STOP`) → 상대 최선 응수가 체크(`POSITION_CHECK`) → 둔 수와 최선이 같은 칸을 다른 기물로 잡는 수(`POSITION_RECAPTURE`) → 일반(`POSITION`, 상대 최선 응수를 함께 말함). 대시보드에서는 모두 "형세 판단" |
| 왜 나쁜 수인지 | 첫 이유가 `POSITION*`·`WINNING_*`인 실수에 최대 3개까지. ① 위협 허용(`POSITION_THREAT_ALLOWED`): 상대의 최선 응수가 잡기·승격·체크가 아닐 때, 그 뒤 내가 한 수 쉰 포지션을 10만 노드로 분석해 메이트(3수보다 멀면 기물 이득을 먼저 말함)이거나 6·12반수 모두 기물 +2 이상이고 그 위협이 응수로 생긴 것일 때 → ② 폰 손해(`_PAWN_LOST`)·폰 기회(`_PAWN_MISSED`): 2점이 안 되는 기물 차이 → ③ 위협 놓침(`_THREAT_MISSED`): 추천 수에 ①과 같은 확인. 일반 `POSITION`은 ①~③이 있으면 대체됨(다른 이유 뒤에는 덧붙음) |
| 구조 이유 | 일반 `POSITION`에 ①~③이 없을 때 하나: 캐슬링 못 함(`_CASTLING_LOST`)·상대 캐슬링 못 막음(`_CASTLING_DENIED`, 수순 4반수 안의 킹 이동) → 같은 값 맞바꿈(`_TRADE`) → 중앙 폰 전진(`_CENTER_PUSH`)·허용(`_CENTER_ALLOWED`, 엔드게임 제외) → 전개·캐슬링(`_DEVELOPMENT`, 10수까지) → 룩을 내 폰이 없는 줄로(`_ROOK_FILE`). 대시보드에서는 모두 "형세 판단" |
| 좋은 수 | 판정 없음 + 손실 ≤ 2%p 인 수 중: 메이트 수순 진입(첫 수만) / 희생(내준 기물 3점 이상을 상대가 그 칸에서 잡고, 4·6반수 뒤 기물 −2 이하인데 기대 승률 ≥ 50%) / 전술로 기물 +2 이상(되잡기·프로모션 제외) / 바로 앞 상대 수가 기물·메이트를 내준 실수·블런더 |
| 총평: 흐름 | 놓침: 최고 ≥ 80% 뒤 마지막 ≤ 40% · 뒤집음: 최저 ≤ 20% 뒤 마지막 ≥ 60% · 주도: 마지막 ≥ 70%이고 최저 ≥ 35% · 밀림: 마지막 ≤ 30%이고 최고 ≤ 65% · 그 밖: 60%↔40%를 오간 횟수 |
| 총평: 그 밖 | 단계별 평균 손실(단계에 내 수 3개 이상, 차이 2%p 이상이면 약한 단계) · 마무리(내 수 뒤 85% 이상이 된 때부터, 마지막도 85% 이상) · 오프닝(캐슬링 10수 이내/15수 넘게 안 함, 10수까지 제자리 나이트·비숍 0개/2개 이상, 8수 안에 퀸 3번 이상) |

## 미정
- 분석 한도: 분석마다 노드 50만(`engine.analysis-nodes`)과 시간 2초(`engine.analysis-time-ms`, 2026-12-15 1초에서 바꿈) 중 먼저 닿는 쪽에서 멈춤 (`go nodes 500000 movetime 2000`).
  노드 한도에 먼저 닿으면 같은 요청은 항상 같은 결과. 아주 느린 기기에서 2초가 먼저 닿으면 그 요청은 실행마다 달라질 수 있음 (DECISIONS "채점 흔들림"·"서버 응수가 실행마다 바뀌는 원인")
- 응답 시간: 루트 분석 + 둔 뒤 분석, 각 최대 2초(보통은 노드 한도가 먼저 닿아 1초 안). 클라우드 4코어에서 평균 약 0.9s, 최대 약 1.8s (이전 1초 고정 때 평균 1.8s·최대 2.0s)
