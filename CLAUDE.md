# chess-puzzle

보드 캡쳐 → 포지션 인식 → 퍼즐 풀이 → Stockfish 채점·피드백 웹 서비스. + 대국 분석(Lichess·Chess.com 아이디 → 실수·이유·충고).

## 구조
- backend/    : Java 21 + Spring Boot 3.5 (채점 API, Stockfish UCI 프로세스 풀) — **구현됨**
  - chess/   : 경량 보드 (FEN 검증, 공격 계산, 기물 득실). 합법수 생성은 하지 않음
  - engine/  : Stockfish UCI 연동, 프로세스 풀
  - grading/ : 채점 판정(GradingService, 허용 범위 상수), 전술 감지(TacticDetector)
  - puzzles/ : 테마 연습 퍼즐(Lichess CC0, resources/puzzles/<연습 종류>.json을 시작 시 읽음), `GET /api/puzzles/random`·`/{id}`.
    연습 종류 `PracticeKind` = 전술 5개 + MATE(메이트 1~4수, 채점 theme 없음) — 채점 enum `Theme`에 MATE를 넣지 않는다
  - games/   : 아이디로 최근 대국 불러오기(Lichess·Chess.com 공개 API, 키 없음), `GET /api/games`
  - review/  : 대국 분석 — 수마다 기대 승률 손실로 부정확·실수·블런더, 규칙 기반 이유·좋은 수(ReviewJudge)·충고(ReviewAdvisor)·판 전체 총평(ReviewOverview), 작업+진행률(`POST/GET /api/review`), 여러 대국 묶기(`POST /api/review/summary`).
    분석 전용 엔진 풀(코어 수), 엔진 분석 파일 저장(ReviewCache, `review.cache-dir`), 빠른 분석(`quick`, 여러 판 요약 기본)
    "왜 나쁜 수인지"(PositionExplainer): 한 수 쉰 포지션을 엔진으로 확인한 위협 → 폰 → 구조. 기물 득실은 교환이 끝난 지점까지만(MaterialLine)
    대시보드 숫자(ReviewDashboard: 점수 = 100 − 평균 손실 × 10, 원인별 감점)·전략 커리큘럼 7단계(Curriculum)는 요약 응답의 `dashboard`
  - profile/ : "내 기록" 저장 — JSON 파일 하나(`profile.dir`), `GET/PUT /api/profile` (사용자 구분 없음)
  - web/     : 컨트롤러, 에러 응답
- frontend/   : 체스판 UI — **구현됨**. 빌드 도구 없는 ES 모듈, cm-chessboard(MIT) + chess.js(BSD-2)를 vendor/에 포함
  - 디자인: "체스 책 한 페이지" — 볼펜 파랑 잉크·회청색 판(cm-chessboard cssClass `ink`)·판정은 주석 기호(! !? ?, CSS ::before). 수 표기·큰 숫자만 Source Serif 4(vendor/fonts, OFL)
  - review.js의 "먼저 맞혀 보기": 내 실수의 답을 가리고 ① 내 수 맞혀 보기 → ② 상대의 위협 찾기(기물·전술·메이트를 허용한 실수만, 정답 = 분석의 상대 응수 refutation[0]). 오늘 10분의 실수 포지션도 이 훈련
  - recap.js(복기: 대국을 고르면 먼저 열림 — 엔진 가리고 찍기 → 비교 → 핵심 장면 3개의 원인·다짐 → 고칠 것 하나, 저장은 dashboard.js의 `recaps`·`focus`). e2e에서 전체 분석이 필요하면 `skipRecap()`
  - book.js(내 실수 복습장: 간격 1·3·7·21일 일정 계산, DOM 없음 — 카드가 대국 PGN을 직접 보관)
  - dashboard.js("내 기록": 점수·감점·오늘 10분)·curriculum.js(개념 카드 7단계 × 3장 — 장 수는 `Curriculum.LESSONS_PER_STEP`과 같게)
  - Spring이 같은 출처로 서빙 (build.gradle이 frontend/ → static/ 복사)
- recognizer/ : Python + FastAPI (화면 캡쳐 → FEN 배치) — **구현됨** (1차: cburnett 기물만, 템플릿 합성 비교)
  - app/recognize.py: 판 찾기·칸 분류·방향 추정, app/main.py: `POST /recognize`
  - app/book.py: 책 다이어그램 칸 읽기, app/turn.py: 책 판 옆 ● → 흑, ● 확실히 없음 → 백 차례(`turn`)
  - 작은 책 판(칸 < 14px)은 `notices`(풀이 안 막는 안내). 칸 크기별 정확도 experiments/book_check/eval_cellsize.py
  - tests/fixtures/: 렌더·UI 캡쳐 이미지 + expected.json
