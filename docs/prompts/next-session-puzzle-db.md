# 다음 세션 프롬프트 — 퍼즐 DB 테마 연습 (Lichess 퍼즐, CC0)

아래 "---" 아래를 그대로 새 세션에 붙여 넣는다. (2026-12-08 작성, 근거: docs/HANDOFF.md "바로 다음 할 일", 사용자 선택 "퍼즐 DB 테마 연습")

---

작업 브랜치: main에서 새 브랜치로 시작. 단 `origin/claude/pensive-euler-1nt0ii`가 main보다 앞서 있으면(HANDOFF·이 프롬프트 파일 커밋) 그 위에서 시작.

나는 자리를 비우고 끝날 때까지 아무것도 볼 수 없다. 질문 없이 끝까지 진행하고, 내 결정이 필요한 것은 docs/HANDOFF.md 맨 위 "사용자 판단 필요"에 질문으로 남길 것.
시간은 얼마나 걸려도 된다. 서두르지 말고 측정을 충분히 반복할 것. 답변은 한국어로.

## 0. 연속성 규칙 (세션이 끊기거나 컨텍스트가 요약돼도 이어지게)
- 시작하자마자 docs/HANDOFF.md 맨 위에 "## 진행 중 (세션 작업 일지)" 칸을 만들고, 큰 단계가 끝날 때마다
  [단계, 한 일, 결과 숫자, 결과 파일 경로, 다음 단계] 한두 줄을 추가하고 **즉시 커밋·푸시**. 세션 종료 시 "이번 세션에서 한 일"로 정리.
- 측정 결과(JSON·로그)는 저장소 밖, 요약 숫자는 그때그때 docs/VERIFICATION.md에 적고 커밋.
- 스크립트는 experiments/(측정)·tools/ 또는 experiments/(데이터 생성)에 두고 커밋 (사용법은 파일 맨 위 docstring).
- 컨텍스트가 요약된 뒤 재개할 때는 HANDOFF "진행 중" 칸과 `git log --oneline -15`부터 읽는다. 끝난 단계는 다시 하지 않는다.
- 백그라운드 명령은 30분 제한 → 오래 걸리는 생성·측정은 theme별로 나눠 하나씩. 동시에 돌리지 않는다. 백그라운드 명령에 heredoc 없는 `cat > 파일` 금지.
- 서버 끄기는 `pkill -f '^java .*-jar'` (jar 이름 든 pkill은 자기 셸을 죽임).

## 1. 시작 전 확인 (실패하면 멈추고 HANDOFF에 기록)
1. docs/HANDOFF.md, CLAUDE.md, docs/DECISIONS.md("퍼즐 출처 역할 분리", SKEWER·DISCOVERED_ATTACK·HANGING_PIECE 정의, "BEST: 엔진 최선수면 결과 OK"),
   docs/API.md, docs/VERIFICATION.md 전술 감지 절들, experiments/lichess_theme_check.py, frontend/{index.html,app.js}, frontend/e2e/recognize_flow.cjs를 읽는다.
2. 환경 chess-puzzle, `/usr/games/stockfish compiler | head -1` = Stockfish 19
3. backend `./gradlew test` **109개 통과·건너뜀 0** (첫 실행 Maven 오류면 재실행). e2e 17/17 (인식 서버 포함, HANDOFF 명령)
4. Lichess DB: `curl -fsS -o <저장소 밖>/lichess_db_puzzle.csv.zst https://database.lichess.org/lichess_db_puzzle.csv.zst` (약 20MB/분, 필요한 만큼 받고 끊어도 됨 — `extract`는 잘린 앞부분을 읽음).
   확인: `python3 experiments/lichess_theme_check.py extract <db> pin <밖>/pin.json` 결과가 experiments/data/lichess_pin_sample.json과 같음

## 2. 목표
사용자가 **연습 전술(theme)과 난이도를 골라 Lichess 퍼즐을 받아 풀고**, 기존 채점(결과 축 + theme 패턴 축)으로 판정받는 "테마 연습" 모드.
지금은 캡쳐·FEN 입력 퍼즐(자유 풀이)만 있다. 메인 흐름(캡쳐 → 인식 → 확인 → 풀이)은 그대로 두고 옆에 모드를 추가한다.

