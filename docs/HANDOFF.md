# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 채점 API `POST /api/grade` 동작 (Spring Boot 3.5 + Java 21 + Stockfish 16). 테스트 76개 통과, 건너뜀 0.
- 웹 UI: FEN 입력(차례·캐슬링·앙파상 확인) → 목표/mateIn/theme → 판에서 수를 둠 → 결과 표시. 여러 수 퍼즐 동작.
- feedback 문장의 수 표기는 SAN ("최선수: Rd8+"). 수 필드는 UCI 유지.
- 전술 감지: FORK, PIN 지원 (theme 지정 + 미사용 → ACCEPTED). SKEWER 등은 아직 "감지 미지원".
- 인식 서버·docker-compose는 아직 없음.

## 이번 세션에서 한 일
- PIN 감지: backend/src/main/java/com/chesspuzzle/grading/TacticDetector.java (SUPPORTED에 PIN). 정의(절대·상대 핀 모두, 새로 생긴 핀만, 디스커버드 핀 포함) → docs/DECISIONS.md 하단
- 테스트: grading/TacticDetectorTest.java(PIN 6개), StockfishGradingTest.bishopPinWinsQueen
- docs/API.md theme 감지 기준, frontend/index.html select 표기 갱신
- 검증 세부 → docs/VERIFICATION.md, 스크린샷 docs/screenshots/pin-correct.png
- Lichess 실제 pin 퍼즐 60 + 대조군 60 검증: experiments/lichess_pin_check.py, experiments/data/lichess_pin_sample.json

## 실행 방법
- `cd backend && ./gradlew bootRun` → http://localhost:8080/ (프론트 수정 후 재시작 필요)
- `cd backend && ./gradlew test` (Stockfish 없으면 엔진 테스트는 건너뜀, 경로는 STOCKFISH_PATH)

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- 책·PDF 다이어그램 인식: 사용자가 준 실제 캡쳐(recognizer/local/, git 제외)로 현재 인식기 실패 확인 → 책별 템플릿 보정(판 1개 + 정답 FEN) + 빗금 칸 + 이미지 1장에 판 여러 개. docs/DECISIONS.md "인식 대상 변경"

## 남은 할 일 (메인 흐름 먼저)
- [ ] 인식 결과 확인/수정 화면 (업로드 → 인식 FEN을 판에 표시 → 수정 → 기존 풀이 화면으로)
- [ ] backend Dockerfile + docker-compose (빌드 컨텍스트는 저장소 루트), 배포
- [ ] "느리지만 메이트"(N+1수 이상) 판정을 실제 퍼즐로 검증, 7수 이상 메이트
- [ ] 여러 수 퍼즐 프론트 자동 테스트 (지금은 수동 Playwright 확인만)
- [ ] (차순위) 퍼즐 DB 테마 연습 + 전술 감지 확장 (PIN "기존 핀 이용", SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)
- [ ] (나중에) 실물 판 사진 인식, Maia 난이도 추정

## 알게 된 것 / 주의할 점
- 여러 수 확인용 포지션: 2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w (6k1/…/1Q3PPP/3R2K1 w는 1수 메이트가 있음)
- goal=BEST에서 최선이 긴 메이트면 느린 수도 인정됨 (예: 8/P5k1/8/8/8/8/6K1/8 w Kf3). 의도 확인 필요
- 메이트 길이는 그 수를 둔 뒤 MultiPV 1로 잴 것. `go mate N`은 메이트 당하는 쪽 차례에서 일찍 안 멈춤
- Rd8+가 FORK로 감지됨 (체크 포크를 전술로 볼지 검토 필요)
- Lichess pin 퍼즐 정답 첫 수 중 PIN 감지는 22/60. 놓친 28개는 모두 정의 차이(23 이미 있던 핀 이용, 5 상대 수가 만든 핀). 퍼즐 DB 테마 연습(차순위) 때 "기존 핀 이용"을 PIN에 넣을지 결정 — 보류 (재실행해도 22/60, 대조군 6/60 동일)
- PIN 미필터 경계: 묶인 기물이 핀 건 기물을 바로 잡을 수 있는 경우도 PIN (결과 축이 걸러냄). 한 수에 FORK·PIN 동시 감지 가능
- SAN 테스트 FEN은 Board 검증을 통과해야 함 (차례 아닌 쪽이 체크면 거부 — chess.js는 받아줌)
- 첫 gradle 실행에서 의존성 해석이 일시 실패할 수 있음 → 다시 실행하면 됨
- 기물 그림 CC BY-SA 3.0 → 화면 하단 출처 표기 유지. cm-chessboard: setPosition은 validateMoveInput 다음 틱에
- 클라우드 환경 `chess-puzzle`: jitpack.io·database.lichess.org 허용, Stockfish 자동 설치

## 관련 파일
- backend/src/main/java/com/chesspuzzle/grading/TacticDetector.java
- backend/src/main/java/com/chesspuzzle/grading/GradingService.java
- docs/API.md, docs/DECISIONS.md, docs/VERIFICATION.md
