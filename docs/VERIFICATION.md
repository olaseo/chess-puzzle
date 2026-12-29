# 검증 기록

채점 동작을 실제로 돌려 본 결과. 새 검증은 날짜 제목으로 아래에 추가한다.
재현 스크립트는 모두 서버를 먼저 띄운 뒤 실행 (`cd backend && ./gradlew bootRun`).

## 2026-12-06 — 여러 수 퍼즐 흐름 (웹 UI)

브라우저(Playwright), `2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w - - 0 1`, MATE mateIn=2 (정답 유일: d2d8 c8d8 d1d8#)

| 시나리오 | 결과 |
|---|---|
| d2d8 → 엔진 응수 c8d8이 판에 둬짐(애니메이션) → d1d8# | 퍼즐 CORRECT |
| 첫 수 g2g4 | 즉시 WRONG, 종료 |
| d2d8 후 두 번째 수 d1e1 (메이트 아님) | WRONG, 종료 |
| 다시 풀기 | 시작 포지션·빈 수순으로 복귀 |

- 응수 애니메이션: 응수 중 흑 룩 x좌표를 30ms마다 기록 → 220 → 224 → 235 → … → 290 (프레임마다 이동 확인)
- 종료 후 판 입력 막힘, 콘솔 오류·경고 0건
- 스크린샷: docs/screenshots/multi-1-reply.png, multi-1-correct.png, multi-2-wrong-first.png, multi-3-wrong-second.png

## 2026-12-06 — 4~6수 메이트 (무작위 생성 포지션)

포지션은 무작위 생성 후 Stockfish 8초 분석으로 최단 메이트 수 확인. 재현: `python3 experiments/long_mate_flow.py [반복 횟수]`

| 이름 | FEN | N |
|---|---|---|
| Q4 | 8/5K2/8/8/k7/8/1Q6/8 w - - 0 1 | 4 |
| R4 | 8/7k/8/7K/8/8/8/R7 w - - 0 1 | 4 |
| Q5 | 8/8/8/8/7k/8/7K/3Q4 w - - 0 1 | 5 |
| R5 | 8/1k6/8/2K5/5R2/8/8/8 w - - 0 1 | 5 |
| Q6 | 8/k7/8/3Q4/8/6K1/8/8 w - - 0 1 | 6 |
| R6 | 8/5k2/8/5K2/8/1R6/8/8 w - - 0 1 | 6 |
| T4 (희생 있는 중반) | 6k1/5p2/4P1p1/5p2/8/1R1Q3r/1N3PPP/6K1 w - - 0 1 | 4 |
| T5 | 7k/6pp/3qR1P1/5r2/8/2Q5/5P1P/7K w - - 0 1 | 5 |
| T6 | 6k1/6pp/2q1rpP1/8/1P6/4RQ1P/6P1/7K w - - 0 1 | 6 |

- 정답 흐름 (내 수 = Stockfish 깊은 최선, 상대 수 = API opponentReply), 각 3회: 27/27 매 수 CORRECT → 메이트 완료. 엔진 응수 3회 모두 동일
- 경계 (첫 수, 각 3회): 최선 아닌 다른 N수 메이트 6개 → 18/18 CORRECT / N+1수 이상 메이트·비메이트 수 → 전부 WRONG. 판정 흔들림 없음
- 브라우저: T6을 끝까지 둬서 퍼즐 CORRECT (Qxc6 hxg6 Rxe6 Kh7 Qe4 f5 Qh4+ Kg8 Re8+ Kf7 Qe7#) → docs/screenshots/multi-long6-correct.png
- 응답 최대 약 2초
- 주의: MultiPV 40으로 후보를 분류했을 때 T5의 e6d6(실제 최선, M5)를 "느린 수"로 잘못 분류함 — MultiPV가 크면 탐색이 얕아져 메이트 길이가 길게 나옴. 메이트 길이는 그 수를 둔 뒤 MultiPV 1로 따로 재야 함

## 2026-12-06 — Lichess 실제 퍼즐 (CC0)

Lichess 퍼즐 DB 앞부분 약 5만 행에서 인기 80 이상·플레이 300 이상 중 무작위 44개 (2수 10, 3수 10, 4수 12, mateIn5 태그 12 — 실제 5~6수). 흑 차례 21개.
- 샘플: experiments/data/lichess_mate_sample.json (CSV 행: FEN은 상대 첫 수 전 포지션, Moves[0]이 상대 첫 수, 나머지가 정답 수순)
- 재현: `python3 experiments/lichess_mate_check.py experiments/data/lichess_mate_sample.json results.json`
  → `PYTHONPATH=experiments python3 experiments/lichess_boundary_check.py results.json`

| 검사 | 결과 |
|---|---|
| 정답 흐름 (Lichess 정답 수, 응수가 갈라지면 Stockfish 최선으로 이어 감) | 44/44 매 수 CORRECT → 메이트 완료 (총 162수) |
| 엔진 응수 ≠ Lichess 수순 | 2건 (0Gayy 3수째, 0Ngid 1수째) — 둘 다 제한 안에 메이트 |
| 정답 아닌 첫 수 (기대값 = 10초 분석 메이트 길이) | 44/44 기대와 서버 일치 (전부 WRONG) |
| 경계: 상위 6개 후보 중 "느리지만 메이트"인 수 | 해당 수 0개 — 다른 후보는 대부분 오히려 메이트 당하는 수 |
| 2·3수 퍼즐을 제한 4수로 | 정답 흐름 20/20 CORRECT, 다른 후보 100개 전부 WRONG (변화 없음) |

- 응답 최대 2.0초
- 한계: Lichess는 정답이 하나뿐인 퍼즐만 고르므로 "느리지만 메이트"인 수 판정은 실제 퍼즐로는 확인 못 함 (무작위 생성 포지션에서만 WRONG 확인). 최장 6수, 7수 이상 미확인

## 2026-12-06 — feedback 문장 SAN 표기

- 단위 테스트 backend/src/test/java/com/chesspuzzle/chess/SanTest.java: 22개 포지션, 기대값은 frontend/vendor/chess.js `move().san`으로 생성해 대조 (구분 표기 열/줄/칸 전체/흑 나이트, 핀 걸린 나이트, 폰 잡기, O-O/O-O-O/O-O+, e8=Q/e8=N/exd8=Q+, 앙파상 exd6, Rd8+/Qxg7+/Rd8#/Qb8#) — 모두 일치
- SanRulesTest(엔진 없이 2개), StockfishGradingTest.feedbackUsesSan(g2g4 → "최선수: Rd8+", a1a8 → "다른 정답: Rb8#")
- 전체 테스트 69개(기존 44 + 25), 건너뜀 0, `--rerun-tasks`로 3회 반복 모두 통과
- API: `POST /api/grade` `2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w - - 0 1`, g2g4, MATE 2 → feedback "오답입니다. 메이트로 이어지지 않습니다. 최선수: Rd8+", bestMove "d2d8"(UCI 유지)
- 브라우저(Playwright): 같은 포지션에서 g2-g4를 끌어 둠 → 결과 문장 "… 최선수: Rd8+", 콘솔 오류 0건. 스크린샷 docs/screenshots/feedback-san.png

## 2026-12-06 — PIN 전술 감지

- 시작 전: Stockfish 16 (/usr/games/stockfish) 동작, 기존 테스트 69개 통과·건너뜀 0 (첫 gradle 실행은 Maven 429로 실패 → 재실행 통과)
- 단위 테스트 TacticDetectorTest (엔진 없음, 6개 추가)
  | 사례 | FEN / 수 | 기대 |
  |---|---|---|
  | 절대 핀 | 4k3/8/2n5/8/8/8/8/4KB2 w, Bb5 | PIN |
  | 상대 핀 (나이트→퀸) | 3q2k1/8/3n4/8/8/8/8/R5K1 w, Rd1 | PIN |
  | 단순 공격 (뒤 없음 / 뒤가 더 쌈) | 6k1/8/2n5/…/4KB2 w Bb5, 6k1/3p4/3n4/…/R5K1 w Rd1 | 없음 |
  | 이미 있던 핀 (같은 줄로 물러남 / 다른 수) | 4k3/8/2n5/1B6/8/8/8/4K3 w, Ba4, Kd2 | 없음 |
  | 디스커버드 핀 | 4k3/8/2n5/1N6/B7/8/8/4K3 w, Na3 | PIN |
  | 흑 차례 | 4k3/8/5b2/8/8/2N5/8/4K3 b, Bb4 | PIN |
- Stockfish 채점 StockfishGradingTest.bishopPinWinsQueen: `6k1/pp3q1p/8/8/6N1/1P6/P3BPPP/6K1 w`, theme=PIN
  - Bc4 (퀸을 킹에 묶음) → CORRECT, themesFound [PIN], 득실 +6
  - Nh6+ (포크, 같은 +6) → ACCEPTED "결과는 좋지만 목표 전술(PIN)을 쓰지 않았습니다", themesFound [FORK]
  - g3 → WRONG
  - API로 같은 두 수 5회 반복 → 매번 CORRECT / ACCEPTED
- 전체 테스트 76개(69 + 7), 건너뜀 0
- 브라우저(Playwright): 위 포지션, 목표 WIN_MATERIAL, 연습 전술 "핀 (PIN)"(감지 미지원 표기 없음, 라벨 "현재 감지는 포크·핀") → Bc4를 끌어 둠 → "퍼즐 정답 · CORRECT", 감지된 전술 PIN. Nh6+는 "퍼즐 인정 · ACCEPTED". 콘솔 오류 0건. 스크린샷 docs/screenshots/pin-correct.png

## 2026-12-06 — PIN 감지: Lichess 실제 퍼즐 (CC0)

Lichess 퍼즐 DB 앞부분(약 60만 행 중 인기 80 이상·플레이 300 이상 33.5만)에서 seed 20261206으로 무작위 추출: pin 태그 60개 + pin 태그 없는 대조군 60개. 내 수 전부(282수)를 서버에 theme=PIN으로 채점.
- 샘플: experiments/data/lichess_pin_sample.json
- 재현: `python3 experiments/lichess_pin_check.py experiments/data/lichess_pin_sample.json results.json` (서버 먼저 실행)
- 정의 차이 주의: Lichess pin 태그(lichess-puzzler tagger/cook.py `pin_prevents_attack`/`pin_prevents_escape`)는 **킹에 묶인 핀만**, **이미 있던 핀도 포함**, 그 핀이 공격·탈출을 막을 때만. 우리는 "둔 수가 새로 만든 핀, 절대+상대"

| 항목 | 결과 |
|---|---|
| 서버 감지 vs Python 독립 계산(같은 정의) | 282수 모두 일치 |
| pin 60: 첫 수에서 PIN | 22 (절대 11, 절대+상대 8, 상대만 3) |
| pin 60: 이후 내 수에서 처음 PIN | 10 (절대 8, 상대 2) |
| pin 60: 감지 안 됨 | 28 — 23개는 시작 포지션에 절대 핀이 **이미 있음**(이용만 함), 5개는 **상대 수**가 핀을 만듦(킹이 줄로 들어옴 등). 정의로 설명 안 되는 놓침 0 |
| 대조군 60: PIN 감지 | 10 (첫 수 6, 이후 4) — 상대 핀 8(Lichess는 상대 핀 태그 안 함), 절대 핀 2(4Eiur: hxg6으로 Rh1이 Bh6을 킹에 묶음, 1PVIk: Qc7이 f7 폰을 묶음 — 실제 핀이지만 풀이에 쓰이지 않는 부수 핀) |
| 첫 수 verdict | 120개 모두 CORRECT ⇔ 첫 수 PIN 감지. WRONG 0 (Lichess 정답 수는 결과 축에서 모두 통과) |

- 결론: 감지는 정의대로 동작(독립 구현과 전부 일치, 놓침은 모두 정의 차이). 다만 Lichess pin 퍼즐의 정답 첫 수는 22/60(37%)만 CORRECT, 38개는 ACCEPTED → "이미 있는 핀을 이용하는 수"를 PIN에 넣을지 결정 필요 (HANDOFF)
- 한계: 60+60 표본. 부수 핀(풀이와 무관한 핀)을 거르지 않아 theme=PIN 지정 시 핀 아닌 풀이가 CORRECT 될 수 있음

## 2026-12-06 — 인식 서버: 사이트 화면 캡쳐 (렌더)
- 시작 전: Stockfish 16, backend 테스트 76개 통과·건너뜀 0. PIN 기준치 재실행 22/60·대조군 6/60 (작업은 보류)
- 방법: experiments/recognizer_check.py — Lichess 퍼즐 포지션을 cm-chessboard로 렌더(판 색 7종, 200~800px, 흑 시점, 테두리, 하이라이트, JPEG, 축소, 큰 화면 안 배치)
- 경과 (seed 20261206, 200장, 배치 완전 일치): 처음 73.0% → 칸 기반 후보·템플릿 흐림 98.5% → 99.5%
- 새 시드: seed 7 96.5%(실패는 모두 큰 화면 안 배치) → X자 모서리 팽창·배경 띠 안쪽으로 → 3묶음 99.0 / 99.0 / 99.5%
- 판이 한 칸 어긋나는 실패 → 체크무늬 점수로 한 칸·1px 크기 언덕 오르기 + 경계선 재정렬 → 600장 600/600 (seed 20261206·7은 튜닝에 씀, 42만 미사용 — 새 시드 재확인 필요)
- 방향 자동 판단: 약 98.5% (엔드게임 통과 폰 등). 확인 화면에서 뒤집기 필요
- 실제 웹 UI 캡쳐(데스크톱·모바일 폭): 정확. 스크롤로 판이 일부만 보이면 BOARD_NOT_FOUND
- 한계: 렌더러와 템플릿이 같은 기물 그림 → 다른 사이트 캡쳐 정확도는 미검증

## 2026-12-06 — 인식 서버: 책·PDF 다이어그램 (사용자 캡쳐 4장, 저장소 미포함)
- 판 찾기: 4장 23판 전부 (9판·12판 페이지 포함), 페이지당 약 1.3~1.9초
- 기물 (기준 = 눈으로 읽은 experiments/book_check/truth.json, 사용자 확인 전):
  | 방식 | B형 빗금 (13판) | A형 점무늬 사진 (10판) |
  |---|---|---|
  | cburnett 템플릿 그대로 | 완전 일치 8 | 0 |
  | 책 판으로 예시 학습 (나머지 전부로) | 6, 기물 181/194 | 0, 기물 188/224 |
- 결론: 예시 학습은 지금 형태로 효과 없음. A형은 흑 킹이 흰색으로 인쇄돼 색 판정이 어려움

## 2026-12-07 — 책 다이어그램 기물 읽기 (recognizer/app/book.py)
- 시작 전: Stockfish 16, backend 테스트 76개 통과·건너뜀 0, recognizer 테스트 30개 통과
- 기준 = experiments/book_check/truth.json (눈으로 읽음, **사용자 확인 전**). 책 이미지 4장은 저장소 밖(recognizer/local/)
  | | 전 (cburnett 그대로) | 후 (book.py) |
  |---|---|---|
  | B형 빗금 (13판) 완전 일치 | 8 | **13** |
  | A형 점무늬 사진 (10판) 완전 일치 | 0 | **9** |
  | 빈칸/기물 구분 | 1375/1472 | 1472/1472 |
  | 기물 정확 | 263/418 | 417/418 |
  | 틀렸는데 불확실 표시 안 된 칸 | 43 | 1 |
- 남은 오류 1칸: 4901 두 번째 판 a7 — 인쇄 얼룩에 덮인 흑 폰을 나이트로 읽음
- 같은 페이지를 변형해 재측정 (eval_perturb.py, 기준값 과적합 확인): A형/B형 완전 일치
  | 변형 | 전 A / B | 후 A / B |
  |---|---|---|
  | 0.8배 축소 | 0/10, 10/13 | 3/10, 12/13 |
  | 0.65배 축소 | 0/10, 6/13 | 2/10, 7/13 |
  | 0.8배 + JPEG70 | 0/10, 10/13 | 3/10, 12/13 |
  | 1.3배 확대 | 0/10, 판 찾기 실패(11/12) | 9/10, 판 찾기 실패 |
  | JPEG60 | 판 찾기 실패(8/9), 8/13 | 판 찾기 실패, 13/13 |
  - 축소 시 A형 실패는 옅은 흰 폰이 빈 칸으로 읽히는 것 (점유 점수가 빈 칸과 겹침). 판 찾기 실패는 이번 변경과 무관한 기존 문제
- 사이트 화면 회귀 (experiments/recognizer_check.py, 200장 × 시드 20261206·20261207·777·42): 모두 200/200, 칸 오류 0, 방향 197/200 (전과 같음)
  - 경과: 처음엔 "cburnett 맞춤 오차 > 20"만으로 책 판정 → 600장 중 7장이 책 경로로 가서 3장 실패(120px 판) → "칸 무채색" 조건 추가 후 0장
  - 흑백 테마 화면 78장의 맞춤 오차 최대 18.8, 책 23판 최소 23.4 (경계 20)
- 테스트: recognizer 39개 통과 (책 모양 합성 판·킹 규칙 9개 추가)
- 속도: 12판 페이지 약 6.7초 (전 약 3초), 판 하나 약 0.6초

## 2026-12-07 — 인식 결과 확인/수정 화면 (업로드 → 수정 → 풀이)

준비: recognizer `python3 -m uvicorn app.main:app --port 8001`, backend `./gradlew bootRun` (8080). 재현: `node frontend/e2e/recognize_flow.cjs [URL] [스크린샷 폴더]`

시작 전: 환경 chess-puzzle, Stockfish 16 동작, backend 76개 통과·건너뜀 0, recognizer 39개 통과.
끝난 뒤: backend **82개** 통과·건너뜀 0 (중계 테스트 6개 추가: 가짜 인식 서버로 실제 HTTP 전달·4xx 통과·5xx→502·꺼짐→503·image 없음/JSON→400·10MB 초과→413),
recognizer **40개** 통과 (픽스처 2장을 붙인 페이지 → 판 2개·순서 확인 1개 추가, 기존 API 테스트는 `boards` 형식으로 수정).

브라우저 자동 테스트 (Playwright, 실제 서버·Stockfish, 입력은 recognizer/tests/fixtures/만) — **14/14 통과**
| 시나리오 | 확인한 것 |
|---|---|
| 파일 업로드 ui_page_black.png | 배치 일치, 흑이 아래로 표시, 판 1개면 목록 없음, 원본 잘라 보기 표시 |
| 차례 미선택 | 라디오 둘 다 해제, 확인 목록에 오류, "풀이 시작" 막힘 |
| 캐슬링 | 백 O-O/O-O-O만 활성 (흑 킹 g8) |
| 기물 수정 | 놓기 → 같은 기물 다시 누르면 지움 → 색 바꾸기 2번 → 지우개 → 원래 배치로 복귀 (FEN 동기화) |
| 판 뒤집기 | 배치 180° 회전, 아래쪽 백, 오른쪽 아래 칸 기물 그대로 → 다시 뒤집어 원래대로 |
| 풀이 시작 → c4xd5 | 풀이 모드(편집 도구 숨김·입력 잠금), /api/grade 채점 결과 표시 |
| 판 수정으로 | 시작 FEN 복원, 편집 다시 가능 |
| uncertain (gen_007, f5) | f5에 주황 칠+테두리, 확인 목록에 f5 → 색 바꾸기 2번으로 손대면 강조 해제 |
| 붙여넣기(paste 이벤트) 판 2개 | 목록 2개, 첫 판 자동 선택, 2번째 고르면 그 배치·방향 |
| 인식 경고 | ui_page_mobile의 g8 킹 칸을 빈 칸으로 덮음 → "인식 결과: 검은 킹이 0개입니다", 풀이 막힘 → 흑 킹 놓으면 해제 → Rd8# 1수 메이트 CORRECT |
| FEN 검사 | 차례 아닌 쪽 체크·잘못된 앙파상 칸 오류, 올바른 앙파상(d6)은 통과 |
| partial_board.png | BOARD_NOT_FOUND 안내, 기존 판 유지 |
| 콘솔 | 오류·경고 0건 (일부러 낸 422 응답 로그 제외) |

- curl: `/api/recognize` 정상·422 통과, 11MB·30MB 업로드 모두 413 `IMAGE_TOO_LARGE` JSON (연결 끊김 없음)
- 책 페이지 (recognizer/local/, 커밋 안 함): 12판 페이지 업로드 → 약 10초, 목록 12개, 5번째 판 선택 시 uncertain 3칸 강조, 콘솔 오류 0. 스크린샷은 저장소에 넣지 않음
- 스크린샷 (사이트 화면 픽스처): docs/screenshots/recognize-1-loaded.png, recognize-2-solving.png, recognize-3-uncertain.png, recognize-4-multi.png, recognize-5-warning.png
- 확인 못 한 것: 실제 모바일 기기의 붙여넣기·파일 선택(카메라), Firefox/Safari, 동시 업로드 부하

## 2026-12-07 — backend Dockerfile + docker-compose

시작 전 (Docker 없이, 클라우드 컨테이너): 작업 브랜치에 claude/cool-volta-13hqg7(PR #2) 병합 후 backend **82개** 통과·건너뜀 0, recognizer **40개** 통과,
두 서버(uvicorn 8001 + bootRun 8080)에서 `node frontend/e2e/recognize_flow.cjs` **14/14**.

### 클라우드에서 Docker 검증: **못 함 (사용자 결정: 로컬에서 검증)**
- dockerd는 띄울 수 있었고 이미지 pull도 됨. 그러나 기본 bridge 네트워크의 컨테이너는 밖으로 못 나감(DNS·ping 실패),
  이 환경의 외부 접속은 HTTPS 프록시 전용이고 apt 미러(deb.debian.org 403, Ubuntu 미러 HTTPS 403/404)가 막혀 있어 이미지 빌드(apt stockfish) 불가.
  host 네트워크 우회는 하지 않음.
- 그래서 아래 항목은 **미측정**: 이미지 크기, 빌드 시간, compose 상태에서 e2e, 컨테이너 안 첫 인식 요청 시간, healthcheck 동작.
- 확인한 것: `docker compose config -q` 통과 (문법·네트워크·depends_on).

### Docker 없이 확인한 것 (이미지 안 동작의 대리 확인)
| 항목 | 결과 |
|---|---|
| `./gradlew bootJar -x test` (의존성 캐시 있음) | 약 7초, jar 22.8MB 1개(`*-plain.jar` 없음), `BOOT-INF/classes/static/index.html`·`app.js` 포함, e2e 미포함 |
| jar 직접 실행 + `STOCKFISH_PATH=/usr/games/stockfish` | `GET /` 200, `/api/grade` Rd8# → CORRECT |
| `STOCKFISH_PATH=/nonexistent` | `/api/grade` 503 `ENGINE_UNAVAILABLE` "…/nonexistent" → 환경 변수가 실제로 반영됨 |
| 인식 서버 없이 `/api/recognize` 업로드 | 503 `{"error":"RECOGNIZER_UNAVAILABLE", …}` |
| 인식 서버 첫 요청 (uvicorn, gen_006 픽스처) | 1번째 0.31초, 2·3번째 0.28·0.34초 → 템플릿 로딩으로 첫 요청이 눈에 띄게 느리지 않음 (컨테이너 안은 미측정) |
| application.yml 변경 후 backend 테스트 | 82개 통과·건너뜀 0 |

### 로컬 확인 절차 (사용자가 할 것)
```
docker compose build                       # 시간 기록 (처음/캐시 있을 때)
docker image ls chess-puzzle-backend chess-puzzle-recognizer   # 크기 기록
docker compose up -d && docker compose ps  # 두 서비스 healthy 확인 (8080이 쓰이면 HOST_PORT=18080 붙여 실행)
docker compose exec -T backend sh -c 'echo quit | stockfish'   # 첫 줄에 Stockfish 16 확인
curl -s localhost:8001/health              # 실패해야 정상 (인식 서버는 외부 비공개)
node frontend/e2e/recognize_flow.cjs       # 14/14 (NODE_PATH에 playwright 필요할 수 있음)
docker compose stop recognizer             # 화면에서 이미지 업로드 → "인식 서버…" 503 RECOGNIZER_UNAVAILABLE 안내 확인
docker compose start recognizer
docker compose down
```
첫 인식 요청 시간: `docker compose restart recognizer` 뒤 화면에서 첫 업로드와 두 번째 업로드 응답 시간(브라우저 개발자 도구 Network) 비교.

### 사용자 로컬 1차 시도 (Windows, Docker Desktop + WSL2)
- recognizer 이미지 빌드 성공 (`pip install` 약 132초). backend 실행 단계의 `apt-get install stockfish curl` 성공 (약 72초) → noble apt 동작 확인
- **실패**: backend 빌드 `./gradlew dependencies` 1.7초 만에 오류. 원인 추정: Windows Git(core.autocrlf)이 gradlew를 CRLF로 받아 `#!/bin/sh\r` 실행 불가
  (저장소 안 파일은 LF, .gitattributes 없었음). 오류 본문은 출력에서 잘려 미확인
- 조치: Dockerfile에서 `sed -i 's/\r$//' gradlew` 후 실행 + `.gitattributes`로 gradlew·*.sh·Dockerfile을 LF 고정. 재시도 결과 대기

### 사용자 로컬 2차 (Windows, Docker Desktop + WSL2) — `.gitattributes`·CRLF 수정 후
- `docker compose up --build`: 두 이미지 빌드 성공, recognizer healthy (`GET /health` 200 반복)
- backend 첫 실행은 `8080 bind` 실패 (사용자 PC에서 8080 사용 중) → `$env:HOST_PORT=18080`로 실행
- **사용자 수동 확인**: http://localhost:18080/ 에서 이미지 업로드 → 인식 → 풀이 → 채점 동작
- **사용자 수동 확인**: `docker compose stop recognizer` 후 업로드 → 인식 서버 연결 불가 안내 표시 (503 RECOGNIZER_UNAVAILABLE 경로)
- 이미지 크기 (`docker image ls`, Docker Desktop containerd 저장소: DISK USAGE = 풀린 크기, CONTENT SIZE = 압축된 크기)
  | 이미지 | DISK USAGE | CONTENT SIZE |
  |---|---|---|
  | chess-puzzle-backend | 531MB | 157MB |
  | chess-puzzle-recognizer | 545MB | 136MB |
  recognizer가 더 큰 이유 (추정, 층별 미측정): opencv-python-headless·numpy 휠. backend는 JRE + stockfish(NNUE 망 파일 포함) + jar 22.8MB
- 미확인: `frontend/e2e/recognize_flow.cjs` 자동 14/14, 깨끗한 빌드 시간
  (1차 시도의 빌드 로그상 베이스 이미지 다운로드가 대부분: recognizer 약 2~5분, backend 5분 이상 — 네트워크에 따라 다름), 컨테이너 첫 인식 요청 시간

## 2026-12-07 — 인식기 개선: 책 페이지 판 찾기 (recognizer/app/recognize.py)

시작 전: 환경 chess-puzzle, Stockfish 16 (`/usr/games/stockfish`, apt 16-1build1), backend **82개** 통과·건너뜀 0 (첫 실행은 Maven 429로 실패 → 재실행 통과),
recognizer **40개** 통과, 두 서버에서 `node frontend/e2e/recognize_flow.cjs` **14/14**.

### 기준 데이터 확인
- experiments/book_check/truth.json 23판을 사용자에게 판별 그림(원본 | truth 렌더)으로 보여 확인받음 → **수정 없음**.
  - 064901 2번째 판 a7(얼룩 덮인 흑 폰): 사용자 "폰이 맞는 듯" → 유지
  - 064919 12번째 판 d1~f3 하얗게 지워진 칸: 사용자 "d1 백 룩 말고는 빈칸" → 유지
  - 064901 5번째 판 c7(대비를 올리면 폰 같은 옅은 모양): 사용자도 판단 불가 → **채점 제외** (experiments/book_check/ambiguous.json)
- 측정 스크립트 정리: experiments/book_check/common.py(비교·제외 칸), eval_book.py, eval_perturb.py(변형 15종: 축소 0.8·0.65·0.5, 확대 1.2·1.3·1.5·2.0,
  JPEG 70·60·45, 0.8배+JPEG70, 어둡게 γ1.6, 밝게 γ0.6, 대비 0.6배). 실행: recognizer/에서 `python3 ../experiments/book_check/eval_perturb.py`

### 책 판 일치 (완전 일치 판 수, 판 찾기, 기물 정확) — 변경 전 → 후
| 변형 | A형 (10판) | B형 (13판) | 판 찾기 (23) | 기물 정확 (418) |
|---|---|---|---|---|
| 원본 | 9 → 9 | 13 → 13 | 23 → 23 | 417 → 417 |
| 축소 0.8 | 3 → 3 | 12 → 12 | 23 → 23 | 408 → 408 |
| 축소 0.65 | 2 → 2 | 7 → 7 | 23 → 23 | 399 → 399 |
| 축소 0.5 | 1 → 1 | 0 → 0 | 10 → 10 | 207/224 → 207/224 |
| 확대 1.2 | 8 → 8 | 10 → **13** | 23 → 23 | 374 → **416** |
| 확대 1.3 | 9 → 9 | 1 → **13** | 11 → **23** | 236/236 → **418/418** |
| 확대 1.5 | 9 → 9 | 13 → 13 | 23 → 23 | 418 → 418 |
| 확대 2.0 | 1 → 1 | 10 → **12** | 14 → 14 | 185/213 → 213/213 |
| JPEG70 | 8 → 8 | 13 → 13 | 23 → 23 | 416 → 416 |
| JPEG60 | 1 → **8** | 13 → 13 | 14 → **23** | 213/213 → **416/418** |
| JPEG45 | 6 → 6 | 13 → 13 | 23 → 23 | 386 → **414** |
| 0.8 + JPEG70 | 3 → 3 | 12 → 12 | 23 → 23 | 406 → 406 |
| 어둡게 γ1.6 | 5 → 5 | 6 → 6 | 23 → 23 | 394 → 394 |
| 밝게 γ0.6 | 1 → **5** | 8 → 8 | 14 → **23** | 207/213 → 383/418 |
| 대비 0.6 | 9 → 9 | 13 → 13 | 23 → 23 | 417 → 417 |
- 기물 정확은 판을 찾고 판 수가 맞은 페이지만 셈 (판 수가 틀린 페이지는 분모에서 빠짐 → "판 찾기" 열과 같이 볼 것)
- 확대 1.2·2.0 B형 개선은 읽기 순서 수정(판은 찾았는데 다른 정답과 비교되던 것), 1.3·JPEG60·밝게는 판 찾기 수정
- 나빠진 칸·판 없음. 남은 실패: 축소 0.5(칸 9~12px, 064919·064926 판 못 찾음), 확대 2.0 064901·image.png 판 수 불일치(미조사), 어둡게 B형 흰 퀸 → 흑 퀸 색 오판 5판,
  축소 시 A형 옅은 흰 폰 → 빈칸 (약점 a, 고치지 않음 — 이유는 docs/DECISIONS.md "책 페이지 판 찾기 보강")
- 과적합 주의: 새 상수(같은 크기 0.95~1.6배·8개, 맞춤 거부 기준 = 판 기준 점수 2)는 이 4장에서 본 실패 사례로 정함. 다른 책은 미검증

### 약점 a 조사 결과 (코드 변경 없음)
- 칸별 특징을 변형 8종(원본·0.8·0.65·0.5·1.3·1.5·JPEG60/45·어둡게)에서 진짜 기물/빈칸으로 나눠 비교. 시도한 특징과 결과는 DECISIONS에 기록.
- 놓친 옅은 흰 폰(0.65배): 점유 점수 29.8~44.6 / 같은 조건 A형 빈칸 최대 38.6. NCC(모양 상관): 진짜 폰 최소 0.68 / 빈칸 최대 0.87 (뒷장이 비친 그림자)

### 회귀 확인 (변경 후)
- recognizer 테스트 **42개** 통과 (추가 2: 읽기 순서 줄 묶기, 같은 크기 후보 생성)
- 사이트 화면 렌더 (experiments/recognizer_check.py, 200장 × 시드 20261206·20261207·777·42): 모두 **200/200**, 칸 오류 0, 방향 자동 197/200, 틀렸는데 불확실 표시 안 된 칸 0 (전과 같음)
- e2e (`node frontend/e2e/recognize_flow.cjs`, 인식 서버 재시작 후): **14/14**
- 속도 (책 페이지 recognize_all, 3회 평균): 9판 6.56s → 6.40s, 12판 6.59s → 6.50s, 판 1개 0.55·0.73s → 0.51·0.70s (차이 없음)

## 2026-12-07 — Stockfish 16(apt) → 19 공식 릴리스 바이너리

시작 전: 환경 chess-puzzle, Stockfish 16 (`/usr/games/stockfish`, apt 16-1build1), backend 82개 통과·건너뜀 0, recognizer 42개 통과, e2e 14/14.

### 최신 안정판·파일 확인
- 최신 numbered release = **19** (`sf_19`, 2026-09-05, stockfishchess.org 블로그). 이후는 dev 빌드뿐.
- github.com 릴리스 페이지·API는 프록시 403 → 파일 이름은 `raw.githubusercontent.com/official-stockfish/Stockfish/sf_19/.github/ci/universal_matrix.json`과
  `upload_binaries.yml`(`stockfish-$NAME-$BINARY.$archive_ext`)에서 찾음. sf_18식 이름(`stockfish-ubuntu-x86-64-avx2.tar` 등)은 sf_19에서 404.
- 받은 파일: `releases/download/sf_19/stockfish-linux-x86-64-universal.tar.gz` (81,388,977 B, sha256 9defc0d4…3611f), arm64-universal (sha256 fe26cfd1…2bac01). 전체 값은 DECISIONS.
- 실행: `id name Stockfish 19`, `compiler` → 이 컨테이너에서 `x86-64-avx512icl` 선택 (universal의 실행 시 선택). 필요한 glibc 최대 2.35. 권한 거부 없이 실행됨.
- 대응 소스: tar 안 `src/` 파일 76개. sf_19 태그 원본(raw)과 src/*.cpp·*.h·Makefile·nnue/*.h **53개 바이트 일치, 불일치 0**.
  NNUE 파일 `nn-1a298aa575a0.nnue`는 tar에 없음(바이너리 내장), github networks 저장소 주소는 403이라 받지 못함.

### 설치 세 곳
- 클라우드 환경 `chess-puzzle` setup script: apt 설치 → sf_19 다운로드·sha256 확인·`/opt/stockfish/sf_19` 풀기·`/usr/games/stockfish` 링크 (**사용자 승인 후 변경**).
  이 컨테이너에서 같은 스크립트 2회 실행 → 체크섬 OK, 2회째는 다운로드 건너뜀, 둘 다 Stockfish 19. **새 컨테이너에서 자동 실행은 아직 미확인** (다음 새 세션에서 확인).
- backend/Dockerfile: apt stockfish 제거, `TARGETARCH`별 공식 tar + sha256 확인. Docker는 클라우드에서 못 돌려 RUN 블록만 sh(dash)로 경로를 바꿔 실행:
  amd64 → 체크섬 OK·Stockfish 19 출력, arm64 → 체크섬 OK(x86에서 실행 불가 Exec format error는 예상대로), 그 외 → "지원하지 않는 아키텍처"로 실패.
- 테스트: `EngineVersionTest` 추가 (엔진 id name이 "Stockfish 19"인지). 16 바이너리(`STOCKFISH_PATH`)로 돌리면 실패 확인.

### backend 테스트 (19, `--rerun-tasks` 5회)
- 5회 모두 **83개 통과 (82 + EngineVersionTest), 실패 0, 건너뜀 0**. 기존 테스트 기대값 변경 없음.
- e2e (`node frontend/e2e/recognize_flow.cjs`, 19 서버): **14/14**

### 채점 기준 재측정: 16 vs 19 (Lichess 퍼즐, 같은 표본·같은 스크립트, 각 버전 서버에서 순서대로 실행)
| 항목 | 16 | 19 |
|---|---|---|
| PIN 퍼즐 첫 수 CORRECT (theme=PIN) | 22/60 (ACCEPTED 38) | 22/60 (ACCEPTED 38) — 재실행도 같음 |
| 대조군 첫 수 CORRECT (오탐) | 6/60 (ACCEPTED 54) | 6/60 (ACCEPTED 54) — 재실행도 같음 |
| PIN 표본 모든 내 수 282수의 verdict | — | 16과 **282수 모두 같음** (CORRECT 55, ACCEPTED 227, WRONG 0) |
| 메이트 정답 흐름 | 44/44 매 수 CORRECT, 갈라짐 2 | 44/44 매 수 CORRECT, 갈라짐 2 (수순 동일) |
| 정답 아닌 첫 수 (기대 = 10초 분석) | 44/44 기대와 일치 (전부 WRONG) | 44/44 일치 (전부 WRONG) |
| 경계: 상위 6후보 중 "느리지만 메이트" | 0개 | 0개 |
| 응답 최대 | 2.0s | 2.0s |
- **결론: ACCEPTED/WRONG 경계는 움직이지 않음** (이 표본 범위에서). 판정 허용 범위 상수 변경 없음 → API.md 판정 규칙 표 수정 없음.
- 바뀐 것 ① 서버가 추정한 goal(요청에 goal 없을 때): 16↔19에서 282수 중 16수 (BEST→WIN_MATERIAL 8, WIN_MATERIAL→BEST 7, WIN_MATERIAL→MATE 1: 3RMNr 2수).
  그러나 **19끼리 두 번 실행해도 6수가 다름**(그중 4포지션 5FNLk·0mwSQ·40UGs·5AVeW는 16↔19 목록에도 있음) → 추정 규칙(최선 수순 12수 안 기물 득실 ≥ 2)이
  경계 포지션에서 실행마다 흔들리는 것이 주원인으로 보임(추론). 16끼리 반복은 이번에 재지 않아 버전 효과만 따로 분리하지는 못함. goal이 바뀌어도 verdict는 모두 같았음.
- 바뀐 것 ② 메이트 검사의 "정답 아닌 첫 수"는 스크립트가 엔진 2순위 후보를 고르는 방식이라 버전에 따라 다른 수가 뽑힘(9퍼즐). 고른 수는 양쪽 모두 기대(WRONG)와 서버가 일치.
- 결과 파일은 저장소에 넣지 않음 (재현: 위 스크립트 + `experiments/data/` 표본).

### 로컬 Docker 확인 절차 (클라우드에서 빌드 불가 → 사용자 PC에서)
```bash
docker compose build --no-cache backend
docker compose up -d
docker compose exec -T backend sh -c 'stockfish compiler | head -3'   # 1줄: Stockfish 19, 3줄: CPU에 맞게 고른 경로
docker compose exec -T backend sh -c 'ls /opt/stockfish/sf_19/stockfish/ && find /opt/stockfish/sf_19/stockfish/src -type f | wc -l'   # Copying.txt·AUTHORS·src 파일 76
curl -s -X POST http://localhost:8080/api/grade -H 'content-type: application/json' \
  -d '{"fen":"7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1","move":"a1a8","goal":"MATE","mateIn":1}'   # verdict CORRECT, acceptedMoves a1a8·b1b8
```
- 빌드 로그에 `sf.tar.gz: OK`(sha256)와 `Stockfish 19 by ...`가 찍혀야 함. 체크섬이 다르면 빌드가 멈춤.
- 결과 (2026-12-07, 사용자 Windows Docker Desktop, 사용자 보고): 저장소 루트 `.env`에 `HOST_PORT=18080` → `docker compose up -d --build`로 **http://localhost:18080/ 정상**,
  **Stockfish 19로 채점 동작**. 빌드 로그 sha256 줄·`compiler`가 고른 CPU 경로·src 파일 수는 보고에 없음(세부 미확인)

## 2026-12-07 — 책 인식 남은 실패 (확대 2.0 판 수, 어둡게 퀸 색, 축소 0.5 판 찾기)

### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle)
- **setup script로 Stockfish 19 설치 확인 (새 컨테이너에서 처음)**: `/usr/games/stockfish -> /opt/stockfish/sf_19/stockfish/stockfish-linux-x86-64-universal`,
  `/usr/games/stockfish compiler` 1줄 = `Stockfish 19 by the Stockfish developers`. 단 `/usr/games`가 PATH에 없어 **`stockfish compiler`(경로 없이)는 command not found** →
  확인 명령은 전체 경로로 쓸 것. backend는 application.yml의 `/usr/games/stockfish`를 쓰므로 영향 없음.
- backend `./gradlew test`: 첫 실행 Maven 429로 실패 → 재실행 **83개 통과, 건너뜀 0** (EngineVersionTest 포함)
- recognizer `python3 -m pytest -q`: **42개 통과**
- 책 이미지 4장 tmp-images 브랜치에서 recognizer/local/로 꺼냄 (커밋 안 함)
- 기준선: eval_book 판 23 중 완전 일치 22, 기물 417/418 / eval_perturb 15종 모두 위 "인식기 개선: 책 페이지 판 찾기"의 "후" 값과 **같음** (4분 26초)

### 책 변형 15종 (A형 일치 / B형 일치 / 판 찾기 / 기물 정확) — 기준선 → ①만 → 최종(①+③)
| 변형 | A형 (10판) | B형 (13판) | 판 찾기 (23) | 기물 정확 |
|---|---|---|---|---|
| 원본 | 9 → 9 → 9 | 13 → 13 → 13 | 23 → 23 → 23 | 417/418 → 같음 → 같음 |
| 축소 0.8 | 3 → 3 → 3 | 12 → 12 → 12 | 23 | 408/418 → 같음 → 같음 |
| 축소 0.65 | 2 → 2 → 2 | 7 → 7 → 7 | 23 | 399/418 → 같음 → 같음 |
| 축소 0.5 | 1 → 1 → 1 | 0 → 1 → **2** | 10 → 11 → **23** | 207/224 → 219/236 → 383/418 |
| 확대 1.2 | 8 → 8 → 8 | 13 | 23 | 416/418 → 같음 → 같음 |
| 확대 1.3 | 9 → 9 → 9 | 13 | 23 | 418/418 → 같음 → 같음 |
| 확대 1.5 | 9 → 9 → 9 | 13 | 23 | 418/418 → 같음 → 같음 |
| 확대 2.0 | 1 → **9** → 9 | 12 → 12 → 12 | 14 → **23** → 23 | 213/213 → 418/418 → 418/418 |
| JPEG70 | 8 → 8 → 8 | 13 | 23 | 416/418 → 같음 → 같음 |
| JPEG60 | 8 → 8 → 8 | 13 | 23 | 416/418 → 같음 → 같음 |
| JPEG45 | 6 → **7** → 7 | 13 | 23 | 414 → 415 → 415 /418 |
| 0.8 + JPEG70 | 3 → 3 → 3 | 12 → 12 → 12 | 23 | 406/418 → 같음 → 같음 |
| 어둡게 γ1.6 | 5 → 5 → 5 | 6 → 6 → 6 | 23 | 394/418 → 같음 → 같음 |
| 밝게 γ0.6 | 5 → 5 → 5 | 8 → 8 → 8 | 23 | 383/418 → 같음 → 같음 |
| 대비 0.6 | 9 → 9 → 9 | 13 | 23 | 417/418 → 같음 → 같음 |
- 기물 정확은 판 수가 맞은 페이지만 셈 → 축소 0.5는 분모가 늘어 직접 비교 불가 ("판 찾기" 열과 같이 볼 것)
- **기각한 시도**: +3 칸 크기를 간격으로 "바꾸기" → 확대 2.0·축소 0.5·JPEG45는 같게 좋아졌으나 **밝게 γ0.6 A형 5→4, 기물 383→354** (064901 4번째 판 위치가 한 칸 가까이 어긋남) → 버림
- 확대 2.0 남은 오류 2칸(064901 2번째 판 a6 빈칸→Q, 064919 5번째 판 h6 빈칸→K)은 판 찾기와 무관한 칸 읽기 오류. B형 쪽은 기준선과 같은 칸
- 축소 0.5: 판은 모두 찾지만 칸 9~12px에서 기물 읽기 오류가 많음 (옅은 흰 폰 → 빈칸, 빈칸 → 기물). 해상도 한계로 보고 손대지 않음

### ② 어둡게(γ1.6) 퀸 색 조사 (코드 변경 없음)
- 오판 5칸 모두 064919(B형) 흰 퀸: "몸통 어두움" 0.52·0.56·0.59·0.59·0.65 (기준 0.53). 그중 3칸만 불확실 표시됨(±0.06)
- 진짜 퀸의 어두움 범위 (원본 / γ1.6 / 0.65배 / JPEG45): B형 흰 0.31~0.49 / 0.52~0.65 / 0.38~0.51 / 0.33~0.47, B형 흑 ≥0.88 (0.65배 0.81)
  A형 흰 0.24~0.45 / 0.28~0.52 / 0.28~0.53 / 0.22~0.51, A형 흑 0.66~ / 0.76~ / **0.51~** / 0.64~ → A형은 이미 기준 0.53에 붙어 있음
- 다른 종류 흰 기물 최대 0.28(B형 비숍 γ1.6). 판정 영역 축소(0.9~0.7배), 분위값·평균·비율 지표 모두 A·B를 한 기준으로 못 가름 (DECISIONS)
- 불확실 띠 넓히기 비용 (맞은 기물 중 새로 불확실 표시되는 칸, 변형 6종): ±0.08 → 0~3칸, ±0.10 → 0~6칸, ±0.13 → 2~8칸. ±0.13에서 γ1.6 오판 5/5 표시

### 회귀 확인 (최종 코드)
- recognizer 테스트 **44개** 통과 (추가 2: 이웃 칸 간격으로 칸 크기 재기, 작은(약 77px) 책 판 3개 페이지 — 최소 변 96이면 실패 확인)
- 사이트 화면 렌더 (experiments/recognizer_check.py 200장, 정적 서버 8765):
| 시드 | 판 일치 | 칸 오류 | 방향 자동 | 틀렸는데 불확실 표시 안 됨 | 평균 (①만 / 최종) |
|---|---|---|---|---|---|
| 20261206 | 200/200 | 0 | 197/200 | 0 | 969 / 1056 ms |
| 20261207 | 200/200 | 0 | 197/200 | 0 | 1006 / 1053 ms |
| 777 | 200/200 | 0 | 197/200 | 0 | 1015 / 1009 ms |
| 42 | 200/200 | 0 | 197/200 | 0 | 903 / 947 ms |
  (①만·최종 모두 같은 정확도. 평균 ms는 렌더 포함 스크립트 값이라 아래 속도 표로 볼 것. 변경 전 이 스크립트의 ms는 이번에 재지 않음)
- e2e (`node frontend/e2e/recognize_flow.cjs`, 두 서버 새로 띄움): **14/14**

### 속도 (같은 컨테이너, 변경 전 63697dc vs 최종, 2회씩 번갈아 실행)
| 대상 | 변경 전 | 최종 |
|---|---|---|
| 064901 (9판) recognize_all, 3회 평균 | 8.10 / 8.29 s | 8.71 / 8.99 s (+약 8%) |
| 064919 (12판) | 8.37 / 8.24 s | 8.25 / 8.82 s (+약 3%) |
| 064926 (1판) | 0.69 / 0.74 s | 0.72 / 0.76 s |
| image.png (1판) | 0.96 / 0.85 s | 0.93 / 1.06 s |
| 사이트 렌더 60장 recognize 평균 (시드 42 이미지) | 692 / 641 ms | 834 / 894 ms (**+약 30%**) |
- 나눠 재기(60장): 둘 다 없음 651ms, ③만 723ms, ①만 813ms, 둘 다 864~873ms → ① 간격 후보 +약 150ms, ③ 최소 변 64 +약 65ms.
  원인은 후보가 늘어 경계선 다듬기(`_refine`)가 늘어난 것 (간격 계산 자체는 프로파일 상위에 없음)
- 시도만 함(미채택): "판 크기 차가 다듬기 한 번 범위 안이면 간격 후보를 만들지 않음" → 794ms, 064901 확대 2.0·밝게는 그대로. 15종·사이트 재측정이 필요해 다음으로 미룸
- 지난 기록(6.4~6.5s)보다 책 페이지가 느린 것은 이번 컨테이너 차이로 보임 (변경 전 코드도 8.1~8.4s)

### 속도 조건 재측정 (간격 후보는 판 크기 차가 `_refine` 한 번의 범위를 넘을 때만, `_beyond_refine`) — 채택
- eval_perturb 15종: 직전(4f94248)과 **모든 칸 같음** (A형·B형·판 찾기·기물 정확 15줄 동일), 4분 56초
- 사이트 렌더 200장 × 4시드: 20261206·20261207·777·42 모두 **200/200, 칸 오류 0**, 방향 자동 197/200, 틀렸는데 불확실 표시 안 됨 0 (평균 941·964·932·907ms, 렌더 포함)
- recognizer 테스트 **45개** 통과 (추가 1: `_beyond_refine` 경계값), e2e **14/14**
- 속도 (같은 컨테이너, 세 버전을 번갈아 2회씩. 이번 컨테이너는 위 표 때보다 흔들림이 큼):
| 대상 | 변경 전 63697dc | 속도 조건 전 4f94248 | 최종 |
|---|---|---|---|
| 064901 (9판) | 9.12 / 8.25 s | 10.03 / 9.81 s | 10.24 / 9.02 s |
| 064919 (12판) | 8.62 / 8.26 s | 10.11 / 9.42 s | 9.10 / 8.75 s |
| 064926 (1판) | 0.67 / 0.61 s | 0.85 / 0.76 s | 0.64 / 0.71 s |
| image.png (1판) | 0.83 / 0.89 s | 1.11 / 1.06 s | 0.94 / 1.00 s |
| 사이트 렌더 60장 평균 | 724 / 653 ms | 956 / 864 ms | 842 / 789 ms |
- 사이트 캡쳐: 변경 전 평균 689ms 대비 속도 조건 전 +32% → 최종 **+18%**. 남은 차이는 ③ 최소 변 64(약 +65ms로 앞서 측정)와 작은 칸 판의 간격 후보

## 2026-12-07 — 채점 흔들림 (같은 포지션·같은 수 → 같은 채점 결과?)

### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle)
- Stockfish 19 (`/usr/games/stockfish compiler` → x86-64-avx512icl), `nproc` 4 (Intel Xeon 2.1GHz), 메모리 15GB, 다른 무거운 프로세스 없음
- backend 83개 통과·건너뜀 0 (첫 실행은 Maven 내려받기 실패 → 재실행), recognizer 45개 통과 (cv2가 없어 `pip install -r requirements-dev.txt` 후)
- 측정용 서버는 `./gradlew bootJar` 후 `java -jar`로 실행 (bootRun과 같은 앱, gradle 데몬 CPU를 측정에서 뺌). 측정은 한 번에 하나만

### ① 기준선 (변경 전 코드 `go movetime 1000`) — PIN 표본 282수 × 3회
`python3 experiments/lichess_pin_check.py ...` 3회 → `python3 experiments/grading_stability_check.py r1.json r2.json r3.json`

| 회차 | verdict | goal (BEST / MATE / WIN_MATERIAL) | 응답 평균 / 최대 |
|---|---|---|---|
| 1 | CORRECT 55, ACCEPTED 227 | 27 / 71 / 184 | 1766 / 2022 ms |
| 2 | CORRECT 55, ACCEPTED 227 | 22 / 71 / 189 | 1766 / 2021 ms |
| 3 | CORRECT 55, ACCEPTED 227 | 25 / 71 / 186 | 1766 / 2044 ms |

- 짝별 불일치 (goal / verdict / acceptedMoves): 1↔2 5/0/6, 1↔3 2/0/5, 2↔3 3/0/8
- 3회 중 한 번이라도 다른 수: **goal 5, verdict 0, acceptedMoves(집합) 9, 셋 중 하나라도 14 / 282**. bestMove는 0 (최선수는 안 흔들림), 최선 득실(bestMaterialGain) 28
  - goal: 5AVeW#2, 5xf1F#1, 1T4MF#2, 2m6ow#1, 5g684#3 — 모두 BEST ↔ WIN_MATERIAL (MATE는 안 흔들림)
  - acceptedMoves: 1jSGA#2, 2GWTk#2, 5Sg0O#1, 12vq2#1, 2qK80#1, 38tWS#2, 38tWS#3, 3WYbj#2, 5gAQl#2 — 후보 2~5순위 수가 들고 남

### ① 기준선 — 메이트·경계 (변경 전 코드, 1회)
- 메이트 `lichess_mate_check.py`: 정답 흐름 **44/44 매 수 CORRECT** → 메이트 (내 수 161, 갈라짐 2: 0Gayy 3수째·0Ngid 1수째), 정답 아닌 첫 수 **44/44 기대 일치**(전부 WRONG), 응답 최대 2.02s
- 경계 `lichess_boundary_check.py`: "느리지만 메이트" 후보 **0개** (지난번과 같음 → 이 표본으로는 경계를 실제로 시험하지 못함).
  그래서 4~6수 메이트 9포지션의 경계 검사 `experiments/long_mate_boundary.py`를 새로 만들어 함께 잼 (아래)
- 4~6수 메이트 경계 `long_mate_boundary.py` (9포지션 × MultiPV 8 후보 72수, 기대 = 둔 뒤 10초 분석 메이트 길이, 수마다 3회 채점):
  **72/72 기대 일치** (기대 OK 13, 기대 WRONG 59 — 그중 N+1수 메이트가 다수라 경계에 민감). 응답 최대 2.02s

### ① 직접 측정: 흔들림 원인 (서버 없이 `experiments/engine_determinism_probe.py`, 서버와 같은 설정 Threads 1·Hash 16·MultiPV 5·매번 ucinewgame)
| 조건 | 포지션 × 반복 | nodes 최소 / 중앙 / 최대 | goal 흔들린 포지션 | 최선 득실 흔들림 | 최선수 흔들림 | 후보 5개 집합 흔들림 | 최선 PV 흔들림 |
|---|---|---|---|---|---|---|---|
| `go movetime 1000`, 흔들린 14포지션 | 14 × 10 | 706,864 / 937,562 / 1,482,140 | 4 | 6 | 0 | 10 | 8 |
| `go movetime 1000`, 표본 29포지션(10개마다 하나) | 29 × 5 | 585,607 / 941,370 / 1,986,476 | 0 | 2 | 0 | 13 | — |
- 같은 포지션도 1초에 탐색하는 노드 수가 실행마다 ±30% 다르고 depth가 1~3 차이 → 최선 PV가 달라짐 → PV를 12반수 따라가 세는 득실이 크게 바뀜
  (2m6ow#1: 0 ↔ +4, 1T4MF#2: +1 ↔ +5, 5xf1F#1·5AVeW#2: −1 ↔ +2) → goal BEST ↔ WIN_MATERIAL. 후보 2~5순위가 바뀌어 acceptedMoves가 바뀜
- **결론(확인): 흔들림의 원인은 시간 기준 탐색.** 득실 계산 규칙(짝수 맞추기·12반수 자르기)은 PV가 같으면 같은 값을 내므로 원인이 아니라 증폭기
  (PV 끝 몇 수의 차이가 득실 2 경계를 넘김). 최선수(bestMove)는 두 측정 모두 흔들리지 않음
- 이 컨테이너 1초 nodes 분포(29포지션 × 5 = 145회): 최소 585,607, 5% 700,748, 10% 728,709, 25% 838,537, 중앙 941,370, 75% 1,060,866, 최대 1,986,476

### ② 노드 한도 시험 (직접 측정, `go nodes N movetime 1000`)
| N | 포지션 × 반복 | N에 먼저 닿음 | 반복 사이 흔들림 (goal·득실·최선수·후보 집합·PV) | 분석 1회 걸린 시간 중앙 / 최대 |
|---|---|---|---|---|
| 700,000 | 흔들린 14 × 5 | 68/70 | 후보 집합 1포지션(2GWTk#2 — 1초에 먼저 닿은 회차) | 781 / 1000 ms |
| 500,000 | 흔들린 14 × 5 | 70/70 | **0** | 511 / 792 ms |
| 500,000 | 표본 29 × 3 | 87/87 | **0** | 560 / 810 ms |
| 300,000 | 흔들린 14 × 5 | 70/70 | **0** | 322 / 436 ms |
| 300,000 | 표본 29 × 3 | 87/87 | **0** | 335 / 492 ms |
- N에 먼저 닿으면 반복 결과가 완전히 같음(단일 스레드라 탐색이 결정적). 1초에 먼저 닿으면 다시 흔들림 (700k에서 실제로 봄)
- 1초 탐색 대비 depth 감소 (표본 29): 500k 대개 0~3 (최대 6), 300k 대개 1~3 (최대 7, 끝내기처럼 nps가 높은 포지션)
- 표본 29포지션 goal(1초 5회 다수결 vs N): 500k 1포지션 다름(4pSv6#3 BEST → WIN_MATERIAL), 300k 0

### ② 서버 측정: N = 500,000 (`engine.analysis-nodes: 500000`, `go nodes 500000 movetime 1000`)
- backend 테스트 84개(+ goCommand 단위 테스트) 통과·건너뜀 0 (1회, 5회 반복은 아래)
- PIN 표본 282수 × 3회:

| 회차 | verdict | goal (BEST / MATE / WIN_MATERIAL) | 응답 평균 / 최대 |
|---|---|---|---|
| 1 | CORRECT 55, ACCEPTED 227 | 27 / 70 / 185 | 977 / 1648 ms |
| 2 | CORRECT 55, ACCEPTED 227 | 27 / 70 / 185 | 955 / 1789 ms |
| 3 | CORRECT 55, ACCEPTED 227 | 27 / 70 / 185 | 946 / 1644 ms |
- 짝별 불일치 (goal / verdict / acceptedMoves): 1↔2 **0/0/0**, 1↔3 **0/0/0**, 2↔3 **0/0/0**. 3회 중 한 번이라도 다른 수 **0 / 282** (기준선 14). bestMaterialGain도 0 (기준선 28)
- 기준선(1초 3회 다수결) 대비: **verdict 바뀐 수 0**. goal 15수 다름 (BEST→WIN_MATERIAL 6, WIN_MATERIAL→BEST 8, MATE→WIN_MATERIAL 1),
  acceptedMoves 14수 다름 (후보 2~5순위 수가 들고 남). goal이 바뀐 15수 중 5수(5xf1F#1·1T4MF#2·2m6ow#1, 40UGs·5AVeW 퍼즐)는 기준선에서도 회차마다 흔들리거나 16↔19 비교에서 바뀐 포지션
  - MATE→WIN_MATERIAL: 3RMNr#2 f6g6 (Rxg6, 퀸을 얻음). 1초는 최선 M14, 500k는 +11.18 (둔 뒤는 M15) → 긴 메이트를 못 봄. verdict는 ACCEPTED 그대로. 16↔19 비교에서도 바뀌었던 포지션
- 메이트 `lichess_mate_check.py`: 정답 흐름 **44/44 매 수 CORRECT**, 정답 아닌 첫 수 **44/44 기대 일치**(전부 WRONG), 응답 최대 **1.07s** (기준선 2.02s).
  갈라짐 3 (기준선 2 + 0TDcA 1수째: 상대 응수 Kh8 / Lichess Kf8 — 같은 길이 메이트, 이후 매 수 CORRECT)
- 경계 `lichess_boundary_check.py`: "느리지만 메이트" 후보 0개 (기준선과 같음)
- 4~6수 메이트 경계 `long_mate_boundary.py`: **72/72 기대 일치** (기대 OK 13, WRONG 59), 기준선과 판정·평가값(M 값) 다른 수 0.
  같은 수 3회 채점의 평가값이 모두 같은 수 **72/72** (기준선 65/72 — T5·T6의 비메이트 수 평가값이 흔들렸음). 응답 최대 1015 ms

### ② 서버 측정: N = 300,000 (비교용 — 느린 기기 여유를 더 둔 값)
- PIN 표본 282수 × 3회: verdict 3회 모두 CORRECT 55·ACCEPTED 227, goal BEST 29 / MATE 70 / WIN_MATERIAL 183, 응답 평균 549~568 ms·최대 933~972 ms
- 짝별 불일치 **0/0/0** (세 짝 모두), 한 번이라도 다른 수 **0 / 282**
- 기준선 대비: verdict 바뀐 수 **0**, goal 17수 다름 (3RMNr#2 MATE→WIN_MATERIAL 포함, 500k와 겹치는 것 12수), acceptedMoves 19수 다름 (500k는 15·14)
- `experiments/node_limit_check.sh` (사용자 기기 확인용, sh·Stockfish만 필요): 이 컨테이너에서 500k·300k 모두 8/8 N 먼저 (500k 분석 시간 181~794 ms)
- 메이트 `lichess_mate_check.py`: 44/44 매 수 CORRECT, 정답 아닌 첫 수 44/44 기대 일치, 응답 최대 0.66s (갈라짐 3, 500k와 같음)
- 4~6수 메이트 경계 `long_mate_boundary.py`: **71/72 — 기대와 다른 판정 1개 → 300k 기각**
  - Q5 `8/8/8/8/7k/8/7K/3Q4 w` Qg1 (실제 M5, 최선수, mateIn 5): 기대 OK인데 서버 **WRONG** (+8.61, 3회 모두). 둔 뒤 분석이 300k 노드로 M5를 못 찾음
- 원인 확인 (직접 측정, 기대 OK 13수의 둔 뒤 포지션을 노드 수별로 분석해 "mateIn 이내 메이트"를 찾는지):
  - 서버는 요청 처음에만 `ucinewgame`하고 루트 분석(MultiPV 5) 해시를 둔 뒤 분석(MultiPV 1)에 그대로 쓴다 → 이 순서를 그대로 재현해야 서버와 같은 결과가 나옴
    (둔 뒤 포지션만 따로 분석하면 Q5 Qg1은 10만 노드에서도 찾음)
  - 서버 순서로: Q5 Qg1은 **35만 노드 이상**에서만 찾음(10만~30만 못 찾음), Q6 Kf4는 20만 이상, 나머지 11수는 10만부터 찾음
  - → 이 표본에서 가장 빠듯한 수의 필요 노드 35만, **500k 여유 약 1.4배**. 300k는 이 경계 아래

### 채택 N = 500,000 추가 확인
- 서버 재시작 후 application.yml 기본값(설정 덮어쓰기 없이)으로 PIN 4회차: 1~3회차와 **짝별 불일치 0** (goal·verdict·acceptedMoves), 응답 평균 892 ms·최대 1437 ms
- 동시 실행 (PIN 검사 2개를 한꺼번에 → 풀의 엔진 2개가 같이 분석): 두 결과 모두 1회차와 **불일치 0**, 응답 평균 912·898 ms, 최대 1581·1460 ms
- backend `./gradlew test --rerun-tasks` **5회 모두 84개 통과·실패 0·건너뜀 0** (83 + goCommand 단위 테스트. StockfishGradingTest도 500k로)

### 변경 전 → 후 요약 (이 컨테이너, 4코어)
| 항목 | 변경 전 `go movetime 1000` | 변경 후 `go nodes 500000 movetime 1000` |
|---|---|---|
| PIN 282수 3회: 한 번이라도 다른 수 (goal / verdict / acceptedMoves) | 5 / 0 / 9 (합 14) | **0 / 0 / 0** (재시작·동시 실행 포함 6회) |
| PIN verdict 분포 | CORRECT 55, ACCEPTED 227 | 같음 (수마다 비교해 바뀐 수 0) |
| PIN goal (BEST / MATE / WIN_MATERIAL) | 22~27 / 71 / 184~189 | 27 / 70 / 185 (1초 다수결과 다른 수 15) |
| 메이트 정답 흐름 / 정답 아닌 첫 수 | 44/44 / 44/44 | 44/44 / 44/44 |
| 경계 (Lichess, 느린 메이트 후보) | 0개 | 0개 |
| 4~6수 메이트 경계 72수 | 72/72 (3회 평가값 같은 수 65) | 72/72 (72) |
| 응답 시간 PIN 평균 / 최대 | 1766 / 2044 ms | 892~977 / 1437~1789 ms |
| 응답 최대 (메이트 / 긴 메이트 경계) | 2.02 / 2.02 s | 1.07 / 1.02 s |
| 분석 1회 최대 (직접 측정) | 1000 ms (항상 1초를 다 씀) | 810 ms |
| backend 테스트 | 83 통과 | 84 통과 × 5회, 건너뜀 0 |

### 사용자 PC(Windows Docker)에서 확인할 것 — 이 기기에서도 50만 노드가 1초보다 먼저 닿는지
```bash
docker compose up -d --build
docker compose cp experiments/node_limit_check.sh backend:/tmp/node_limit_check.sh
docker compose exec -T backend sh /tmp/node_limit_check.sh 500000   # PowerShell에는 < 입력 돌리기가 없어 파일을 컨테이너에 복사해 실행
```
- 마지막 줄이 `N=500000: N에 먼저 닿음 8/8`이면 이 기기에서도 채점이 실행마다 같음. `1초 먼저 (!)` 줄이 있으면 그 포지션류는 이 기기에서 여전히 흔들릴 수 있음
  (time 값이 1000 근처) → 결과와 함께 알려 주면 N을 다시 정함 (HANDOFF 질문)
- 이 컨테이너 결과: 8/8, time 181~794 ms
- **사용자 PC 결과 (2026-12-08, 새 Windows PC, Docker Desktop, 작업 브랜치 claude/gracious-clarke-sijioy 빌드, 사용자 보고)**: **8/8 N 먼저**, time **140~513 ms**
  (같은 포지션 클라우드 181~794 ms → 이 PC가 약 1.4~1.6배 빠름, 1초까지 여유 약 2배).
  포지션별 최종 nodes가 클라우드와 **8개 모두 정확히 같음** (500483, 500469, 500464, 500351, 500154, 500280, 500203, 500811)
  → 두 기기의 탐색이 같은 경로를 밟았다는 근거 (추론: 같은 바이너리·같은 설정이면 기기와 무관하게 같은 채점 결과. 채점 응답 자체를 두 기기에서 비교하지는 않음).
  CPU 모델·`stockfish compiler`가 고른 경로는 보고에 없음(미확인)

## 2026-12-08 — Docker 이미지 상대 e2e (사용자 Windows PC)
- 새 Windows PC, Docker Desktop, 작업 브랜치 claude/gracious-clarke-sijioy를 `docker compose up -d --build`로 빌드·실행 (빌드 약 49초, recognizer healthy)
- `node frontend/e2e/recognize_flow.cjs http://localhost:18080/` → **14/14 PASS** (사용자 보고). 배포용 이미지에서 메인 흐름(업로드 → 인식 → 확인/수정 → 채점) 자동 확인은 처음
- 방법 (PowerShell): Playwright는 저장소 밖 `~\e2e-tools`에 설치 (`npm.cmd install playwright`, `npx.cmd playwright install chromium` — 실행 정책이 npm.ps1을 막아서 .cmd 사용),
  `$env:NODE_PATH="$HOME\e2e-tools\node_modules"` 후 `node "$HOME\chess-puzzle\frontend\e2e\recognize_flow.cjs" http://localhost:18080/` (PowerShell은 node 인자의 `~`를 바꾸지 않음 → `$HOME`)

## 2026-12-08 — Stockfish 19 파일 sha256: GitHub 릴리스 asset digest와 대조 (사용자 브라우저)
- sf_19 릴리스 페이지 `stockfish-linux-x86-64-universal.tar.gz` digest `sha256:9defc0d4e55d49c65a6d042f3e571a39fcea499ade6dbe741b53b8c65e03611f`
  = 고정값(DECISIONS "Stockfish 버전 고정", Dockerfile·setup script) **일치** (문자열 비교로 확인)
- arm64-universal: 사용자가 처음 페이지에서 읽은 값(`47c34963…`)은 고정값과 달랐으나, 사용자 PC에서 같은 다운로드 주소로 받아 `Get-FileHash` → **`fe26cfd1…` = 고정값 일치** (사용자 보고, 2026-12-08)
  → 페이지에서 다른 asset 줄의 값을 읽은 것으로 판단. 클라우드 재다운로드도 `fe26cfd1…2bac01`(같은 날). 사용자 PC 직접 다운로드는 프록시를 거치지 않으므로 클라우드 다운로드와 독립적인 확인

## 2026-12-08 — 실제 브라우저 확인 (사용자 Windows PC, Docker 이미지)
- Edge: http://localhost:18080/ 에서 동작 (사용자 보고 "됐어" — 파일 업로드·붙여넣기 각각의 세부는 보고에 없음)
- 아이폰 + Safari (같은 Wi-Fi, http://PC주소:18080/): **접속·화면 캡쳐 이미지 인식 양호** (사용자 보고)
  - **카메라로 찍은 사진은 인식이 잘 안 됨** (사용자 보고, 사진 표본은 아직 받지 못함)
    → 코드상 원인(확인): 판 찾기가 판을 "축에 맞춘 정사각형(x, y, 크기)"으로만 찾고 `_warp_board`도 확대·이동만 함(회전·원근 보정 없음).
    화면 캡쳐·스캔은 판이 정사각형으로 찍히지만, 사진은 기울기·원근으로 사다리꼴이 되어 칸 격자가 어긋남. 조명·그림자·흐림도 추가 요인일 것(추정, 미측정)
  - EXIF 회전: OpenCV 5.1 `imdecode(IMREAD_COLOR)`는 EXIF 방향을 적용함(기본 동작) → 세로·가로 회전 자체는 원인 아닐 것(추정, 아이폰 사진으로 미확인)
  - **"분석 퀄리티가 이상함"** → 사례 받음: 실제로는 **인식 문제**. 아래 "체스 앱 스크린샷 인식 실패"

## 2026-12-08 — 체스 앱 스크린샷 인식 실패 (사용자 아이폰 사례 1장, 저장소 미포함)
- 입력: 아이폰 체스 앱 Game Review 화면 스크린샷 (924×2000 webp, 흑 시점, 초록 판, cburnett이 아닌 기물 세트, 코치 말풍선·평가 막대·칸 강조·"!!" 표시 포함)
- 정답 배치 (사용자 원본 화면에서 읽음): `4r3/2p2kpp/p4n2/3P4/2Pq1B2/3b4/1P4PP/3R1Q1K` (기물 18개)
- 결과 (사용자 화면 = 클라우드 재현 동일): `4r3/5k1p/p7/8/8/3b4/1P5P/8`, flipped=true, 판 (0, 646, 924) — **기물 18개 중 7개만**, 흰 킹·퀸·룩·비숍 등 11개 놓침 ("흰 킹 0개" 경고는 정상 표시)
- 원인 (확인):
  - 판 찾기·방향 추정·칸 격자는 정확 (펼친 판 이미지를 눈으로 확인: 격자선이 칸 경계와 일치)
  - 기물 분류가 cburnett 템플릿 비교뿐이라 다른 기물 세트에서 실패: 놓친 칸 대부분이 "빈 칸 오차"(11~31)가 "가장 가까운 cburnett 기물 오차"(21~33)보다 작아 빈 칸으로 판정.
    정답 기물의 템플릿 오차가 가장 작은 경우도 드묾 (h1 K 43.4인데 P 30.7이 최소 등 → 종류도 틀림)
  - 빈 칸 vs 기물 있는 칸은 분리됨: 빈 칸의 "빈 칸 오차"는 모두 8 미만(강조 칸 포함), 기물 칸은 11 이상 → 점유 판정만은 문턱값으로 가능해 보임 (표본 1장, 추정)
- 결론: 1차 설계 범위("cburnett 기물만")의 한계. 화면 캡쳐 경로가 Lichess 기본(cburnett) 외 앱·기물 세트에서 동작하지 않음

## 2026-12-08 — 메이트 퍼즐 길이 분포 (Lichess 퍼즐 DB 전체, CC0, 2026-12-01판)
`database.lichess.org/lichess_db_puzzle.csv.zst` 전체 6,217,718개 중 `mate` 테마 1,976,781개. N = 정답 수순의 내 수 개수 (Lichess `mateIn5` 태그는 5수 이상 전부라 수순 길이로 다시 셈)

| N | 퍼즐 수 | 레이팅 25% / 중앙 / 75% |
|---|---|---|
| 1 | 917,786 | 696 / 905 / 1119 |
| 2 | 823,002 | 855 / 1081 / 1346 |
| 3 | 200,356 | 1076 / 1324 / 1645 |
| 4 | 29,342 | 1435 / 1702 / 2003 |
| 5 | 4,769 | 1697 / 1992 / 2264 |
| 6 | 1,087 | 1898 / 2170 / 2394 |
| 7~11 | 439 | 중앙 2317~2556 |
- 누적: 3수 이하 98.20% (플레이 수 기준 93.75%), **4수 이하 99.68% (플레이 98.60%)**, 5수 이하 99.92%
- 레이팅 구간별 4수 이하 비율: ~1200 100.0%, 1200~1500 99.8%, 1500~1800 99.4%, 1800~2100 97.7%, 2100~ 87.2%
- 재현: 위 파일을 받아 Themes에 `mate`가 있는 행의 `len(Moves)//2`별로 집계 (스크립트는 일회성이라 저장소에 넣지 않음, 이 절의 정의로 다시 만들 수 있음)

## 2026-12-08 — 책 판 옆 ● → 흑 차례 인식

### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle)
- `/usr/games/stockfish compiler` 1줄 = Stockfish 19
- recognizer `pip install -r requirements-dev.txt` 후 `python3 -m pytest -q` **45개 통과**. backend `./gradlew test` **84개, 건너뜀 0, 실패 0** (첫 실행에 Maven 오류 없음)
- 책 이미지 4장 tmp-images에서 recognizer/local/로 꺼냄 (커밋 안 함)
- 기준선: eval_book 판 23 중 완전 일치 22, 빈칸/기물 1471/1471, 기물 417/418 (18.8초) / eval_perturb 15종 **직전 기록("속도 조건 재측정")과 모든 줄 같음** (5분 18초)

### ① ● 조사 (책 4장 23판, 사람이 확대해 확인 + 판 둘레 띠의 어두운 덩어리 측정)
- ● 있는 판 **4개**: 064901 1·8·9번째(A형), image.png(컬러 인쇄). 없는 판 19개: 064901 나머지 6, 064919 12(B형), 064926 1. 정답: experiments/book_check/turn_truth.json (**사용자 확인 전**)
- 위치: 4개 모두 **판 오른쪽, 8랭크(맨 위 줄) 높이**. 중심 = 판 왼쪽 위 기준 (1.046~1.049, 0.044~0.065) × 판 크기. 판 오른쪽 변과의 틈 0.16~0.20칸(약 4~5px)
- 크기·모양: 지름 11~12px = **0.45~0.49칸**, 채움 비율(넓이/상자) 0.72~0.80(원 0.785), 가로세로 거의 1. 진한 검정 무채색(image.png도 BGR 약 (67,68,75))
- 다른 표시: A형(064901)은 판 둘레 1.2칸 안에 ● 말고 아무것도 없음 (좌표 글자 없음). B형(064919)·064926은 **오른쪽 같은 자리에 랭크 숫자**(8이 4×7px, 0.33~0.39칸, 채움 0.57~0.68, 가로세로 약 0.6), 아래에 a~h, 왼쪽 위에 문제 번호
  → 위치·크기만으로는 "8"과 ●가 비슷 → 가로세로 비·원 모양으로 갈라야 함. 이웃 판(2~3칸 떨어짐)의 기물·테두리는 탐색 띠(1칸) 밖
- 23판 모두 책 경로(`_is_book`)로 읽힘 (cburnett 오차 23.4~46.3, 채도 0~2)
- 한계: ● 있는 판이 4개(책 2종 중 1종 + 컬러 1장, 모두 같은 위치) → 변형 15종으로 표본을 넓혀 측정. 다른 책의 ● 위치(아래쪽 옆·위쪽)는 미확인

### ② ● 판정 정확도 (experiments/book_check/eval_turn.py, 책 4장 23판 × 원본+변형 15종)
- ● 있는 판 4 × 16 = 64 중 원본 제외 변형 60, 없는 판 19 × 15 = 285 (원본 포함 표는 아래 그대로)

| 변형 | 찾음 (● 4판) | 오탐 (● 없는 19판) |
|---|---|---|
| 원본 | 4/4 | 0/19 |
| 축소 0.8 · 0.65 · 0.5 | 4/4 · 4/4 · 4/4 | 0 |
| 확대 1.2 · 1.3 · 1.5 · 2.0 | 모두 4/4 | 0 |
| JPEG 70 · 60 · 45, 0.8+JPEG70 | 모두 4/4 | 0 |
| 어둡게 γ1.6 | **3/4** (064901 9번째 놓침) | 0 |
| 밝게 γ0.6, 대비 0.6 | 4/4 · 4/4 | 0 |
| **합계 (변형 15종)** | **59/60** | **0/285** |
- 방향 auto(화면과 같음)·white(고정) 두 번 모두 같은 결과. auto에서 뒤집힘으로 읽힌 판(원본 1, 축소 0.5 2, 밝게 3)은 모두 ● 없는 판이라 결과에 영향 없음
- 놓친 1개: 어둡게 γ1.6에서 그 판이 책 경로가 아님(cburnett 오차 16.7 < 20) → 화면 캡쳐로 읽혀 ●를 찾지 않음. 그 판은 기물도 틀리게 읽힘. 책 경로 조건은 바꾸지 않음 (기물 인식 결과가 바뀜)
- 모양 특징 여유 (위치·크기 창에 든 덩어리, 변형 15종): ● 60개 가로세로 0.83~1.0, 채움 0.72~0.93, 구멍 0, 원 겹침 0.86~0.98, 진하기 0.88~1.14, 무채색(0~7.2) /
  다른 덩어리 170개(B형 랭크 숫자 8·7, 064926 8 옆 점 등)는 기준 5개(가로세로 ≥0.8, 채움 0.65~0.95, 구멍 ≤5%, 원 겹침 ≥0.8, 진하기 ≥0.75) 중 **3개 이상 탈락** (원 겹침 최대 0.74)
- 시행착오: (a) 띠를 판 바깥 1px부터 잡았더니 축소 0.5에서 찾은 판 영역이 실제보다 커 ●가 띠 경계에 걸림(2/4) → 띠를 판 안 0.25칸부터, 중심만 판 밖 조건으로.
  (b) 채움 상한 0.92 → 어둡게 image.png ●(0.93) 놓침 → 0.95 (꽉 찬 사각형 1.0은 여전히 제외, 원 겹침 0.785로도 제외)

### ③ 오탐·기존 결과 회귀
- 사이트 화면 렌더 (experiments/recognizer_check.py 200장, "차례 채움" 열 추가 — auto·고정 방향 둘 다 셈):
| 시드 | 판 일치 | 칸 오류 | 방향 자동 | 틀렸는데 불확실 표시 안 됨 | **차례 채움(오탐)** | 평균(렌더 포함) |
|---|---|---|---|---|---|---|
| 20261206 | 200/200 | 0 | 197/200 | 0 | **0** | 968 ms |
| 20261207 | 200/200 | 0 | 197/200 | 0 | **0** | 957 ms |
| 777 | 200/200 | 0 | 197/200 | 0 | **0** | 950 ms |
| 42 | 200/200 | 0 | 197/200 | 0 | **0** | 882 ms |
  정확도 열은 지난 기록("속도 조건 재측정")과 같음
- recognizer/tests/fixtures 화면 캡쳐 9장(gen_* 7, ui_page 2): turn 모두 null. partial_board는 판 없음(그대로)
- 책 기물 결과: eval_book 22/23·기물 417/418 그대로, eval_perturb 15종 **기준선 출력과 diff 없음** (5분 21초) → 기물 배치 변화 0
- recognizer 테스트 **81개** 통과 (45 → +36: tests/test_turn.py 35, test_api.py 응답 `turn` 1)

### ④ 속도 (experiments/recognizer_speed.py, 변경 전 f8ae12d ↔ 변경 후 번갈아 2회씩, 같은 컨테이너)
| 대상 | 변경 전 | 변경 후 |
|---|---|---|
| 064901 (9판) recognize_all 3회 평균 | 8.37 / 8.16 s | 8.10 / 9.12 s |
| 064919 (12판) | 8.27 / 8.51 s | 8.11 / 8.42 s |
| 064926 (1판) | 0.63 / 0.82 s | 0.68 / 0.77 s |
| image.png (1판) | 0.92 / 1.00 s | 0.97 / 1.02 s |
| 사이트 렌더 60장 recognize 평균 (시드 42) | 760 / 811 ms | 791 / 827 ms |
- 차이는 같은 코드끼리의 흔들림(최대 약 ±10%) 안. `find_marker`만 따로 재면 책 판 하나에 **0.3~0.7ms** (50회 평균) — 판 읽기(판당 수백 ms)에 비해 무시할 수준.
  사이트 캡쳐는 책 경로가 아니어서 `find_marker`를 부르지 않음

### ⑤ 화면·e2e
- e2e (`node frontend/e2e/recognize_flow.cjs`, 두 서버 새로 띄움, bootJar): **16/16** (기존 14 + 새 2: 합성 책 페이지 ●→흑 미리 고름·자동 표시·없는 판은 비움 /
  차례를 바꾸면 표시 사라짐·판 뒤집기면 비움·되돌리기로 복원·흑 차례로 풀이 시작). 입력: recognizer/tests/fixtures/book_synth_turn.png (합성)
- 스크린샷 docs/screenshots/recognize-6-turn-marker.png (Playwright, 직접 확인: 흑 라디오 선택, "● 이미지에서 읽음 — 확인하세요", 판 목록 "판 2 ●흑").
  recognize-1~5도 다시 찍음(차례 칸 제목이 "차례 (확인 필수)"로 바뀜)
- backend `./gradlew test` 84개 통과·건너뜀 0 (backend 코드 변경 없음)
- 실제 책 이미지로 화면 확인은 못 함(책 이미지는 저장소·e2e에 넣지 않음) — recognizer 단에서 4판 확인으로 대신

## 2026-12-08 — ● 없음 → 백 차례 (`turn: "w"`)
### ① eval_turn (책 4장 23판 × 원본+변형 15종 = 흑 60·백 285)
| 방향 | 흑 b/w/null | 백 w/b/null | 틀린 차례 |
|---|---|---|---|
| auto | 59/0/1 | 181/0/104 | **0** |
| white 고정 | 59/0/1 | 192/0/93 | **0** |
- 원본만: 흑 4/4, 백 17/19 (null 2: 4919#9 뒤집힘, 4926#0 ● 자리가 이미지 밖)
- null 주된 이유: 4919의 축소(x0.8·x0.65·x0.5)·light 변형에서 "판 오른쪽 옆의 속이 찬 잉크"·"●와 비슷한 덩어리"
- 앞선 느슨한 설계(속이 찬 잉크 검사 없음)는 백 244/285였으나 아래 스트레스에서 ●가 있는데 "w"가 나와 버림
### ② 스트레스 (experiments/book_check/stress_turn.py — 실제 ● 지우고 가짜 ● 그림, 23판씩)
- 기준 ●(지름 0.45·틈 0.18): b 22/23, w 0 · 그리지 않음: w 21/23, null 2 (4926 판 오른쪽 잘림)
- 옅기(alpha ≤ 0.6)·흐림·높이 어긋남·숫자와 붙음·판 사이: w 0
- 틈 0.7~1.2칸: w 0 (● 자리 전체가 보여야 "w"로 바꾼 뒤)
- 남은 "w": 지름 0.15~0.25칸 점을 4919 랭크 숫자 위에 겹쳐 그림(w 7~11/23), 틈 1.6·2.2칸(판에서 멂, 정의 밖). 숫자 옆(틈 0.55)의 작은 점은 w 0~1
### ③ 회귀
- pytest 86 통과 · recognizer_check 200장(seed 20261206): 배치 200/200, 칸 오류 0, 차례 채움(오탐) 0
- 배치·방향 코드(recognize.py 판 찾기·칸 분류)는 이번에 바뀌지 않음 (turn.py만)
### ④ 화면·e2e
- e2e 16/16 (합성 책 페이지: 판 1·3 = 백 미리 고름 + "이미지에서 읽음", 판 2 = 흑). 스크린샷 docs/screenshots/recognize-7-turn-white.png 직접 확인

## 2026-12-08 — e2e: 풀이 중 불법 수 거부 + Docker 전체 실행
### 불법 수 (frontend/e2e/recognize_flow.cjs 새 단계)
- 포지션 `3rk3/4r3/8/8/8/8/4BP2/R3K3 w`: 킹 e1을 집으면 표시 1칸(f1)만, 핀 걸린 비숍 e2는 0칸
- 끌어 놓기 거부 6가지: 킹 → d1·d2(체크 칸), 룩 a1 → e1(자기 킹), 킹 → f2(자기 폰), 비숍 e2 → d3(핀), 폰 f2 → f1(뒤로) — 수 목록 0, 기물 제자리, FEN 그대로
- 합법수 Kf1은 받아 채점까지 감. 서버도 불법 수는 400 ILLEGAL_MOVE (`e1d1`, curl 확인) — 화면·서버 두 겹
- 직접 띄운 서버(bootJar + uvicorn)에서 17/17 두 번
### Docker (docker compose, 이 클라우드 컨테이너)
- 컨테이너 안은 에이전트 프록시 CA를 몰라 그냥 빌드하면 pip·Gradle이 인증서 오류 → experiments/docker_cloud_build.sh(임시 사본에 CA·프록시만 추가, 저장소 Dockerfile 그대로)
- 빌드: Stockfish 19 체크섬 OK. `docker compose up -d --no-build` → backend·recognizer healthy
- **e2e 17/17** (http://localhost:8080/, 업로드 → 인식 서버 중계 → 채점 전부 컨테이너)
- `docker compose stop recognizer` → `/api/recognize` 503 RECOGNIZER_UNAVAILABLE, 채점(`/api/grade` d1d8 MATE 1) CORRECT 그대로
- recognizer 컨테이너는 바깥으로 못 나감(이름 풀이 실패) — internal 망 확인

## 2026-12-08 — SKEWER 감지: Lichess 실제 퍼즐 (CC0)

### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle)
- `/usr/games/stockfish compiler` = Stockfish 19. backend `./gradlew test` **84개 통과, 건너뜀 0**
- PIN 기준선 `lichess_pin_check.py`: pin 첫 수 22/60, 대조군 첫 수 6/60, 서버≠Python 0 — 지난 기록과 같음
- 표본 추출 experiments/lichess_theme_check.py `extract` (DB 앞 60만 행, 인기 ≥ 80·플레이 ≥ 300, seed 20261206)로 `pin`을 다시 뽑으면
  lichess_pin_sample.json과 **120개 모두 같은 순서로 일치** → 같은 방법으로 skewer·discoveredAttack·hangingPiece 표본 (DB 2026-12-08 받음, 앞부분만 사용)

### 단위 테스트 (TacticDetectorTest +8, GradingJudgeTest +1)
| 사례 | FEN / 수 | 기대 |
|---|---|---|
| 절대 스큐어 (킹→퀸) | q7/8/8/3k4/6B1/8/8/4K3 w, Bf3+ | SKEWER |
| 상대 스큐어 (퀸→보호 없는 룩) | 3r2k1/8/8/3q4/8/8/8/R5K1 w, Rd1 | SKEWER |
| 흑 차례 | 3bk3/8/8/8/8/4K3/8/6Q1 b, Bb6+ | SKEWER |
| 뒤가 보호되고 더 쌈 / 뒤가 폰 | 3rk3/…/Q5K1 w Qd1, 6k1/3p4/3n4/…/R5K1 w Rd1 | 없음 |
| 앞뒤 같은 값 (룩·룩) | 3r2k1/8/8/3r4/…/R5K1 w, Rd1 | 없음 |
| 이미 있던 스큐어 (다른 수 / 같은 줄 전진) | 3r2k1/8/8/3q4/8/8/8/3R2K1 w, Kh1, Rd2 | 없음 |
| 디스커버드 스큐어 | 3r2k1/8/8/3q4/8/3N4/8/3R2K1 w, Nf2 | SKEWER |
| PIN과 동시 | 3n4/6k1/3q4/4n3/7Q/8/8/K7 w, Qd4 | PIN, SKEWER |
- 기존 GradingJudgeTest `sameResultWithoutThemeIsAccepted`(r3k3/8/8/3N4/8/8/8/4K2R w, Rh8+, theme=FORK): 판정 ACCEPTED 그대로, themesFound가 [] → **[SKEWER]** (Rh8+는 킹 e8 → 룩 a8 스큐어가 맞음, 기대값 갱신)
- 전체 **93개 통과, 건너뜀 0** (2회)

### Lichess skewer 60 + 대조군 60 (theme=SKEWER, 내 수 전부)
- 재현: 서버 실행 후 `python3 experiments/lichess_theme_check.py check experiments/data/lichess_skewer_sample.json SKEWER 결과.json`, 분류 `... misses 결과.json experiments/data/lichess_skewer_sample.json`
| 항목 | 결과 |
|---|---|
| 서버 감지 vs Python 독립 계산 | 320수(165+155) 모두 일치 |
| skewer 60: 첫 수 SKEWER | **36** (첫 수 verdict CORRECT 36 ⇔ 감지 36, WRONG 0) |
| skewer 60: 이후 수에서 처음 SKEWER | 23 |
| skewer 60: 끝까지 감지 안 됨 | 1 (5cZtd: 앞 나이트 → 뒤 **폰** — 정의상 폰 제외) |
| 첫 수 놓침 24 분류 | 23 = 스큐어를 거는 수가 **두 번째 이후 수**(첫 수는 준비: 프로모션·체크로 킹 몰기·교환 등) — 그 수에서는 모두 감지. 1 = 뒤가 폰. 정의로 설명 안 되는 놓침 0 |
| 대조군 60: SKEWER | 5 (첫 수 3, 이후 2) — 모두 기하상 실제 스큐어. 2BpOC Rf8+(킹 g8→룩 h8)·10YI6 Rh6+(킹 h4→룩 h2): 킹이 비키며 뒤 룩을 지켜 교환으로 끝남(Lichess는 비킨 뒤 보호를 봐서 태그 안 함). 0BShW Rd8(퀸 d2→룩 d1), 0UQCT Qxh8+(킹 c8→룩 a8), 37LBG Qxg2+(킹 f2→비숍 d2): 풀이 중 생기는 부수 스큐어 |
| 반복 | 같은 표본 2회: 수별 verdict·themesFound 차이 0 |
| FORK·PIN 영향 | PIN 표본 282수 재채점: SKEWER를 뺀 themesFound·verdict가 기준선과 **차이 0** (SKEWER가 함께 나온 수 9) |
- 변형 비교(같은 표본, Python): 앞 기물을 보호자로 셈 → skewer 첫 수 35·어느 수든 56, 대조군 첫 수 1·어느 수든 3 / 뒤 폰 허용 → 첫 수 37, 대조군 3 / "잡을 만함" 조건 없음 → 40, 대조군 6. 정의는 그대로(DECISIONS)
- 화면(Playwright, experiments/theme_ui_check.cjs): r3k3/8/8/3N4/8/8/8/4K2R w, 목표 기물 이득, 연습 전술 "스큐어 (SKEWER)"(미지원 표기 없음, 라벨 "현재 감지는 포크·핀·스큐어")
  → Rh8+ "퍼즐 정답 · CORRECT"·감지 SKEWER, Nc7+ "퍼즐 인정 · ACCEPTED"·"목표 전술(SKEWER)을 쓰지 않았습니다". 콘솔 오류 0. 스크린샷 docs/screenshots/skewer-correct.png
- 한계: 60+60 표본. Lichess 태그는 결과(뒤 기물을 실제로 잡음) 기준이라 일치율이 곧 정확도는 아님

## 2026-12-08 — DISCOVERED_ATTACK 감지: Lichess 실제 퍼즐 (CC0)
### 테스트
- TacticDetectorTest +7: 디스커버드 체크(4k3/8/8/8/4N3/8/8/K3R3 w, Nc5), 더 비싼 기물(6k1/6q1/8/8/3N4/8/1B6/K7 w, Nb5), 가치 없는 목표(보호받는 같은 값 나이트 / 폰) 없음,
  움직인 기물 자신의 공격(Ra8+ / 캐슬링 룩 f1) 없음, 이미 공격 중인 목표 없음, FORK와 동시(4k3/1r6/8/8/4N3/8/8/K3R3 w, Nd6+), 흑 차례(3qk3/8/8/3n4/8/8/3B4/6K1 b, Nc3)
- 기존 사례 두 개의 감지 목록이 늘어남(PIN·SKEWER 판정은 그대로): `discoveredPinCounts` Nb5→a3 = PIN + **DISCOVERED_ATTACK**(비숍이 보호 없는 나이트 c6을 새로 공격),
  `discoveredSkewerCounts` Nf2 = SKEWER + **DISCOVERED_ATTACK**(룩이 퀸을 새로 공격)
- StockfishGradingTest +1 `discoveredCheckWinsQueen` (4k3/8/8/7q/4N3/8/8/K2BR3 w, 목표 기물 이득, theme=DISCOVERED_ATTACK): Ng3+ CORRECT, Bxh5 ACCEPTED
- 전체 **101개 통과, 건너뜀 0** (3회)

### Lichess discoveredAttack 60 + 대조군 60 (theme=DISCOVERED_ATTACK)
- 재현: `python3 experiments/lichess_theme_check.py check experiments/data/lichess_discoveredAttack_sample.json DISCOVERED_ATTACK 결과.json` → `misses`로 분류
| 항목 | 결과 |
|---|---|
| 서버 감지 vs Python 독립 계산 | 288수(152+136) 모두 일치 |
| discoveredAttack 60: 첫 수 감지 | **34** (첫 수 verdict CORRECT 34 ⇔ 감지 34, WRONG 0) |
| 이후 수에서 처음 감지 | 16 → 끝까지 감지 안 됨 10 |
| 첫 수 놓침 26 분류 (Lichess cook.py 조건으로 사건 위치 계산) | 16 = Lichess 사건이 두 번째 이후 수(디스커버드 체크 10, 직전 내 수가 연 길로 3번째 수에 잡음 6). 10 = 첫 수가 길을 열었지만 정의 밖: 열린 목표가 **폰** 3(2oOr9·3Hmuj·40jxk), 목표가 **보호받는 같은/더 싼 기물**인데 이중 공격·과부하·메이트로 이김 5(0EmrY·2m79E·1Pziv·3dpqg·15Fh6), 줄이 **상대 응수로** 마저 열림 1(01G4i), **비킨 기물 자신이 지나간 칸**으로 잡는 클리어런스형 1(1iliw, 다음 수에서 감지) — 정의로 설명 안 되는 놓침 0 |
| 대조군 60 | 첫 수 **0**, 이후 수 2 — 3nFiq Ke2(룩 e1이 퀸 h1을 새로 공격), 02uKZ Nxf2(룩 e8이 보호 없는 나이트 e3을 새로 공격): 기하상 실제 디스커버드 어택, Lichess는 그 줄로 잡지 않아 미태그 |
| 반복 | 2회 수별 verdict·themesFound 차이 0 |
| FORK·PIN 영향 | PIN 표본 282수: SKEWER·DISCOVERED_ATTACK을 뺀 themesFound·verdict가 기준선과 차이 0 (DISCOVERED_ATTACK이 나온 수 7) |
- 목표 범위 변형(Python, 같은 표본): 폰 포함 35/대조군 0 · 폰 아닌 아무 목표 40/1 · 아무 목표 44/3 · 체크만 13/0 (첫 수 기준; 어느 수든 51/2 · 57/4 · 60/5 · 23/0, 현재 50/2)
- 덤으로 발견(이번 변경과 무관한 기존 결과 축): 대조군 4dUNY(8/5p2/3kp1pp/pp3P2/3PK1P1/P7/1P5P/8 b, exf5)는 **엔진 최선수와 같은 수인데 WRONG**(BEST 목표).
  루트 분석 −3.78 vs 둔 뒤 재분석 −3.18 → 60cp 차이로 허용 50cp 초과. acceptedMoves에는 같은 수가 들어 있어 응답이 모순. 3회 같은 결과 → HANDOFF 질문
- 화면(Playwright, experiments/theme_ui_check.cjs): 위 Stockfish 테스트 포지션, 연습 전술 "디스커버드 어택 (DISCOVERED_ATTACK)" → Ng3+ CORRECT·감지 DISCOVERED_ATTACK, Bxh5 ACCEPTED·"목표 전술(DISCOVERED_ATTACK)을 쓰지 않았습니다". 콘솔 오류 0. docs/screenshots/discovered-correct.png

## 2026-12-08 — HANGING_PIECE 감지: Lichess 실제 퍼즐 (CC0)
### 테스트
- TacticDetectorTest +6: 보호 없는 나이트 잡기(4k3/8/8/3n4/8/8/8/3RK3 w, Rxd5) / 보호받음·폰·더 싼 기물로 보호받는 기물 잡기(exd5) 없음 /
  비숍 뒤 퀸의 숨은 보호(4k3/8/8/3n4/8/1B6/q7/4K3 w, Bxd5) 없음 / 킹만 공격하는데 내 킹이 지키는 칸(8/8/8/8/8/3k4/3n4/3RK3 w, Rxd2) 감지, 백 킹이 멀면 없음 /
  FORK와 동시(r3k3/2b5/8/3N4/8/8/8/4K3 w, Nxc7+) / 흑 차례
- StockfishGradingTest +1 `takingHangingQueen` (4k3/8/8/7q/4N3/8/8/K2BR3 w, theme=HANGING_PIECE): Bxh5+ CORRECT, Ng3+ ACCEPTED
- 기존 테스트 기대값 변경 없음. 전체 **108개 통과, 건너뜀 0** (3회)

### Lichess hangingPiece 60 + 대조군 60 (theme=HANGING_PIECE)
| 항목 | 결과 |
|---|---|
| 서버 감지 vs Python 독립 계산 | 273수(137+136) 모두 일치 |
| hangingPiece 60: 첫 수 감지 | **60** (CORRECT 60) |
| 대조군 60: 첫 수 감지 | **0** |
| 대조군 60: 이후 수 감지 | 28 퍼즐(2번째 수 20, 3번째 7, 4번째 2) — 포크·핀·디스커버드 뒤 남겨진 기물을 "수확"하는 잡기(잡은 기물 퀸 10·룩 11·비숍 5·나이트 3). 정의상 맞는 감지이고 Lichess는 첫 수만 태그. 화면은 연습 전술을 첫 수에만 적용하므로 판정 영향 없음 |
| 반복 | 2회 수별 차이 0 |
| FORK·PIN 영향 | PIN 표본 282수: FORK·PIN만 남긴 themesFound·verdict가 기준선과 차이 0 (HANGING_PIECE 나온 수 55 — 대부분 풀이 뒤쪽 수확 잡기) |
- 변형(Python): 더 싼 기물로 잡기 포함 → 대조군 첫 수 2·어느 수든 33 / 폰 포함 → 5·38 / 킹 예외 없음 → 0·27. 태그 그룹은 모든 변형에서 60/60
- 해석: Lichess 정의(첫 수가 보호 없는 폰 아닌 기물을 잡음)와 규칙이 거의 같아 60/60·0/60은 "정의대로 구현됨"의 확인이지 독립적 정확도 근거는 아님
- 화면(Playwright): 위 포지션, 연습 전술 "공짜 기물 (HANGING_PIECE)", 라벨 "(첫 수에서 감지해 판정에 반영)" → Bxh5+ CORRECT·감지 HANGING_PIECE, Ng3+ ACCEPTED. 콘솔 오류 0. docs/screenshots/hanging-correct.png

## 2026-12-08 — 전술 감지 확장 마무리 (FORK·PIN·SKEWER·DISCOVERED_ATTACK·HANGING_PIECE 전부 지원)
- 최종 jar로 SKEWER·DISCOVERED_ATTACK 표본 재측정: 각 전술의 verdict·감지가 처음 측정과 수별 차이 0 (총 3회씩 같은 값)
- PIN 기준선(lichess_pin_check)은 SKEWER·DISCOVERED_ATTACK·HANGING_PIECE 추가 후 각각 재실행 → 22/60·6/60, FORK·PIN 감지·verdict 차이 0
- backend **108개 통과, 건너뜀 0** (마지막 3회). e2e `recognize_flow.cjs` **17/17** (인식 서버 포함 직접 실행)
- 요약 (Lichess 표본 60 + 대조군 60, seed 20261206, 첫 수 기준)
| theme | 태그 그룹 첫 수 감지 | 어느 수든 | 대조군 첫 수 | 대조군 어느 수든 | 서버≠Python |
|---|---|---|---|---|---|
| PIN (기존) | 22 | 32 | 6 | 10 | 0 |
| SKEWER | 36 | 59 | 3 | 5 | 0 |
| DISCOVERED_ATTACK | 34 | 50 | 0 | 2 | 0 |
| HANGING_PIECE | 60 | 60 | 0 | 28 (수확 잡기) | 0 |

## 2026-12-08 — BEST: 엔진 최선수면 결과 OK (사용자 결정 반영)
- 변경: GradingService BEST 결과 판정 `ok = playedIsBest || closeToBest(...)`. 허용 범위(50cp)·노드 한도·시간 그대로
- GradingJudgeTest +1 (4dUNY 포지션, 루트 +3.78 / 둔 뒤 +3.18: 최선수 exf5 CORRECT, 최선수 아닌 Ke7은 WRONG 그대로). 전체 **109개 통과, 건너뜀 0** (3회)
- 실제 서버 4dUNY exf5: WRONG → **CORRECT** (3회 같음, acceptedMoves와 모순 해소)
- Lichess 표본 4개(pin·skewer·discoveredAttack·hangingPiece, 내 수 1,077개) 재채점: 판정이 바뀐 수 **3개뿐**, 모두 BEST 목표에서 엔진 최선수가 WRONG이던 수
  (4dUNY exf5, 1vALd 이후 수 d4e5, 3CmMK 이후 수 Qe7 → theme 미사용이라 ACCEPTED). 그 밖의 verdict·themesFound 차이 0, 남은 WRONG 0. 감지 숫자는 위 표와 같음
- e2e 17/17

## 2026-12-08 — 퍼즐 DB 테마 연습 (Lichess 퍼즐 DB, CC0)
### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle, 브랜치 claude/awesome-thompson-cu24oz = pensive-euler 97c0f53 위)
- `/usr/games/stockfish compiler` → Stockfish 19. backend `./gradlew test` **109개 통과, 건너뜀 0**. e2e `recognize_flow.cjs` **17/17** (인식 서버 포함)
- Lichess DB 다시 받음(2026-12-08 판, database.lichess.org). `lichess_theme_check.py extract <db> pin` 결과가 experiments/data/lichess_pin_sample.json과 **같음**(theme 60·대조군 60 행 전부 일치) → 같은 DB 앞부분

### ② 목표(goal) 방식 비교 + theme별 첫 수 통과율 (experiments/build_theme_puzzles.py probe, theme마다 레이팅 4구간 × 25 = 100)
- 후보: DB 앞 60만 행, Popularity ≥ 80, NbPlays ≥ 300, equality 제외(22), mateIn5 이상 제외(137). 구간 <1200 / 1200–1599 / 1600–1999 / ≥2000별 후보 수:
  FORK 17708/13240/9207/5338, PIN 3905/7173/5997/4963, SKEWER 3383/2205/1525/932, DISCOVERED_ATTACK 5479/5919/4481/2949, HANGING_PIECE 4618/3105/2604/1812
- 채점: 루트 = Lichess FEN + Moves[0], 수 = Moves[1], theme = 그 전술. mate 태그는 MATE + mateIn(내 수 개수), 그 밖은 goal 생략(auto)과 WIN_MATERIAL(win) 두 번
| theme | 첫 수 CORRECT | 구간별 (<1200/…/≥2000, 각 25) | 메이트 태그 | 메이트 아님 | ACCEPTED(theme 미감지) | WRONG | 메이트 아님 중 BEST로 채점(엔진 득실 < 2) | auto≠win 판정 | auto가 MATE로 추정 |
|---|---|---|---|---|---|---|---|---|---|
| FORK | **64**/100 | 25/13/13/13 | 5/5 | 59/95 | 36 | 0 | 14 | 0 | 0 |
| PIN | **46**/100 | 14/11/13/8 | 4/19 | 42/81 | 53 | 1 | 10 | 0 | 0 |
| SKEWER | **53**/100 | 21/17/9/6 | 0/0 | 53/100 | 47 | 0 | 11 | 0 | 1 |
| DISCOVERED_ATTACK | **57**/100 | 18/19/12/8 | 6/10 | 51/90 | 43 | 0 | 13 | 0 | 0 |
| HANGING_PIECE | **100**/100 | 25/25/25/25 | 20/20 | 80/80 | 0 | 0 | 5 | 0 | 0 |
- 탈락(CORRECT 아님) 이유는 거의 전부 **첫 수에 그 전술이 감지되지 않음**(ACCEPTED "목표 전술을 쓰지 않았습니다"). 득실 부족 ACCEPTED 0
- WRONG 1: PIN 3ymvi(레이팅 2469, veryLong) — 노드 50만에서 엔진이 Lichess 수를 −1.43, 최선 Ng4를 0.00으로 봄(깊은 퍼즐). 고르기에서 빠짐
- FORK 첫 수 감지(이번 처음 측정): <1200 구간 25/25, 그 위 13/25씩 — 높은 레이팅일수록 포크가 두 번째 이후 수(준비 수 뒤)에 나옴
- **goal 생략 vs WIN_MATERIAL: 판정이 다른 퍼즐 0/446**. 다른 점은 적용 goal 1건 — SKEWER 5jqpV에서 생략 시 엔진이 **MATE, mateIn 13**으로 추정
  (최선이 13수 메이트) → 화면 흐름상 퍼즐이 끝나지 않고 13수 메이트를 끝까지 둬야 함(보장 범위 4수 밖). WIN_MATERIAL이면 메이트도 결과 OK라 같은 CORRECT로 첫 수에 끝남 → **WIN_MATERIAL 채택**(DECISIONS)

### ③ 리소스 생성 (experiments/build_theme_puzzles.py build, theme 하나씩)
| theme | 채점한 후보 | 통과(넣음) | 구간별 통과/채점 (<1200 · 1200–1599 · 1600–1999 · ≥2000) | 메이트 태그 통과/채점 | 메이트 아님 | WRONG | 넣은 메이트 퍼즐 mateIn 분포 | 넣은 것 중 BEST로 채점(득실 < 2) |
|---|---|---|---|---|---|---|---|---|
| FORK | 349 | 200 (57%) | 50/52 · 50/80 · 50/97 · 50/120 | 18/22 | 182/327 | 0 | 18 {2: 14, 3: 2, 4: 2} | 18 |
| PIN | 574 | 200 (35%) | 50/91 · 50/131 · 50/163 · 50/189 | 20/86 | 180/488 | 1 | 20 {1: 8, 2: 8, 3: 3, 4: 1} | 12 |
| SKEWER | 548 | 200 (36%) | 50/58 · 50/89 · 50/161 · 50/240 | 0/0 | 200/548 | 0 | 0 | 13 |
| DISCOVERED_ATTACK | 403 | 200 (50%) | 50/68 · 50/80 · 50/109 · 50/146 | 15/35 | 185/368 | 0 | 15 {1: 1, 2: 8, 3: 4, 4: 2} | 24 |
| HANGING_PIECE | 200 | 200 (100%) | 50/50 · 50/50 · 50/50 · 50/50 | 42/42 | 158/158 | 0 | 42 {1: 28, 2: 11, 3: 3} | 14 |
- 탈락 이유는 WRONG 1(PIN, ② 3ymvi와 같은 유형) 말고 전부 "첫 수에 그 전술 미감지"(ACCEPTED). 레이팅이 높을수록 통과율이 낮음(전술이 준비 수 뒤에 나옴)
- 크기: fork 53,226 · pin 53,833 · skewer 53,006 · discovered_attack 57,103 · hanging_piece 54,632 = **271,800 bytes**(상한 1MB의 26%). PuzzleResourcesTest가 개수·구간·형식·1MB 상한 검사
- 재현: HANGING_PIECE·FORK를 다시 생성 → 파일 **바이트 동일**(cmp). FORK 채점 로그 349개 중 1개(30ygy)만 둔 뒤 평가값이 −4.54/−4.72로 달랐고 판정·감지는 같음
  (노드 한도 전에 1초 상한에 닿은 것으로 추정 — 확인 안 함)

### ④ API·화면·e2e
- backend **121개 통과, 건너뜀 0**(기존 109 + PuzzleLibraryTest 5·PuzzleResourcesTest 2·PuzzleControllerTest 5)
- 실제 서버 curl: random(theme·범위)·{id} 200, theme 없음/MATE/소문자 fork/minRating=x/min>max → 400 BAD_REQUEST(어느 값이 문제인지 문장), 범위 밖·없는 id → 404 PUZZLE_NOT_FOUND
- e2e `recognize_flow.cjs` **21/21**(기존 17 + 테마 연습 4): 고정 퍼즐 4IENT(FORK, 862) — 상대 첫 수 Nxd3 자동·편집 폼 숨김 → Lichess 정답 Ne7+ CORRECT·정답 수순·링크 →
  다시 풀기 cxd3 ACCEPTED("목표 전술(FORK)을 쓰지 않았습니다") → 정답 보기 → 판 수정으로(연습 전 FEN 그대로) → 실제 무작위 PIN 2000~. 콘솔 오류 0.
  스크린샷 docs/screenshots/practice-1-start.png, practice-2-correct.png
- 덤: e2e 도우미 `pieceAt`은 `g[data-square]` 첫 요소를 읽어 이동 테두리 표시(marker)가 있는 칸에서는 null을 줌 → 새 단계는 `g[data-piece]`로 읽음(기존 단계는 그대로)

### ⑤ 화면 흐름 그대로 끝까지 풀기 (experiments/theme_puzzle_flow.py, 넣은 1,000개 전부)
- API `/{id}`로 받아 상대 첫 수 → Lichess 정답 첫 수 채점(goal·mateIn·theme) → 서버 응수가 Lichess와 같으면 Lichess 다음 수, 갈라지면 로컬 Stockfish(노드 50만) 수로 이어 둠
| theme | 첫 수 CORRECT | 이후 수 (verdict) | 엔진으로 이어 둔 수 | 끝 | 메이트 퍼즐 체크메이트까지 |
|---|---|---|---|---|---|
| FORK | **200/200** | 24 (CORRECT 24) | 0 | WIN_MATERIAL 첫 수 164 · BEST 첫 수 18 · 체크메이트 18 | 18/18 |
| PIN | **200/200** | 17 (CORRECT 17) | 0 | 168 · 12 · 20 | 20/20 |
| SKEWER | **200/200** | 0 | 0 | 187 · 13 · 0 | — |
| DISCOVERED_ATTACK | **200/200** | 22 (CORRECT 22) | 0 | 161 · 24 · 15 | 15/15 |
| HANGING_PIECE | **200/200** | 17 (CORRECT 17) | 1 | 144 · 14 · 42 | 42/42 |
- 이후 수 WRONG **0**. 서버 응수가 Lichess와 갈라진 것 1개: 5DdGr(mateIn 3) — Lichess Kf7 대신 서버 Qf8(막기) → 엔진 수 exf8=Q# CORRECT
- 2회차: 5개 theme 모두 1회차와 **수별 차이 0**(수·verdict·goal·mateIn·응수·감지 전술 비교, 1,000퍼즐)

### ⑥ 걸러진 퍼즐 유형 (experiments/build_theme_puzzles.py rejects, theme마다 탈락 퍼즐 40개 seed 고정, Lichess 수순의 내 수마다 theme으로 채점)
| theme | 탈락 | 표본 40개: 그 전술이 처음 감지된 내 수 | 첫 수에 대신 감지된 전술 |
|---|---|---|---|
| FORK | 149 | 2번째 30 · 3번째 6 · 4번째 3 · 7번째 1 · 끝까지 없음 0 | PIN 9, HANGING_PIECE 3, DISCOVERED_ATTACK 2 |
| PIN | 374 | 2번째 14 · 3번째 1 · 4번째 1 · **없음 24** | FORK 6, SKEWER 3, DISCOVERED_ATTACK 1 |
| SKEWER | 348 | 2번째 22 · 3번째 10 · 4번째 2 · 5번째 2 · 없음 4 | FORK 4, PIN 2, HANGING_PIECE 2, DISCOVERED_ATTACK 1 |
| DISCOVERED_ATTACK | 203 | 2번째 13 · 3번째 6 · 4번째 1 · 5번째 1 · **없음 19** | PIN 8, FORK 4 |
- 직접 본 예(끝까지 감지 없음): PIN 4QTJe(Bc4 — Qb3가 이미 걸던 퀸 f7→킹 g8 핀을 비숍이 이어받음: **이미 있던 핀 이용**), PIN 11HiX(Ne5 — Bb5가 이미 묶은 Nd7을 공격: 이미 있던 핀 이용),
  SKEWER 5v5Op(Bf3 — 비숍 g4 뒤가 **폰** h5, 앞뒤 비숍 대 비숍), DISCOVERED_ATTACK 27nnF(Nd7+로 열린 룩 e1의 목표가 **보호받는 같은 값 룩** e8 → 가치 있는 목표 아님, 디플렉션으로 이김)
- 해석: 탈락의 대부분은 전술이 **준비 수(희생·체크·교환) 뒤**에 나오는 퍼즐(FORK 40/40, SKEWER 36/40). PIN·DISCOVERED_ATTACK은 절반가량이 **우리 정의 밖**(이미 있는 핀 이용, 폰·보호받는 같은 값 목표) — 지난 세션 정의 결정과 같은 경계
- 결과: 넣은 퍼즐은 "첫 수에 전술이 바로 보이는" 쪽으로 치우침 — 특히 고레이팅 구간(통과율 21~42%). 짧은 퍼즐 비율(FORK 통과 short 128/200 vs 탈락 short 1/149)

## 2026-12-08 — 테마 연습: 정답 수순 끝까지 (사용자 결정 반영, DECISIONS 같은 날)
### 테스트
- backend **125개**(기존 121 + movesLeft 4: 이어감·1/생략이면 끝·WRONG이면 끝·범위 밖 400), 실패 0·건너뜀 0, 3회
- e2e **21/21** 2회 (연습 단계: 4IENT Ne7+ CORRECT → Lichess 응수 Kf8 자동 → Nxc8 CORRECT → 퍼즐 완료, alt cxd3 ACCEPTED → "남은 내 수 1"로 이어감). 스크린샷 docs/screenshots/practice-*.png 갱신
### 넣은 1,000개를 새 흐름으로 끝까지 (experiments/theme_puzzle_flow.py run, theme 하나씩, 2회)
- 흐름: MATE 아닌 퍼즐은 movesLeft = 정답 수순의 내 수 개수(이후 1씩), goal 매 수 퍼즐 goal. 응수는 Lichess 수순 위면 Lichess 응수

| theme | 퍼즐(메이트) | 첫 수 CORRECT | 이후 수 (전부 Lichess 수) | 적용 goal (이후 수) | 끝 | 모든 수 CORRECT로 끝까지 | 2회 차이 |
|---|---|---|---|---|---|---|---|
| FORK | 200 (18) | 200 | 296 CORRECT | WIN_MATERIAL 231 · BEST 41 · MATE 24 | 수순 끝 182 · 체크메이트 18 | 200/200 | 0 |
| PIN | 200 (20) | 200 | 277 CORRECT | WIN_MATERIAL 242 · BEST 18 · MATE 17 | 수순 끝 180 · 체크메이트 20 | 200/200 | 1 (0XP2X: 서버 응수 d4h4/d4f4만 다름, 둔 응수는 Lichess라 판정 같음) |
| SKEWER | 200 (0) | 200 | 288 CORRECT | WIN_MATERIAL 246 · BEST 42 | 수순 끝 200 | 200/200 | 0 |
| DISCOVERED_ATTACK | 200 (15) | 200 | 267 CORRECT | WIN_MATERIAL 221 · BEST 24 · MATE 22 | 수순 끝 185 · 체크메이트 15 | 200/200 | 0 |
| HANGING_PIECE | 200 (42) | 200 | 254 CORRECT | WIN_MATERIAL 125 · BEST 112 · MATE 17 | 수순 끝 158 · 체크메이트 42 | 200/200 | 0 |

- 합계: **1000/1000 모든 수 CORRECT로 끝까지**, 이후 수 1,382개 WRONG·ACCEPTED 0, 엔진으로 이어 둔 수 0
- 서버 응수 ≠ Lichess 응수: 263/1,382 (19%, FORK 49 · PIN 58 · SKEWER 69 · DA 38 · HP 49) → 화면이 Lichess 응수를 우선하지 않으면 5번에 1번꼴로 Lichess 수순에서 벗어남
- 측정 JSON은 저장소 밖(/home/user/lichess/full_*.json, r2/)

## 2026-12-09 — CI (GitHub Actions) (DECISIONS "CI (GitHub Actions)")
### 시작 전 확인 (환경 chess-puzzle, Stockfish 19, 브랜치 claude/relaxed-dirac-wlg793 = awesome-thompson c665b94 위)
- backend 125(건너뜀 0), recognizer 86, e2e 21/21 — 로컬 컨테이너
- 워크플로 문법: actionlint 1.7.12(MIT) 오류 0. 액션 6개(checkout v7.0.1, setup-java v6.3.0, setup-python v7.1.0, setup-node v7.2.0, cache v6.1.0,
  upload-artifact v7.0.2) 모두 MIT, node24, 커밋 SHA 고정(git ls-remote로 태그 → SHA). push가 workflow 권한으로 거부되지 않음
- 건너뜀 검사 스크립트: 가짜 XML(skipped 1, tests 0)로 실패(exit 1) 확인

### 실행 결과 (job별 소요 시간, ubuntu-24.04 4 vCPU)
| run | 커밋·이벤트 | backend | recognizer | e2e (직접) | docker (빌드 + compose e2e) | 러너 CPU (backend) · 노드 한도 1초 전 도달 · 최대 시간 |
|---|---|---|---|---|---|---|
| 48246080116 | 9a424db push | 성공 85s | 성공 71s | 성공 138s (21/21) | **실패** 230s | Xeon 6975P-C · 8/8 · 480ms |
| 48246784360 | f685273 push | 성공 69s | 성공 124s | 성공 307s (21/21) | 성공 132s (21/21) | EPYC 7763 · 8/8 · 702ms |
| 48249399693 | 9343090 push | 성공 67s (131) | 성공 93s (86) | 성공 76s (22/22) | 성공 141s (22/22) | Xeon 6975P-C · 8/8 · 484ms |
| 48250238250 | 9343090 **workflow_dispatch** | 성공 61s (131) | 성공 91s (86) | 성공 95s (22/22) | 성공 281s (22/22) | Xeon Platinum 8573C · 8/8 · 551ms |
- 첫 실패: docker job `docker compose exec backend stockfish compiler | head -1` — head가 먼저 닫혀 exec가 SIGPIPE로 255, `pipefail`로 실패 → 끝까지 읽는 `sed -n 1p`로 고침
  (composite action의 같은 줄과 lscpu 줄도 같은 위험이라 함께 고침)
- 건너뜀: 모든 실행 backend·recognizer 건너뜀 0. 노드 수는 로컬 컨테이너와 포지션마다 같음(500483 등) → 노드 한도 덕분에 CPU가 달라도 같은 분석
- **러너 CPU는 실행마다 다름**(Intel 2종·AMD 1종). 가장 느린 EPYC 7763에서도 최대 702ms(1초 상한의 70%) → 지금은 흔들림 없음. 더 느린 러너가 걸리면
  워크플로가 경고(annotation)를 남김(실패 아님)
- docker job: 이미지 안 Stockfish 19 확인, 컨테이너 안 노드 한도 8/8, compose(backend 8080 + 내부망 recognizer)에 대고 e2e 전부 통과 → HANDOFF "Docker 전체 실행으로 연습 화면 확인" 해결
- 소요: 전체(가장 긴 job) 약 2~5분. e2e 76~307s, docker 132~281s로 러너·캐시에 따라 차이 큼

## 2026-12-09 — 메이트 연습 모드 (DECISIONS "메이트 연습 모드")
### 후보 (experiments/build_theme_puzzles.py candidates, DB 2026-12-09 받은 앞 32MB = 63.8만 행 중 앞 60만 행)
| 레이팅 구간 | mateIn1 | mateIn2 | mateIn3 | mateIn4 | 계 |
|---|---|---|---|---|---|
| ~1199 | 31,800 | 25,320 | 4,613 | 164 | 61,897 |
| 1200–1599 | 6,584 | 12,407 | 4,247 | 690 | 23,928 |
| 1600–1999 | 1,512 | 5,179 | 2,889 | 743 | 10,323 |
| 2000~ | 37 | 789 | 1,059 | 586 | 2,471 |
- 제외: mate 범위 밖·태그 불일치 506, equality 22 (전술 후보와 합친 수). 기존 전술 5개 후보 수는 이전과 같음
- → 구간 × 50 무작위면 mateIn이 크게 치우침 → **구간 × mateIn 칸마다 15개**로 결정 (DECISIONS)

### 생성 (build MATE --bin 0~3 → assemble, 구간 하나씩 백그라운드)
- **채점 240, 통과 240 (100%), 탈락 0** — 16칸 모두 15/15. 구간당 약 90초(채점 요청 약 0.6초)
- 이후 수 360개 모두 CORRECT. 서버 응수 ≠ Lichess 응수 6/360 (구간 0: 0, 1~3: 각 2) — 화면은 Lichess 응수 우선이라 영향 없음
- 결과: puzzles/mate.json 240개 **63,647 bytes**, 리소스 합계 335,447 bytes (상한 1MB)
- 재현: 4구간을 다시 돌려 assemble → **sha256 동일**(6f999bfd…). 바뀐 스크립트로 HANGING_PIECE 다시 생성 → 기존 파일과 바이트 동일(전술 5개 고르기에 영향 없음)
- 해석: 4수 이하 Lichess 메이트는 노드 50만에서 모든 수가 CORRECT로 판정됨(이전 "메이트 퍼즐 보장 범위"·테마 퍼즐 메이트 95/95와 같은 결과). 고르기 기준이 걸러 낸 것은 없음 —
  기준은 앞으로 판정·엔진 설정이 바뀌었을 때를 위한 안전장치

### API·화면·테스트
- backend **131개**(+6: PracticeKind 대응·메이트 파일 검사·mateIn 필터, 리소스 16칸 × 15, API kind·theme null·mateIn 필터·400), 실패 0·건너뜀 0 — 로컬 3회 + CI 2회
- e2e **22/22** (새 단계: 메이트 고르면 "몇 수" 보임 → 4Lt5I mateIn2 Ne7+ CORRECT(goal MATE·mateIn 2, theme 없음) → Lichess 응수 Qxe7 → Qh7# CORRECT(mateIn 1) → "2수 만에 메이트" →
  판 수정으로 편집 상태 그대로). 스크린샷 docs/screenshots/practice-mate-1-start.png, practice-mate-2-checkmate.png (Playwright로 직접 확인)

### 넣은 240개를 화면 흐름대로 끝까지 (experiments/theme_puzzle_flow.py run MATE, 2회)
- 2회 모두: 첫 수 CORRECT 240, 이후 수 360 CORRECT, **240/240 모든 수 CORRECT + 체크메이트** (mateIn 1~4 각 60/60), 응수 출처 Lichess 360, **2회 수별 차이 0**. 1회 341초
- e2e 22/22 로컬 2회 + CI 4회(직접 2·compose 2, 9343090)

### 기존 5개 전술 다시 끝까지 (theme_puzzle_flow.py, 1회, 바뀐 API·코드에서)
| theme | 첫 수 CORRECT | 이후 수 | 끝 | 모든 수 CORRECT로 끝까지 |
|---|---|---|---|---|
| FORK | 200 | 296 CORRECT | 수순 끝 182 · 체크메이트 18 | 200/200 |
| PIN | 200 | 277 CORRECT | 수순 끝 180 · 체크메이트 20 | 200/200 |
| SKEWER | 200 | 288 CORRECT | 수순 끝 200 | 200/200 |
| DISCOVERED_ATTACK | 200 | 267 CORRECT | 수순 끝 185 · 체크메이트 15 | 200/200 |
| HANGING_PIECE | 200 | 254 CORRECT | 수순 끝 158 · 체크메이트 42 | 200/200 |
- 2026-12-08 표와 이후 수 개수·적용 goal·끝 분포까지 같음 → 연습 종류 분리(PracticeKind)가 기존 전술 연습을 바꾸지 않음
- 측정 JSON은 저장소 밖(/home/user/lichess/: mate_b*.json, regen/, flow_*.json — 컨테이너와 함께 사라짐)

## 2026-12-09 (후반) — 메이트 칸당 25, 다른 수 경로, WIN_MATERIAL 판정 점검
### 메이트 연습 칸당 15 → 25 (build MATE --bin 0~3 --per-cell 25 → assemble)
- 채점 400, 통과 400 (16칸 모두 25/25), 이후 수 600 CORRECT, 서버 응수 ≠ Lichess 9/600. mate.json 400개 **105,630 bytes**(합계 377,430), 기존 240개 모두 포함
- 흐름 2회(theme_puzzle_flow run MATE): **400/400 모든 수 CORRECT + 체크메이트**(mateIn 1~4 각 100/100), 2회 수별 차이 0
- backend 131(건너뜀 0) — PuzzleResourcesTest 칸당 25로

### 다른 수 경로 (theme_puzzle_flow run-alt: 첫 수를 Lichess가 아닌 정답 인정 수로 → 응수는 서버, 이후 내 수는 로컬 Stockfish 최선수)
| 종류 | 퍼즐 | 다른 인정 수 있음 | 첫 수 | 이후 수 | WRONG 없이 끝까지 |
|---|---|---|---|---|---|
| FORK | 200 | 23 | ACCEPTED 23 | 28 CORRECT · 3 WRONG | 20/23 |
| PIN | 200 | 18 | ACCEPTED 18 | 25 · 1 WRONG | 17/18 |
| SKEWER | 200 | 20 | ACCEPTED 20 | 29 · 1 WRONG | 19/20 |
| DISCOVERED_ATTACK | 200 | 13 | ACCEPTED 10 · CORRECT 3 | 19 · 1 WRONG | 12/13 |
| HANGING_PIECE | 200 | 27 | ACCEPTED 26 · CORRECT 1 | 30 · 4 WRONG | 23/27 |
| MATE | 400 | 3 | CORRECT 3 (다른 1수 메이트) | — | 3/3 체크메이트 |
- 흐름 자체(서버 응수로 이어 가기·movesLeft로 끝내기)는 모두 정상 동작 — 끝나지 않음·오류 0
- WRONG 10건의 원인: 첫 "다른 인정 수"가 사실 **지는 수**라 그 뒤 포지션에서 엔진 수도 최선과 50cp 넘게 차이(예 3t7rC a2a4, 00jdm h5h4), 또는 WIN_MATERIAL이
  무승부 끝내기에서 득실만 봄(3wjc6 h1b1 뒤 b1f1: 평가 같음 0.00/0.05인데 득실 +1 < 최선 +4). 4t0rT는 로컬 엔진(MultiPV 1)과 서버(MultiPV 5) 최선이 달라 50cp 밖

### WIN_MATERIAL 판정 점검 (theme_puzzle_flow alt-evals: 전술 1,000개의 첫 수 정답 인정 수 전부 채점, 평가는 **둔 쪽 기준**으로 환산)
- 다른 인정 수(acceptedMoves 중 Lichess 수 아님) **139개(101퍼즐), 전부 최선보다 2.6폰 이상 낮음**(2~4폰 13, 4폰 이상 126). 둔 뒤 평가 ≤ 0이 124개(이기던 판이 지거나 비김)
- Lichess 정답 첫 수 824개(WIN_MATERIAL): 최선보다 최대 **0.78폰** 낮음, 1폰 이상 낮은 것 0 (메이트 평가 3개 제외)
- 원인: WIN_MATERIAL 결과 축은 PV 12반수 기물 득실만 보고 평가값을 보지 않음 → 기물을 얻은 뒤 지는 수(뒤늦은 반격·메이트 위협)도 "결과 OK"(theme 없으면 ACCEPTED/CORRECT)
  - e2e의 4IENT c2d3("결과는 좋지만 포크가 아닌 수")도 이 경우: 평가 -2.75(둔 쪽 기준) / 최선 +5.00
- 제안(적용 안 함 — 판정 규칙 변경은 사용자 결정, HANDOFF 질문): "둔 뒤 평가 ≥ 최선 평가 − 150cp"(메이트 평가는 제외)를 WIN_MATERIAL 결과 OK 조건에 추가.
  이 데이터에서 Lichess 정답 0개, 다른 인정 수 139개 전부가 갈림(경계 0.78 / 2.60 사이 가운데)
- 측정 JSON 저장소 밖 /home/user/lichess/alt/

### 작은 책 판 안내 (experiments/book_check/eval_cellsize.py, 책 4장 × 배율 0.4~2.0 14종, recognizer/local/ = tmp-images 브랜치)
| 칸 px | 판 | 완전 일치 | 틀린 칸 | 판당 | 틀렸는데 불확실 표시 없음 |
|---|---|---|---|---|---|
| <10 | 27 | 4 | 116 | 4.30 | 9 |
| 10~12 | 56 | 15 | 142 | 2.54 | 30 |
| 12~14 | 47 | 22 | 45 | 0.96 | 13 |
| 14~16 | 25 | 16 | 16 | 0.64 | 2 |
| 16~18 | 32 | 16 | 24 | 0.75 | 4 |
| 18~20 | 32 | 19 | 18 | 0.56 | 6 |
| 20~24 | 24 | 18 | 8 | 0.33 | 3 |
| 24~30 | 33 | 30 | 3 | 0.09 | 2 |
| ≥30 | 34 | 31 | 3 | 0.09 | 0 |
- 판 310(책 경로 299), 판 수 불일치로 뺀 페이지 1(0.4배 064919). 원본 칸: 064901·image 24.5, 064919 18, 064926 20
- → 기준 14px. recognizer 88개(+2: 작은 합성 책 판 12px 안내·24px 없음, 화면 캡쳐 경로 없음), API 응답 `notices`
- e2e **23/23**(새 단계: book_synth_turn.png 0.5배 붙여넣기 → 판 3개 ⚠, 주황 "인식 안내: 판이 작습니다(칸 약 12px)", 오류 아님. 실제로 흰 폰이 빠지게 읽힘 — 안내가 필요한 사례).
  스크린샷 docs/screenshots/recognize-8-small-book.png. 메이트 연습 결과 패널 "감지된 전술" 숨김도 e2e에서 확인(practice-mate-2 갱신)

## 2026-12-09 — WIN_MATERIAL 평가 붕괴 검사 적용 (사용자 결정, DECISIONS "WIN_MATERIAL 평가 붕괴")
### 테스트
- backend **136개**(+5 GradingJudgeTest: 붕괴 WRONG·피드백, 경계 ±1cp(750 OK / 749 WRONG, 최선 900), 인정 수에서 빠짐, 최선수 제외, 메이트 평가 제외), 실패 0·건너뜀 0, **3회**
- e2e **23/23** 2회. 4IENT 단계 교체: cxd3 → **WRONG**("기물은 얻지만(+3) 그 뒤 형세가 크게 나빠집니다 … 최선수: Ne7+"), 퍼즐 종료·정답 수순 표시.
  4IENT 합법수 26개 전부 채점 → 결과 OK는 Ne7+뿐 (이전 ACCEPTED 단계의 cxd3은 평가 -2.75 / 최선 +5.00이던 지는 수)
### 리소스 재생성 (build_theme_puzzles.py, 바뀐 판정으로)
- FORK·PIN·SKEWER·DISCOVERED_ATTACK·HANGING_PIECE·MATE 6개 모두 **바이트 동일**(git diff 없음). 채점한 후보 수·통과율도 이전과 같음(FORK 349 · PIN 574/35% · SKEWER 548/36% · DA 403/50% · HP 200)
### 정답 수순 끝까지 (theme_puzzle_flow.py run, 바뀐 판정으로)
- 전술 5개 **1000/1000**, 메이트 **400/400**(체크메이트), 이후 수 WRONG·ACCEPTED 0 — 이전 결과와 verdict·goal·mateIn 모두 같음
- 수정 전 결과와 수별 비교: 차이 3퍼즐(DA 5e7cj, HP 3gSgn·2wnl4) — 모두 **서버 응수 후보(opponentReply)만** 다르고 판정 같음. 화면은 Lichess 응수를 쓰므로 영향 없음.
  응수 계산 코드는 바뀌지 않았고 이전 세션에도 같은 종류 차이(PIN 0XP2X) 기록 → 이번 변경과 무관한 기존 흔들림
### 다른 인정 수 다시 점검 (theme_puzzle_flow.py alt-evals)
- 전술 1,000개 첫 수의 다른 인정 수: **139 → 0** (나쁜 수가 "다른 정답"으로 안내되던 것도 사라짐)
### CI (6a6c9ed)
- pull_request 실행 48330234899: 4 job 초록(backend 136·recognizer 88 건너뜀 0, e2e 23/23 직접·compose, 노드 한도 8/8)
- push 실행 48330223664: docker job만 실패 — Docker 빌드 안 Gradle이 Maven Central에서 **429 Too Many Requests**(같은 커밋 push·PR 실행이 동시에, 이미지 빌드는 캐시 없이 의존성 전부 받음).
  실패 job 재실행(attempt 2)으로 초록, compose e2e 23/23. 코드 문제 아님 — 되풀이되면 docker job을 PR·main에서만 돌리거나 빌드 캐시를 둘 것(HANDOFF)
- 재발 방지(같은 날): docker job의 `docker compose build`가 실패하면 경고를 남기고 60초 뒤 한 번 더 시도 (일시 오류만 넘김, 코드 오류는 두 번째도 실패)

## 2026-12-10 — WIN_MATERIAL 검사: 퍼즐 밖 포지션 (experiments/win_material_guard_check.py)
- 목적: 150cp 평가 붕괴 검사가 사용자 포지션(자유 풀이)에서 좋은 수를 오답으로 만드는지. 퍼즐 루트는 정답이 하나뿐(2순위가 수 폰 나쁨)이라 쓰지 않고,
  연습에 안 뽑힌 Lichess 후보 450개(seed 20261210)의 **정답 첫 수 뒤 상대 응수 1~3순위 → 내 차례** 포지션 1,221개(최선이 메이트 67 제외)
- 로컬 Stockfish(서버와 같은 설정) MultiPV 5의 메이트 아닌 2~5순위 수 654개 → 서버 채점(goal WIN_MATERIAL, goal 생략 — 두 결과 같음)

| 다른 수 (루트 평가 차이) | 수 | CORRECT | ACCEPTED | WRONG | **새 150cp 검사로 WRONG** |
|---|---|---|---|---|---|
| 좋은 수 ≤ 50cp | 311 | 276 | 9 | 26 | **0** |
| 중간 50~150cp | 343 | 184 | 26 | 133 | 1 (54eEg e1e4: 루트 −120cp, 둔 뒤 +6.15 / 최선 +7.84) |
- 결론: 새 검사는 좋은 수를 떨어뜨리지 않음
- **기존 규칙의 약점(발견, 적용 안 함)**: 좋은 수 26개(8%)가 WRONG
  - BEST 16: 이미 크게 이기는 포지션(+5~+8)에서 둔 뒤 재분석이 루트보다 0.6~0.8폰 낮게 나와 50cp 밖 (예 3PpXz e8c8 +5.06 / +5.76)
  - WIN_MATERIAL 10: 평가는 최선과 같거나 높은데 PV 12반수 득실이 기준 미달 (예 0R1Yw c5a5 +6.72 / +6.29, 득실 1/2)
- 수정안 시뮬레이션 (`simulate`, 기존 WRONG에 평가만 보는 추가 인정 조건을 OR로; 나쁜 수 = 수정 전 alt-evals의 2.6폰 이상 나쁜 인정 수 139)

| 수정안 | BEST 좋은 수 구함 | WIN_MATERIAL 좋은 수 구함 | 중간 수 받아들임 (BEST / WM) | 나쁜 수 받아들임 |
|---|---|---|---|---|
| A1 허용 = max(0.5폰, 최선의 10%) | 10/16 | 10/10 | 27/99 / 23/33 | 0/139 |
| A2 최선·둔 수 모두 +3 이상이면 OK | 16/16 | 10/10 | 96/99 / 33/33 | 0/139 |
| B WIN_MATERIAL도 평가 0.5폰 이내면 OK | — | 10/10 | — / 18/33 | 0/139 |
- 측정 JSON 저장소 밖 /home/user/lichess/guard/

## 2026-12-10 — BEST 비율 허용·WIN_MATERIAL 평가 같음 적용 (사용자 결정, DECISIONS "크게 이기는 포지션에서 좋은 수가 WRONG")
### 테스트
- backend **139개**(+3: bestTolerance·closeToBest 경계 720/719 @+8.00, 득실 0이어도 평가 50cp 이내면 CORRECT·51cp면 WRONG, 메이트 평가 제외), 실패 0·건너뜀 0, **3회**
- e2e **23/23** 2회 (화면 변경 없음)
### 리소스·연습 흐름
- 리소스 6개 재생성 **바이트 동일**(후보 수·통과율 같음)
- 정답 수순 끝까지: 전술 **1000/1000**, 메이트 **400/400**. 직전(150cp 적용 후)과 차이 3퍼즐(DA 5e7cj, HP 3gSgn·2wnl4)은 서버 응수만 — 이번 결과는 판정 수정 전 결과와 **0 차이**
  → 이 3퍼즐의 서버 응수는 실행마다 두 값을 오가는 기존 흔들림(판정·화면 영향 없음)
- 첫 수 다른 인정 수(alt-evals): 1,000개 중 0 (그대로 — 퍼즐은 정답이 하나뿐)
### 퍼즐 밖 포지션 (win_material_guard_check.py, 같은 450퍼즐 → 포지션 1,221, 다른 수 654)
| | 수정 전 | 수정 후 |
|---|---|---|
| 좋은 수(≤50cp) WRONG | 26/311 | **6/311** |
| 중간 수(50~150cp) WRONG | 133/343 | 88/343 |
| 150cp 검사로 WRONG | 0 / 1 | 0 / 1 (54eEg e1e4, 루트 −120cp) |
- 같은 (포지션, 수) 653쌍 비교: 판정이 **나빠진 수 0**, 좋아진 수 77(좋은 수 WRONG→CORRECT 20·ACCEPTED→CORRECT 7, 중간 수 WRONG→CORRECT 45·ACCEPTED→CORRECT 5). 시뮬레이션 예측(좋은 수 20개 구함)과 같음
- 남은 좋은 수 WRONG 6: 모두 BEST, 재분석 차이 0.64~0.89폰이 10% 허용(0.57~0.80폰)을 조금 넘음 (예 3PpXz e8c8 +5.06 / +5.76)
- 나쁜 수 표본 139(수정 전 alt-evals)는 시뮬레이션에서 0개 받아들임

## 2026-12-10 — 서버 응수 결정성 (같은 요청인데 opponentReply가 실행마다 바뀜, DECISIONS "서버 응수가 실행마다 바뀌는 원인")
### 시작 전 확인 (새 컨테이너, 환경 chess-puzzle, 브랜치 claude/sweet-darwin-mj413h = main e532165)
- Stockfish 19 (x86-64-avx512icl), `nproc` 4 (Intel Xeon 2.1GHz), backend 139 통과·건너뜀 0, recognizer 88, e2e 23/23, Lichess DB 앞 32MB → 후보 (cand.json)
- 대상 요청 10개 = 퍼즐 4개(DA 5e7cj, HP 3gSgn·2wnl4, PIN 0XP2X)의 Lichess 수순 위 채점 요청 전부 (theme_puzzle_flow.py와 같은 본문). 측정 결과 저장소 밖 /home/user/lichess/rep/, ver/
### ① 서버 재현 (`experiments/reply_repro.sh` + `theme_puzzle_flow.py replies`, 서버를 매번 새로 띄움)
| 조건 | 서버 실행 × 회차 (수마다 응답 수) | 응수가 2종 이상인 수 | 평가값이 2종 이상인 수 | 응답 평균 / 최대 |
|---|---|---|---|---|
| (a) 새 서버 직후 (첫 요청 = 새 프로세스) | 10 × 4 (40) | 0 | 0 | 1,377 / 1,849 ms |
| (b) 다른 요청 150개(HP 첫 수) 뒤 | 5 × 3 (15) | 0 | 0 | — |
| (c) 동시 요청 2개씩 4회 → 이어서 순차 4회 (두 프로세스 번갈아) | 5 × 8 (55) | **1 (2wnl4#1 c5d5 53 / c5d6 2)** | 2 | 1,426 / 1,902 ms |
| (c) 같은 조건 다시 (WARN 로그 추가 후) | 5 × 8 (55) | 0 | 2 (0XP2X#2·#3), WARN 7 | 1,393 / 2,028 ms |
| (c) 같은 조건, **시간 상한 2초** (`--engine.analysis-time-ms=2000`, 대안 A) | 5 × 8 (55) | **0** | **0**, WARN 0 | 1,387 / 2,046 ms |
- 부하 없는 순차 조건의 응수는 예전 1·3회차 값(5e7cj f6h7, 3gSgn f3h3, 2wnl4 c5d5, 0XP2X#2 d4f4). 다른 값은 부하(동시 요청)에서만 나옴
### ② 엔진 직접 (`experiments/engine_determinism_probe.py --server-order`, 서버와 같은 명령 순서·초기화)
- 이력 k = 0·1·10·100 × 서로 다른 이력 2벌 × 같은 프로세스 재사용 2회 = 대상마다 16회: 둔 뒤 bestmove **모두 1종** → H1(프로세스 이력)·H2(새/재사용) 아님.
  Stockfish 19 소스(sf_19): `ucinewgame` → `Engine::search_clear` → TT clear(`generation8 = 0` 포함) + `ThreadPool::clear`(히스토리 전부, `callsCnt`, 시간 관리). 새 프로세스도 UciEngine 생성자에서 `ucinewgame`
- 같은 16회 안에서 5e7cj#1 루트 분석 1회가 **1000ms에 먼저 닿음(nodes 489,743)** → 둔 뒤 평가 −735 / −721. 분석 시간 최대 760~1,000ms (H3)
- 노드 한도 sweep (같은 순서, `go nodes N`): 예전의 "다른 응수"가 50만보다 조금 적은 노드에서 그대로 나옴

| N | 5e7cj#1 | 3gSgn#1 | 2wnl4#1 | 0XP2X#2 |
|---|---|---|---|---|
| 440,000 | **g8h7** | **f3f7** | **c5d6** | **d4h4** |
| 480,000 | g8h7 | f3f7 | c5d6 | d4h4 |
| 490,000 | g8h7 | h2h4 | c5d6 | d4h4 |
| 495,000 | f6h7 | f3h3 | c5d6 | d4f4 |
| **500,000** | f6h7 | f3h3 | c5d5 | d4f4 |
- 같은 요청·같은 노드 수에서 시간 흔들림 (새 프로세스 8개 × 3회): 2wnl4#1 루트 729~1,172ms, 5e7cj#1 루트 598~742ms. 새 프로세스 첫 분석이 체계적으로 느리지는 않음
- 영향 범위: 연습 리소스 첫 수 1,400요청(전술 1,000 + 메이트 400)을 `go nodes 500000`(시간 상한 없이)으로 — 분석 2,663회 50만 노드까지 중앙 602ms, 90% 737ms, 99% 914ms, **최대 1,153ms**,
  ≥ 900ms 33회, **≥ 1,000ms 5회(FORK 4·PIN 1요청)** → 이 요청들은 지금 설정에서 매번 1초 상한에 먼저 닿아 실행마다 결과가 달라질 수 있음(부하가 있으면 더 많아짐)
- **결론: 원인은 1초 시간 상한(H3).** 포지션에 따라 50만 노드에 1초 가까이 걸리고, CPU 흔들림·부하로 1초를 넘는 순간 탐색이 덜 된 상태로 멈춰 응수·평가가 바뀐다. 동점에 가까운 후보(H4)가 이를 키움
### 적용: 시간 상한에 먼저 닿으면 WARN 로그 (판정·응답 그대로)
- 확인: 시간 상한 300ms로 띄운 서버에서 5e7cj#1 요청 → 루트·둔 뒤 WARN 2줄 (nodes 169,411 / 500000 time=300ms ...). 기본 설정에서는 아래처럼 드물게
- backend **141**(+2: `readNodesTime`, `stoppedByTime` 경계 — 한도 먼저 / 일찍 끝남 / 노드 한도 없음 / 값 모름), 실패 0·건너뜀 0
### 검증 (CLAUDE.md "판정·감지 정의를 바꾸면" 수준)
- 리소스 6개 재생성: **바이트 동일**(git diff 없음). 채점한 후보 수 FORK 349·PIN 574·SKEWER 548·DA 403·HP 200, MATE 구간마다 칸 25/25. 재생성 중 WARN 5(루트 1초 먼저, 결과 영향 없음)
- theme_puzzle_flow.py run 전 연습 × 2회 (회차 사이 서버 재시작. 1회차 FORK 뒤 작업 프로세스 재시작으로 서버가 한 번 더 재시작됨):
  전술 **1000/1000**·메이트 **400/400** 두 번, 수별 차이(수·판정·goal·mateIn·**응수**·감지 전술) **0**.
  평가값(playedEval)만 3/3,382수 다름 — FORK 57vKZ g8g7 (−7.65 / −7.48), PIN 4Lovf h4h3 (−6.51 / −6.97), PIN 25u8W g5f5 (−7.05 / −8.03): **셋 다 1회차 WARN이 찍힌 요청**. WARN 1회차 5·2회차 3
- win_material_guard_check.py (450퍼즐 → 포지션 1,221, 다른 수 654): 좋은 수 WRONG 6/311, 중간 WRONG 88/343, 150cp 검사 WRONG 0 / 1(54eEg e1e4) — **2026-12-10 결과와 같음**
- node_limit_check.sh: 8/8 N 먼저, 최종 nodes 8개 기록과 같음 (time 244~882ms).
  첫 실행 1회에서 2번째 포지션이 500,320(기록 500,469)으로 나옴 → 원인: 스크립트가 `go` 뒤 2초만 기다리고 `quit`을 보내, CPU가 바쁜 순간(직전 서버 종료) 엔진 시작이 늦으면 탐색이 잘림.
  4코어 부하를 걸어 재현(10회 중 1회 nodes 360,673 time 804ms, 나머지 9회 500,469). 대기를 5초로 늘린 뒤 2회 8/8. Stockfish 탐색 자체는 노드 한도에 닿으면 부하와 무관하게 같은 nodes
- 응답 시간 (대상 10요청 × 5회, 변경 전 main jar ↔ 변경 후 jar 번갈아 서버 3회씩, 각 150응답): 전 평균 1,311 / 중앙 1,307 / 최대 1,606 ms, 후 1,323 / 1,328 / 1,705 ms → 잡음 범위. 양쪽 흔들림 0
- backend `./gradlew test --rerun-tasks` **3회 141개 통과·실패 0·건너뜀 0**, e2e **23/23 2회**

## 2026-12-11 — 대국 분석 (DECISIONS 같은 이름)
- **공개 API 확인**(환경에 lichess.org·api.chess.com 허용 뒤): Lichess `GET /api/games/user/{id}?max=N&pgnInJson=true`(NDJSON, 없는 아이디 404, User-Agent 없으면 모든 요청 404),
  Chess.com `GET /pub/player/{id}/games/archives` → `.../games/YYYY/MM`(없는 아이디 404). 실제 서버로 thibault(Lichess)·Hikaru(Chess.com) 대국 목록·분석 확인
- **분석 시간**(클라우드 4코어, 엔진 2개): 65반수 20.2초, 73반수 22.2초, 80반수 23.9~26.6초, 81반수 22.7초, 98반수 26.8초
- **같은 결과**: 80반수 대국을 서버를 껐다 켜서 두 번 → 결과 JSON 바이트 동일(24,701바이트). 테스트 StockfishReviewTest: 엔진 1개·2개 결과 같음
- **이유 분류 점검**(실제 대국 5판을 눈으로): 메이트 허용·놓침, 교환 손해가 맞게 붙음. 30.b3(비숍 바로 잃음)이 형세로만 나오던 것 → 6반수 구간 추가로 LOST_MATERIAL.
  형세(POSITION)가 가장 많음 — 한계는 DECISIONS. 전수 정확도 측정은 하지 않음(정답 표가 없음)
- backend **170개**(건너뜀 0, 3회 같은 결과), e2e **26/26**(2회, 대국 분석 3단계 추가 — 목록은 가짜 응답, 분석은 실제 Stockfish), 화면은 Playwright 스크린샷으로 확인
- 화면 확인 중 찾은 기존 경합 수정: 연습 퍼즐을 시작하자마자 "판 수정으로"를 누르면 startPuzzle이 판을 돌린 뒤 `puzzle.lichess`(null)를 읽어 오류 → 돌린 뒤 순번 확인 추가
- 점검 도구: `node experiments/review_check.mjs <LICHESS|CHESSCOM> <아이디> [번호]` (서버 필요, `--json`으로 결과 전체)

## 2026-12-11 — Windows 실행기 (tools/launcher)
- 빌드: `GOOS=windows go vet`·`go vet` 통과, PE32+ x86-64 콘솔 exe 약 5.6MB
- 리눅스 빌드 + 가짜 docker 명령으로 흐름 확인: 정상(.env의 BOM·따옴표·주석 붙은 HOST_PORT 18181을 읽어 그 포트 대기 → 준비 완료), docker-compose.yml 없음 → 안내, compose 실패 → 안내·창 유지, Docker 꺼짐 → 켜기 시도 경로
- **Windows에서는 확인하지 않음**: 콘솔 한글(SetConsoleOutputCP 65001), Docker Desktop 경로 찾기·켜기, rundll32 브라우저 열기, SmartScreen 경고

## 2026-12-11 — 실행기 Windows 첫 실행 (사용자 보고)
- 콘솔 한글 정상(보고된 메시지가 한글 그대로). Docker가 꺼진 상태에서 "Docker Desktop.exe를 찾지 못함" → 사용자별 설치 위치라서. 찾기 보강(DECISIONS 같은 날) — 후보 목록 단위 테스트(go test) 추가, Windows 실기 재확인은 아직

## 2026-12-11 — 업데이트 exe (tools/updater)
- 리눅스 빌드 + 실제 git 저장소(bare origin·clone)로: 다른 브랜치·새 커밋 → main으로 바꾸고 fast-forward·받은 커밋 표시 / 이미 최신 / 추적 파일 수정 → 멈춤·수정 그대로 / PC에서 따로 커밋 → "Not possible to fast-forward"로 멈춤 / 저장소 밖 → 안내 / 직접 넣어 둔 같은 이름 exe → `.old`로 비키고 받음
- **Windows에서는 확인하지 않음**: %TEMP% 복사본으로 다시 실행(콘솔 유지·자기 자신 업데이트), 한글 표시

## 2026-12-11 — 실행기·업데이트 exe Windows 확인 (사용자 보고)
- `chess-puzzle-update.exe`(decb634): 사용자 Windows PC에서 동작 ("됐어"). %TEMP% 복사본으로 다시 실행하는 경로 포함
- `chess-puzzle-start.exe`(Docker Desktop 찾기 보강판): 동작 ("둘 다 됐어") — 사용자별 설치 Docker Desktop을 찾아 켜고 compose → 브라우저까지
- 보고에 없는 세부(받은 커밋 수, Docker가 꺼진 상태에서 켜졌는지)는 확인 안 됨

## 2026-12-11 — 대국 분석 2차 (DECISIONS 같은 이름)
- backend **172개**(건너뜀 0, 2회): 요약 묶기(ReviewAdvisorTest), `/api/review/summary`(ReviewControllerTest: 정상·빈 목록·없는 id)
- e2e **29/29**(2회) — 새 단계 3개: 불러온 2판 모두 분석 → 요약·예시 눌러 그 수로 / 실수 포지션 풀기(추천 수 CORRECT, 대국에서 둔 수 WRONG, 돌아오면 그 수) /
  낮은 창(600px)에서 33수를 넘겨도 `window.scrollY` 0·목록 안에서만 스크롤, 처음으로 가면 목록 맨 위
  - 스크롤 단계가 실제 결함 하나를 잡음: 처음(시작 포지션)으로 돌아가도 목록이 아래에 남던 것 → 수정
- 실제 아이디(Lichess thibault) 5판 묶기: **109초**(186수), 유형 8개(형세 11·교환 손해 4·핀 허용 3·메이트 놓침 2 …), 콘솔 오류 0. 화면은 스크린샷으로 확인

## 2026-12-11 — 판 전체 총평 · 좋은 수
- backend **182개**(건너뜀 0, 2회): ReviewJudgeTest(포크·희생·메이트 첫 수만·응징·되잡기 제외), ReviewOverviewTest(흐름 6종·좋았던 수·단계·마무리·오프닝 원칙), ReviewControllerTest(praise·overview)
- e2e **29/29**(3회 연속): 총평(흑 "줄곧 밀린 판", 백 "주도"+"좋았던 수 1개"), 예시 눌러 이동, 좋은 수 표시(제목·수순 `!`·그래프 ▲)
  - 중간에 콘솔 경고 "setOrientation is only once in queue allowed"가 되풀이됨 → 판 회전을 한 줄로 세워 해결(DECISIONS). e2e가 콘솔 문제에 단계 이름을 붙이도록 바꿈
- 실제 대국 3판(Lichess thibault 2, Chess.com Hikaru 1)을 눈으로: 흐름(놓침·뒤집음·주도·밀림)이 결과와 맞음. 되잡기가 좋은 수로 잡히던 것(8. Bxf3, 31… Rxe4 등) → 수정 뒤 제외
- 정확도 전수 측정은 없음(정답 표가 없음) — 좋은 수·총평 모두 "틀린 말을 하지 않는가"를 3판에서 눈으로 본 수준

## 2026-12-11 — 대국 분석 속도 (DECISIONS 같은 이름)
- **방법별 측정**(4코어, Lichess thibault 최근 3판 243수, 기준 = 엔진 2개·50만 노드 74.7초):
  | 설정 | 시간 | 판정 같은 수 | 실수·블런더 여부 바뀜 | 충고 목록 같음 |
  |---|---|---|---|---|
  | 엔진 4개 | 40.1초 | 243/243 (결과 JSON 동일) | 0 | 6/6 |
  | 엔진 4개 + 20만 | 19.9초 | 230 (94.7%) | 5 | 3/6 |
  | 엔진 4개 + 10만 | 13.4초 | 221 (90.9%) | 7 | 1/6 |
  흐름 총평(FLOW_*)은 세 설정 모두 6/6 같음
- **적용 뒤 실제 사용**(브라우저, 같은 아이디, 빠른 분석): 20판 **101.7초**(689수) — 적용 전은 5판 109초(추정 20판 약 7분). 서버를 껐다 켠 뒤 같은 20판 **4.9초**(저장분, 요약 숫자 동일).
  50판 153.5초(20판은 저장분, 30판 새로 분석, 1632수), 저장 폴더 50개 628KB, 서버 경고·오류 0, 콘솔 문제 0
- backend **188개**(건너뜀 0, 2회): ReviewCacheTest(왕복·키 구분·깨진 파일·오래된 것 삭제·폴더 없음), StockfishReviewTest(저장분 재사용 = 같은 결과·`cached`, 빠른 분석은 따로 저장, 엔진 1개·2개 같은 결과), ReviewControllerTest(quick은 다른 작업)
- e2e **29/29**(저장분 없는 상태 2회 + 있는 상태 2회). 빠른 분석에서 경계선 수(1. f3: 보통 "실수", 빠른 "부정확")가 실제로 갈려, e2e가 그 판정에 기대지 않게 고침
- **확인 안 함**: 사용자 PC에서의 배율(코어 수·Docker Desktop CPU 배정에 따라 다름), Docker 볼륨에 실제로 남는지(compose 설정·이미지 폴더 소유자만 맞춤 — CI docker job은 볼륨이 붙은 채 e2e 통과 여부로 확인)
- Docker 볼륨(2026-12-11 추가 확인): 클라우드 컨테이너에서 backend 이미지 빌드는 Docker Hub 429로 2번 실패(확인 못 함). 대신 방식만 따로 확인 —
  이미지에서 폴더를 비루트 사용자 소유로 만들어 두면 새 이름 볼륨에 쓰기·다른 컨테이너에서 읽기 됨, 폴더를 만들어 두지 않으면 root 소유라 "Permission denied" (backend/Dockerfile의 chown이 필요한 이유).
  실제 이미지에서 분석이 남는지는 사용자 PC에서 확인 필요(같은 판을 두 번째 분석할 때 바로 끝나는지). CI docker job(push·PR)은 볼륨이 붙은 채 e2e 통과

## 2026-12-12 — 이기는 형세 코치 · 마무리 연습
- backend **196개**(건너뜀 0, 2회): ReviewJudgeTest(원칙 6종·통과한 폰·CONVERT 경계 = 분석 경계), GradingJudgeTest(CONVERT: 안전한 수 정답·BEST면 오답, 손실별 정답/인정/오답, 최선수는 항상 정답, movesLeft 이어 감),
  StockfishGradingTest(K+Q 대 K: 안전한 수 정답·응수, 스테일메이트 오답), ReviewAdvisorTest(충고·연습 테마 없음)
- e2e **30/30**(2회 + 수정 뒤 2회): 스테일메이트로 비긴 끝내기 → 마무리 연습 버튼 → 안전한 수 정답·Stockfish 응수·"남은 내 수 5" → 다시 풀기 → 스테일메이트 수 오답("기대 승률 100% → 50%") → 분석으로 복귀
- 실제 대국(Lichess thibault 8판)의 이기는 형세 실수 11개: 필요 없는 체크 3 · 욕심 3 · 일반 5. 다듬기 전에는 퀸 교환을 "반격"으로 부르는 오류 1건 → 규칙 수정
- 실제 20판 요약: "이기는 형세를 만든 11판 → 승 7 · 무 0 · 패 4", 놓친 판 링크 → 29. Rxg4??(욕심)로 열리고 마무리 연습 버튼 보임. 콘솔 문제 0
- 확인 안 함: 원칙 판정의 정확도 전수 측정(정답 표 없음), 마무리 연습을 끝까지(6수) 사람이 둬 본 것은 아님(e2e는 1수 + 응수까지)

## 2026-12-13 — 대시보드 "내 기록" · 전략 커리큘럼
- backend **206개**(건너뜀 0, 3회): ReviewDashboardTest(감점 합 = 100 − 점수, 원인 묶기, 단계·마무리·포지션 영역), CurriculumTest(목표 경계·표본 부족·읽는 단계/약한 단계),
  ProfileControllerTest(없음 → `{}`, 왕복, 객체 아님 400, 초과 413), ReviewControllerTest(dashboard·outcome·lessonsDone)
- e2e **34/34**(고친 뒤 2회 + 화면 수정 뒤 2회 + 최종 빌드 1회): 새 4단계 — 갱신(감점 합계 일치·7단계·새로 열어도 남음), 개념 카드 읽기(오늘 1/3·주 1일·카드 1/3),
  실수 포지션 과제(진행 표시·다음·돌아오면 1/N·푼 것은 빠짐·편집 상태 그대로), 대국 표 "분석 보기". 콘솔 문제 0
  - 처음 32/34: 카드를 읽은 뒤 표시("완료")와 푼 뒤 남은 개수 표시가 기대와 달랐음 → 오늘 몫을 하루 동안 고정하도록 고침(DECISIONS)
- 실제 대국(Lichess thibault 20판 735수, 저장분): 갱신 5.9초, 점수 55, 감점 형세 판단 13.9 · 교환 계산 6.8 · 상대 전술 허용 6.2 · 자잘한 손실 5.6 · … 합계 44.7,
  연습할 단계 1(안전 9.6점, 목표 5점), 오늘: 카드 "수를 두기 전 세 가지"·포지션 3개(23. c3 …)·핀 퍼즐 5개. 콘솔 문제 0
- 눈으로 본 것(캡쳐): 판이 2개뿐일 때 점수 카드가 세로로 1000px 넘게 늘어남 → 막대 그림 최소 20칸 너비로 고침. 0점일 때 "절반으로 줄이면 0 → 96점"(잘못된 계산) → 고침
- 화면에 보이는 감점은 소수 1자리 반올림이라 줄을 더하면 합계와 0.1 다를 수 있음(위 예: 줄 합 44.8, 합계 44.7)
- **확인 안 함**: Docker 볼륨 `profile`에 실제로 남는지(이미지 빌드는 CI docker job에서만), 커리큘럼 목표 수치의 타당성(1명 20판), 하루 10분이 실제로 10분인지, 날짜가 바뀔 때·주가 바뀔 때의 화면(코드만)

## 2026-12-13 — 먼저 맞혀 보기 · 상대의 위협 찾기
- e2e **35/35**(2회 + 문구 수정 뒤 2회): 새 단계 — 답 가림(이유·추천 수순·초록 표시 없음, 빨강은 있음) → ① 3… 흑 차례에서 Nf6(대국과 같은 수) 오답·"같은 수입니다" →
  ② Nf6 뒤 포지션·흑 쪽에서 본 판에서 백 Qxf7# 정답 → "답 보기"로 그 수의 이유·추천 수 펼침, 끄기 기억. 대시보드 오늘 10분 단계도 ①+② 끝나야 "다음"
- 실제 대국(Lichess thibault 20판, 빠른 분석): 내 실수·블런더 92개 중 ②가 붙는 것 40개. 그 40개 모두 분석의 상대 응수를 두면 **CORRECT**(목표 기물 이득 20 · 최선수 16 · 메이트 4).
  최선수 목표 16개는 정답 인정 수가 대부분 1개 — 조용한 수(예: 23… Bd4+ 뒤 Ke1)라 맞히기 어려움
- backend는 바뀌지 않음(채점 API 그대로)
- **확인 안 함**: 사람이 실제로 맞혀 본 비율·난이도, 휴대폰 화면, 위협이 여러 개인 포지션에서 다른 위협을 둔 경우의 문구(채점은 엔진 목표 기준이라 기물을 얻으면 정답)

## 2026-12-15 — 채점 시간 상한 2초 (DECISIONS 같은 날)
- backend **208개 3회** — 실패 0·건너뜀 0 (엔진 관련 변경이라 여러 번)
- `node_limit_check.sh 500000`(상한 2000ms): **8/8 노드 한도 먼저**, 가장 느린 포지션 732ms
- 부하 재현(`reply_repro.sh` 서버 5번 새로 띄움 × 동시 요청 2개씩 4회 + 순차 4회, PR #13의 조건 (c)와 같은 퍼즐 4개 10수): 수마다 응답 70개가 **응수·평가 모두 1종**, WARN **0**
  (1초 상한 때 같은 조건 2번 — 2026-12-10 표: 응수 2종인 수 1·0, 평가 2종인 수 2·2, 두 번째에 WARN 7)
- `theme_puzzle_flow.py run` 연습 6종 × **2회**(회차마다 서버 새로 시작): 전술 **1000/1000**·메이트 **400/400** 모든 수 CORRECT로 끝까지, 두 회차 수별 차이 **0**, 서버 WARN **0** (회차당 약 50분)
- e2e **35/35** 1회, 서버 WARN 0
- CI(브랜치 9b3d8a2): 러너와 Docker 이미지 모두 `node_limit_check` **8/8**(상한 2000ms), 4개 job 통과
- **안 한 것**: 연습 리소스 6개 재생성(바이트 동일 확인) — Lichess DB를 다시 받아 약 1시간. 넣어 둔 퍼즐이 모두 끝까지 CORRECT인 것은 위 흐름으로 확인했지만,
  2초로 바뀌어 새로 통과할 후보가 생기는지(리소스 구성이 바뀌는지)는 확인 안 함. 사용자 PC Docker에서의 node_limit_check도 안 함

## 2026-12-15 — 화면 디자인 변경 (style.css·index.html 머리 문구·판 cssClass)
- Playwright 스크린샷으로 확인: 데스크톱 1366(편집·테마 연습·채점 정답·내 기록 실제 10판·대국 분석 실수 화면), 휴대폰 390(머리 탭이 제목 위로 쌓임)
- e2e `node frontend/e2e/recognize_flow.cjs` **35/35**, 콘솔 오류·경고 0

## 2026-12-19 — 형세 실수 세분화 (DECISIONS 같은 날)
- 표본 A(규칙을 만든 표본): Lichess thibault 최근 20판, 양쪽 수. 형세 실수·블런더 83개 → 세분화 30개(36%): 상대 체크 9 · 킹 활용 8 · 킹 칸 5 · 통과한 폰 밀기 3 · 막기 3 · 되잡기 2, 일반 53
- 표본 B(규칙 만들 때 안 본 표본): Lichess Fins(레이팅 약 2400) 최근 20판. 실수·블런더 111개 중 형세 58개 → 세분화 14개(24%): 킹 활용 5 · 상대 체크 5 · 막기 2 · 밀기 1 · 킹 칸 1, 일반 44
- 정밀도는 **측정 안 함**: 붙은 이유가 "손실의 주된 원인"인지 44개를 하나씩 판정하지 않았다(이유가 말하는 사실 — 최선이 킹 이동, 응수가 체크 등 — 은 규칙 정의상 참일 뿐 측정이 아님).
  특히 상대 응수가 "잡으면서 체크"인 5건(Qxc6+·exf6+·Bxf7+·Bxb7+·Bxf6+)은 체크가 부수적일 수 있음.
  수순을 눈으로 본 것에서 문장 오류 2건(B): 최선이 킹 후퇴(Ke1, Kg2)인데 "킹을 내세요·상대 폰 쪽으로" → 방향 없는 문장으로 수정.
  또 "체크가 생깁니다"(내 수가 만든 체크처럼 읽힘)·"되잡을"(앞 수를 보지 않음)은 규칙이 확인하지 않는 내용이라 "최선 응수는 X 체크"·"같은 칸을 잡을 기물"로 고침
- 전후 비교(같은 엔진 저장분으로 다시 판정): 표본 A 모든 수의 평가·손실·등급·최선수·응수·좋은 수 같음, 이유가 바뀐 수는 전부 원래 첫 이유가 POSITION인 수(그 밖 0). 문장 수정 뒤 표본 B 이유 코드 같음
- backend **212개**(새 4개) 건너뜀 0, 최종 코드로 2회. 프론트·e2e는 변경 없음(브라우저 확인 안 함 — 문장만 바뀜)

## 2026-12-20 — 대국 분석 전술 이름 점검 (DECISIONS 같은 날, 도구 experiments/tactic_label_audit)
- 표본: Chess.com olaseo 최근 50판(rapid) + Lichess thibault 20 + Fins 20, 전술 이름이 붙은 수 276건(놓침·허용·좋은 수)
- 수정 전 자동 기준 통과: 공짜 기물 94/94, 포크 49/57, 디스커버드 15/20, 스큐어 6/7, 핀 37/98 (olaseo만: 핀 24/64). 폰만 묶인 핀 60건 중 기준 통과 10건 → 손으로 보니 핀이 이유인 것 2건(같은 포지션)
- 손으로 본 것: 핀 실패·폰 핀 통과 전부, 포크·디스커버드 실패 전부(포크는 대부분 기준이 놓친 진짜 포크, 오판 1: 퀸을 잡는 Nxf6+), 공짜 기물+다른 전술 27건 전부. 전술별 정밀도를 전수 손 판정하지는 않음
- 수정 후(같은 엔진 저장분 다시 판정): 이름 붙은 수 235건, 핀 26/35(olaseo 17/21), 공짜 기물 121/121, 포크 48/56, 디스커버드 15/18, 스큐어 5/5.
  평가·손실·등급·최선수·응수 바뀐 수 0, 바뀐 것은 전술 이름·기물 이유·좋은 수뿐
- Lichess 태그 대조: 다른 테마 퍼즐 1,060개에서 폰만 묶인 새 핀 83건 중 Lichess pin 3건, 기물 핀 54건 중 8건. pin.json 200개 중 폰 핀으로만 통과 66(폰이 옮긴 기물을 못 잡는 핀 포함 시 49)
- 대시보드 영향(olaseo 50판, 내 수 1,564개): 안전 감점(기물 내줌+상대 전술 허용+메이트 허용) 12.2 → **11.4점**(핀 허용 → "교환 계산 실수" 0.8점 이동, 교환 5.9 → 6.7). 커리큘럼 1단계 목표 5점과의 판정은 그대로(미달)
- backend **214개**(새 2개) 건너뜀 0

## 2026-12-24 — 왜 나쁜 수인지: 위협·폰·구조 이유, 교환이 끝난 지점까지 세기 (DECISIONS 같은 날)
표본 3개(각 최근 20판, 보통 분석, 양쪽 수의 실수·블런더), 같은 엔진 저장분을 수정 전·후 코드로 판정. 규칙을 만들며 본 것은 thibault, 문장을 고치며 읽은 것은 thibault·olaseo, Fins는 수치만 봄

| 첫 이유 | Chess.com olaseo (전 → 후) | Lichess thibault | Lichess Fins |
|---|---|---|---|
| 일반 형세(`POSITION`) | 67 → **16** (손실의 23.6 → 4.5%) | 50 → **14** (17.2 → 4.8%) | 49 → **23** (28.7 → 12.3%) |
| 그 밖의 기물 손해(`LOST_MATERIAL`) | 42 → 28 | 33 → 24 | 23 → 14 |
| 위협 허용 / 위협 놓침 | 0 → 31 / 8 | 0 → 12 / 10 | 0 → 11 / 10 |

- 평가·손실·등급·최선수가 바뀐 수 **0**(세 표본). 기물·전술 이유가 바뀐 수(부정확 포함) 35·41·34
- 바뀐 기물 이유를 olaseo는 전부, 나머지 둘은 새로 생긴 기물 주장만 읽음: 없어진 것은 대부분 교환 도중에 잘린 값(예: 14.axb4 "8점", 5… 뒤 13… Bf5 "포크 11점"). **놓치게 된 것도 있을 수 있음**(13… Bf5의 Nxe7+ 뒤 f3은 "체크"로만 설명)
- **정밀도는 측정 안 함**: 문장이 말하는 사실(그 수순에서 엔진이 기물을 얻는다)은 엔진이 확인한 것이지만, 그것이 손실의 주된 원인인지는 하나씩 판정하지 않음
- olaseo 본인 수 720개의 감점(평균 손실 × 10): 형세 판단 14.7 → 15.5, 교환 계산 8.1 → 6.1, 기물 기회 놓침 3.9 → 5.5, 상대 전술 허용 3.7 → 2.6 (합은 같음)
- 시간: 저장된 분석이 있는 20판에 위협 확인을 처음 더할 때 약 33초(thibault, 4코어)
- e2e **35/35**(대국 분석 단계에 화살표·수순 눌러 보기·재생·Esc·돌아가기 추가), 콘솔 오류 0. 휴대폰 390px에서 같은 동작 확인, 가로 넘침 0
- backend **235개**(새 21개) 건너뜀 0, 2회
- **확인 안 함**: Docker 이미지에서의 동작(CI docker job에서 e2e), 실제 휴대폰, 사용자가 문장을 이해하는지

## 2026-12-24 — 내 실수 복습장 (DECISIONS 같은 날)
- e2e **38/38**(새 3개), 콘솔 오류 0: 일정 계산(틀림 → 내일, 맞힘 → 3·7·21일, 미리 맞힘은 그대로, 익힘, 해 넘김) / 최근 대국 목록을 다른 판으로 바꾼 뒤에도 카드가 열리고 맞히면 3일 뒤 /
  틀린 뒤 "다시 풀기"로 맞혀도 내일 다시·1단계만 틀리고 나가도 틀림·손대지 않고 나가면 그대로·풀지 않고 "답 보기"도 틀림·빼기. 날짜는 기다리지 않고 저장된 `due`를 과거로 바꿔 확인
- 따로 점검(휴대폰 폭 390px, 임시 스크립트): 복습장 없던 예전 기록 → 푼 실수가 "오늘"로 들어옴, 이제 실수가 아닌 카드는 열 때 빠짐, 가로 넘침 0.
  예전 기록의 횟수 표시(0/1 → 0/0) 수정 포함
- backend **235개** 건너뜀 0 (서버 코드 변경 없음). recognizer 테스트는 안 돌림(변경 없음)
- **확인 안 함**: 실제로 며칠에 걸쳐 쓴 경우, 사용자의 실제 기록, Docker 이미지, 학습 효과

## 2026-12-29 — 복기 화면 (DECISIONS 같은 날)
- e2e **41/41**(새 3개), 콘솔 오류 0: 판정 가림·상대 수는 못 찍음·찍기/빼기·비교(사각지대)·새로 열어 이어서 / 생각 → 훈련 → 이해됨·원인·다짐 → 고칠 것 → 전체 분석의 "내 복기"·내 기록·복습에서 다짐 표시 /
  PGN은 색부터·3개까지·풀지 않고 답 보기·모르겠음 → 궁금한 수. 기존 대국 분석 단계는 "건너뛰고 전체 분석"을 거치게 바꿈
- 따로 점검(임시 스크립트, Chess.com olaseo 실제 대국 3판, 휴대폰 폭 390px): 가로 넘침 0, 저장 실패 안내 → 다음 저장 때 사라짐, 분석 도중 끝내기, 훈련 중에 내 기록에 다녀오기, 전체 분석에서 복기 열기
- 알려진 한계: 분석을 취소하고 1초 안에 다시 비교를 누르면 서버가 취소 중인 작업을 돌려줘 "다시 누르면 이어서 분석합니다"가 나옴(한 번 더 누르면 됨).
  판이 그려지는 도중에 "내 기록"으로 넘어가면 판 라이브러리의 콘솔 경고(기능 영향은 못 찾음, 전부터 있던 종류)
- **확인 안 함**: backend·recognizer 테스트(코드 변경 없음, CI에 맡김), Docker 이미지, 실제로 한 판 복기에 걸리는 시간, 학습 효과
