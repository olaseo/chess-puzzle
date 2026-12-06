# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 채점 API `POST /api/grade` 동작 (Spring Boot 3.5 + Java 21 + Stockfish 16). 테스트 44개 통과.
- 웹 UI 동작: FEN 입력(차례·캐슬링·앙파상 확인) → 목표/mateIn/theme → 판에서 한 수 → 결과 표시. Spring이 같은 출처로 서빙.
- 인식 서버·docker-compose는 아직 없음.

## 이번 세션에서 한 일
- frontend/ 생성: cm-chessboard(MIT) + chess.js(BSD-2), 빌드 도구 없는 ES 모듈, 라이브러리는 frontend/vendor/에 포함
- backend/build.gradle: frontend/ → static/ 복사, 정적 서빙 테스트 추가 (StaticFrontendTest)
- 브라우저(Playwright) 확인: 2수 메이트 퍼즐 d1d8 → CORRECT, b2b7 → WRONG, 프로모션 선택(a7a8q), 503 표시, 다시 풀기
- 서빙 방식·라이브러리 선택 기록 → docs/DECISIONS.md 하단

## 실행 방법
- `cd backend && ./gradlew bootRun` → 브라우저 http://localhost:8080/
- `cd backend && ./gradlew test` (Stockfish 없으면 엔진 테스트는 건너뜀, 경로는 STOCKFISH_PATH)
- 프론트 수정 후에는 bootRun 재시작 필요 (processResources 복사)

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- 여러 수 퍼즐 흐름 (frontend/app.js + 필요 시 API)
  - 응답의 opponentReply를 판에 두고, 응수 반영 FEN + mateIn-1로 다음 수 채점 요청, puzzleFinished까지 반복
  - 화면에 지금까지의 수순 표시, 중간 WRONG이면 종료

## 남은 할 일
- [ ] 전술 감지 확장 (PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)
- [ ] 실제 퍼즐 여러 개로 허용 범위·긴 메이트(4수+) 안정성 검증
- [ ] 피드백 문장 개선 (서버 feedback이 UCI 표기 → SAN으로)
- [ ] Python 인식 서버, 인식 결과 확인/수정 화면
- [ ] backend Dockerfile + docker-compose (빌드 컨텍스트는 저장소 루트: ../frontend 참조), 배포
- [ ] (나중에) 퍼즐 DB 테마 연습, Maia 난이도 추정

## 알게 된 것 / 주의할 점
- 예시 "2수 메이트" 포지션(6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w)은 실제로 1수 메이트(Rd8#, Qb8#)가 있음 → mateIn=2여도 CORRECT
- goal=BEST에서 최선이 긴 메이트면 "메이트 유지"만 보므로 느린 수도 인정됨 (예: 8/P5k1/8/8/8/8/6K1/8 w 에서 Kf3도 정답 인정). 의도 확인 필요
- 기물 그림은 CC BY-SA 3.0 (cm-chessboard 코드는 MIT) → 화면 하단 출처 표기 유지할 것
- cm-chessboard: validateMoveInput에서 true를 돌려준 뒤 라이브러리가 기물을 옮기므로 setPosition은 그 다음 틱에 해야 함 (아니면 "no piece on" 경고)
- 클라우드 환경 `chess-puzzle`: jitpack.io 허용, 시작 시 Stockfish 설치 스크립트 (이번 세션에서 /usr/games/stockfish 확인됨)
- `go mate N`은 메이트 당하는 쪽 차례에서는 일찍 멈추지 않음 → movetime 분석. 응답 약 2초, 풀 크기 2

## 관련 파일
- frontend/index.html, frontend/app.js, frontend/style.css, frontend/vendor/README.md
- backend/build.gradle, backend/src/test/java/com/chesspuzzle/web/StaticFrontendTest.java
- backend/src/main/java/com/chesspuzzle/grading/GradingService.java
- docs/API.md, docs/DECISIONS.md, docs/screenshots/