## 3. 단계 (하나씩 끝까지 → 커밋)
① **설계 먼저 DECISIONS에 적는다** (근거·대안 포함):
   - 데이터: 전체 DB(수백만 행)를 넣지 않는다. theme별 N개(출발점: theme당 200, 레이팅 구간 고르게)를 JSON으로 backend 리소스에 포함. CC0이지만 출처(database.lichess.org, PuzzleId·GameUrl) 표기
   - theme 대응: fork→FORK, pin→PIN, skewer→SKEWER, discoveredAttack→DISCOVERED_ATTACK, hangingPiece→HANGING_PIECE. (선택) mateIn1~4 → 목표 MATE
   - **퍼즐 고르기 기준**: Lichess 정답 첫 수가 우리 채점에서 theme=그 전술로 **CORRECT**인 퍼즐만 넣는다.
     이유: Lichess 태그와 우리 정의가 달라 정답을 둬도 ACCEPTED("목표 전술을 쓰지 않았습니다")가 나오는 퍼즐이 많음
     (지난 측정 첫 수 CORRECT: PIN 22/60, SKEWER 36/60, DISCOVERED_ATTACK 34/60, HANGING_PIECE 60/60, FORK는 미측정 → 이번에 측정).
     theme별 통과율·남은 개수를 VERIFICATION에 기록. 걸러진 퍼즐 유형을 몇 개 확인해 HANDOFF에 요약
   - 퍼즐 시작: Lichess FEN은 상대 첫 수 **전** 포지션 → 화면에서 상대 첫 수(Moves[0])를 자동으로 두고 시작(지난 체크와 같은 처리)
   - 목표(goal): mate 태그면 MATE(mateIn = 정답 수순의 내 수 개수, 4수 보장 범위 — DECISIONS "메이트 퍼즐 보장 범위"), 아니면 생략(서버 추정) 또는 crushing/advantage → WIN_MATERIAL 중 측정으로 정한다
   - 이후 수: 기존 흐름 그대로(서버 응수 opponentReply, theme은 첫 수에만). 끝나면 Lichess 정답 수순·원본 링크를 참고로 보여 줌
② **데이터 생성 스크립트** (예: experiments/build_theme_puzzles.py): DB 앞부분에서 인기·플레이 수 필터 → theme·레이팅 구간별 후보 → 서버 채점으로 첫 수 CORRECT만 → backend/src/main/resources/puzzles/*.json.
   seed 고정, 재실행하면 같은 파일. theme 하나씩 백그라운드로(30분 제한)
③ **API**: 예 `GET /api/puzzles/random?theme=FORK&minRating=&maxRating=` → {id, fen(상대 첫 수 전), opponentFirstMove, solution(수순), rating, lichessThemes, theme, goal, mateIn, gameUrl}.
   형식은 docs/API.md에 먼저 적고 구현. 없는 theme·범위 → 400/404 에러 형식(기존 ApiExceptionHandler). 단위 테스트(컨트롤러·서비스)
④ **화면**: "테마 연습" 영역 — 전술·난이도 선택 → "새 퍼즐" → 판에 놓고 상대 첫 수 자동 → 풀이·채점(기존 흐름 재사용) → 끝나면 Lichess 정답·링크·다음 퍼즐.
   캡쳐·FEN 흐름과 섞이지 않게(시작 조건 잠금, "판 수정으로" 동작 확인). 화면 하단 출처 표기에 Lichess 퍼즐 DB(CC0) 추가. Playwright로 직접 확인·스크린샷
⑤ **e2e**: recognize_flow.cjs에 테마 연습 단계 추가(theme 하나 골라 Lichess 정답 첫 수 → CORRECT, 다른 결과 좋은 수 → ACCEPTED 가능하면). 기존 17단계 유지
⑥ **검증**: theme별로 넣은 퍼즐 전부의 Lichess 정답 수순을 화면 흐름과 같은 방식(API로 시작 → 정답 첫 수 채점 → 서버 응수가 갈라지면 Stockfish로 이어 둠)으로 풀어
   첫 수 CORRECT 비율(=100%여야 함), 이후 수 WRONG 수, 끝까지 가는지 표. 2회 반복해 흔들림 확인

## 4. 지킬 선
- 판정 허용 범위·엔진 설정(노드 한도·시간)·TacticDetector 정의는 건드리지 않는다. 퍼즐을 고르는 쪽에서 맞춘다
- 체스 규칙 재구현 금지(CLAUDE.md): 합법성·메이트는 Stockfish, 화면은 chess.js
- 라이브러리 추가 시 라이선스 확인(GPL 제외). python-chess(GPL)는 쓰지 않는다 — 지난 세션처럼 Stockfish `d`로 FEN 얻기
- 리소스 크기 상한을 정해 DECISIONS에(예: 전체 1MB 이하). 커밋 전 크기 확인
- 기존 캡쳐 흐름·e2e 17단계·backend 109개 유지. 엔진 관련 테스트는 여러 번, "건너뜀" 아닌지 확인

## 5. 끝나면
- docs/VERIFICATION.md 표, docs/DECISIONS.md 설계·근거, docs/API.md 새 API, docs/HANDOFF.md(한 화면, 질문은 맨 위), CLAUDE.md 구조·명령 갱신
- 작업 브랜치에 커밋·푸시. PR은 만들지 말 것. 서버·백그라운드 프로세스를 모두 끄고 끝낸다