- .github/   : CI (GitHub Actions) — **구현됨** (workflows/ci.yml, actions/{install-stockfish,setup-playwright}, scripts/check_junit.py)
- docker-compose로 전체 실행 — **구현됨** (Windows Docker Desktop 수동 확인 + 클라우드 컨테이너에서 e2e 17/17 — 클라우드 빌드는 experiments/docker_cloud_build.sh) (docker-compose.yml, backend/Dockerfile, recognizer/Dockerfile). 외부 공개는 backend 8080만, recognizer는 내부망

## 명령
- 테스트: `cd backend && ./gradlew test`
- CI: `.github/workflows/ci.yml` — push(main, claude/**)·PR(main)·수동 실행마다 backend test·recognizer pytest·e2e(직접)·docker compose(e2e) (문서만 바뀐 커밋은 안 돎).
  건너뛴 테스트가 있으면 실패. 결과 `gh api "repos/olaseo/chess-puzzle/actions/runs?branch=<브랜치>"`, 로그 `.../actions/jobs/{id}/logs`, 재실행 `gh api -X POST .../actions/workflows/ci.yml/dispatches -f ref=<브랜치>`
- 테마 연습 퍼즐 다시 만들기: experiments/build_theme_puzzles.py (candidates → build, theme 하나씩, 서버 필요. MATE는 `--bin 0~3` → assemble), 끝까지 풀기 검증 experiments/theme_puzzle_flow.py
- 대국 분석 점검: `node experiments/review_check.mjs <LICHESS|CHESSCOM> <아이디> [번호]` (서버 필요)
- 판정 점검: experiments/theme_puzzle_flow.py run-alt·alt-evals(연습 퍼즐의 다른 수), experiments/win_material_guard_check.py(퍼즐 밖 포지션 좋은 수·수정안 simulate)
- 실행: `cd backend && ./gradlew bootRun` → 화면 http://localhost:8080/ , API `POST /api/grade`, `POST /api/recognize`(multipart image → 인식 서버 중계, 꺼져 있으면 503 RECOGNIZER_UNAVAILABLE)
- 전체 실행(Docker): 저장소 루트에서 `docker compose up --build` → **http://localhost:18080/** (바깥 포트 기본 18080, 컨테이너 안은 8080. 인식 서버는 내부망 http://recognizer:8001). 끄기 `docker compose down`, 인식 서버만 내리기 `docker compose stop recognizer`. 다른 포트는 `HOST_PORT=<포트> docker compose up` 또는 저장소 루트 `.env`에 `HOST_PORT=<포트>` (git 제외) (e2e는 `node frontend/e2e/recognize_flow.cjs http://localhost:18080/`)
  - bootRun·jar 직접 실행은 그대로 8080
  - Windows 더블클릭 업데이트: 저장소 루트 `chess-puzzle-update.exe`(커밋됨) — main으로 바꾸고 `git pull --ff-only`. 고친 파일이 있으면 멈춤, 직접 넣어 둔 같은 이름 exe는 `.old`로 비킴. 소스 tools/updater, `bash tools/updater/build.sh`
  - Windows 더블클릭 실행기: 저장소 루트 `chess-puzzle-start.exe`(커밋됨, `git pull`로 받음). 소스 tools/launcher, 고치면 `bash tools/launcher/build.sh`로 다시 빌드해 exe도 커밋 ( Docker Desktop 켜기 → compose up -d --build → 18080 응답 대기 → 브라우저). Go 표준 라이브러리만
- 프론트 수정 후에는 bootRun 재시작 필요 (빌드 시 복사되므로)
- 인식 서버: `cd recognizer && pip install -r requirements-dev.txt && python3 -m uvicorn app.main:app --port 8001`, 테스트 `python3 -m pytest -q`
- 인식 정확도 검증: experiments/recognizer_check.py (저장소 루트 정적 서버 8765 + node playwright 필요)
- 설정: backend/src/main/resources/application.yml (엔진 경로, 풀 크기, 분석 시간 상한·노드 한도)
- Stockfish: **19 고정** (공식 릴리스 sf_19 universal, sha256 고정) → /usr/games/stockfish 링크, 다른 경로는 STOCKFISH_PATH.
  설치는 클라우드 환경 setup script·backend/Dockerfile·CI(.github/actions/install-stockfish)와 같은 절차 (docs/DECISIONS.md "Stockfish 버전 고정"). apt 판은 16이라 EngineVersionTest 실패

## 규칙
- 채점은 "엔진 1순위 수 일치"가 아니다. 퍼즐 목표(MATE / WIN_MATERIAL / BEST / CONVERT)별 규칙으로 판정한다.
  CONVERT(우세 지키기)는 대국 분석의 마무리 연습용 — 기대 승률 손실 기준이고 경계는 분석의 부정확·실수와 같은 값으로 유지
- 판정은 두 축: 결과(Stockfish: 메이트 유지·기물 득실) + 패턴(규칙 기반 전술 감지: 포크·핀 등)
- 결과는 정답(CORRECT) / 인정(ACCEPTED) / 오답(WRONG) 3단계
- 인식 결과는 항상 사용자가 확인/수정한 뒤 시작 (차례·캐슬링·앙파상은 사용자 입력)
- Stockfish 분석 시간에 상한을 둔다 (기본 2초 — 2026-12-15 1초에서 바꿈, 대국 분석 전용 풀은 5초). 분석량은 노드 한도(기본 50만)로 고정해 같은 요청은 같은 결과 — 노드 한도를 바꾸면 experiments/node_limit_check.sh·long_mate_boundary.py로 확인
  - 단, 50만 노드에 2초 넘게 걸리는 순간(아주 느린 기기·심한 부하)에는 시간 상한이 먼저 닿아 결과가 실행마다 달라진다 → 서버 WARN "시간 상한에 닿음" (docs/DECISIONS.md "서버 응수가 실행마다 바뀌는 원인"). 재현: experiments/reply_repro.sh
- 합법수·메이트 판정은 Stockfish(`go perft 1`)에 맡긴다. 체스 규칙을 Java로 다시 구현하지 않는다
- 엔진 결과는 실행마다 흔들린다: 엔진 관련 변경 후에는 Stockfish 테스트를 여러 번 돌려 확인한다
- Stockfish 버전을 바꿀 때는 네 곳(클라우드 setup script·backend/Dockerfile·EngineVersionTest·.github/actions/install-stockfish/action.yml)을 함께, setup script 변경은 사용자 승인 후.
  저장된 대국 분석이 예전 엔진 것이 되므로 `ReviewCache.VERSION`도 올린다
- 엔진 테스트는 Stockfish가 없으면 건너뛴다 → "통과"가 아니라 "건너뜀"이 아닌지 확인한다
- 화면 변경은 브라우저(Playwright)로 직접 확인한다. 기물 그림은 CC BY-SA 3.0 → 화면 하단 출처 표기 유지
- 라이브러리 추가 시 라이선스 확인 (GPL 제외: chessground 등)
- 대국 분석의 이유·충고는 규칙 기반(AI 문장 생성 없음), PGN 해석은 화면의 chess.js — 등급 경계·기물 기준을 바꾸면 docs/API.md "대국 분석 판정 규칙" 표와 DECISIONS도 함께
- 대시보드 점수 식·커리큘럼 목표 값을 바꾸면 docs/API.md "대시보드 · 커리큘럼 기준값" 표와 DECISIONS도 함께
- 판정 허용 범위 값을 바꾸면 docs/API.md 판정 규칙 표와 docs/DECISIONS.md도 함께 고친다
- API 형식은 docs/API.md, 결정 이유는 docs/DECISIONS.md, 검증 기록은 docs/VERIFICATION.md, 현재 진행 상황은 docs/HANDOFF.md 참고

## 우선순위
- 메인 흐름(화면 캡쳐 → 인식 → 사용자 확인 → 풀이·채점)을 끝까지 동작시키는 것이 1순위
- 전술 감지 확장·퍼즐 DB 테마 연습은 메인 흐름이 동작한 뒤(둘 다 구현됨). "다음 할 일"을 정할 때 이 순서를 지킨다
- 테마 연습 퍼즐은 "Lichess 정답 첫 수가 우리 채점으로 theme CORRECT"인 것만 넣는다 — 판정·감지 정의를 바꾸면 리소스를 다시 생성하고 theme_puzzle_flow.py로 정답 수순 끝까지 CORRECT인지 검증 (화면은 MATE 아닌 퍼즐도 수순 끝까지 둠, movesLeft).
  메이트 연습(mate.json)은 "정답 수순 전체가 goal=MATE로 모든 수 CORRECT + 체크메이트"인 것만 (구간 4 × mateIn 1~4 × 25)

## 세션 시작 시
1. docs/HANDOFF.md를 먼저 읽는다
2. "다음 할 일" 중 하나만 이번 세션 목표로 잡는다
3. 클라우드 세션이면 환경 `chess-puzzle`(jitpack.io·lichess.org·api.chess.com 허용, Stockfish 19 자동 설치)인지 확인한다

## 세션 종료 시
- docs/HANDOFF.md를 갱신한다 (한 화면 분량, 파일은 경로만). 검증 세부 결과는 docs/VERIFICATION.md에 남긴다
