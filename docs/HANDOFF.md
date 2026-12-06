# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 채점 API `POST /api/grade` 동작 (Spring Boot 3.5 + Java 21 + Stockfish 16). 테스트 42개 통과.
- goal = MATE / WIN_MATERIAL / BEST 판정 + CORRECT/ACCEPTED/WRONG, 전술 감지는 FORK만.
- 프론트엔드·인식 서버·docker-compose는 아직 없음.

## 이번 세션에서 한 일
- backend/ 생성: 경량 보드(FEN 검증·공격 계산), Stockfish UCI 프로세스 풀, 채점 서비스, 포크 감지, 컨트롤러·에러 처리
- 실험 스크립트의 두 메이트 포지션 + 포크 포지션을 실제 Stockfish 자동 테스트로 옮김
- 버그 발견·수정: 같은 수라도 분석마다 PV가 달라 득실이 흔들려 최선수가 ACCEPTED로 나오던 문제
- 구현하며 정한 값(허용 범위 등) 기록 → docs/DECISIONS.md 하단, docs/API.md

## 실행 방법
- `cd backend && ./gradlew test` (Stockfish 없으면 엔진 테스트는 건너뜀, 경로는 STOCKFISH_PATH)
- `cd backend && ./gradlew bootRun` → `POST localhost:8080/api/grade`
- 설정: backend/src/main/resources/application.yml (엔진 경로, 풀 크기, 분석 시간 1초)

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- 웹 체스판 UI + FEN 직접 입력 + 채점 결과 표시 (frontend/)
  - 화면: FEN 입력(+ 차례 확인) → 목표/mateIn/theme 선택 → 판에서 수 두기 → 채점 결과(verdict·평가값·다른 정답·피드백)
  - 합법수 표시·수 입력은 chess.js, 판 UI는 MIT 라이선스(chessboard.js 등) — chessground는 GPL이라 피함
  - 정할 것: 프론트 서빙 방식(Spring 정적 리소스 vs 별도 서버+CORS) → DECISIONS.md에 기록
  - 프로모션 수는 `e7e8q`처럼 기물까지 보내야 함, 400/503 에러 메시지 표시
  - 여러 수 퍼즐(opponentReply)은 이번 범위 밖, 결과 표시만

## 남은 할 일
- [ ] 전술 감지 확장 (PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)
- [ ] 여러 수짜리 퍼즐 흐름 (API는 opponentReply/puzzleFinished 제공, 클라이언트가 mateIn-1로 재요청)
- [ ] 실제 퍼즐 여러 개로 허용 범위·긴 메이트(4수+) 안정성 검증
- [ ] 피드백 문장 개선 (현재 UCI 표기 → SAN으로)
- [ ] Python 인식 서버, 인식 결과 확인/수정 화면
- [ ] backend Dockerfile + docker-compose, 배포
- [ ] (나중에) 퍼즐 DB 테마 연습, Maia 난이도 추정

## 알게 된 것 / 주의할 점
- 클라우드 환경 `chess-puzzle`(개인용): jitpack.io 허용 + 시작 시 Stockfish 자동 설치 스크립트 (스크립트는 새 세션에서 아직 미검증). Java 21.0.13, Gradle wrapper 8.14.3
- 구현 당시 jitpack.io가 막혀 chesslib 없이 구현 → 합법수는 Stockfish `go perft 1`. 지금은 받을 수 있음(최신 1.3.7), SAN 피드백 등 필요할 때 도입 검토
- `go mate N`은 메이트 당하는 쪽 차례에서는 일찍 멈추지 않아 쓸모없음 → movetime 분석 사용
- 응답 시간 약 2초 (루트 1초 + 둔 뒤 1초). 풀 크기 2라 동시 요청 많으면 503
- 포크 감지는 "반격으로 풀리는 포크"를 아직 거르지 않음

## 관련 파일
- backend/src/main/java/com/chesspuzzle/grading/GradingService.java (판정 규칙·상수)
- backend/src/main/java/com/chesspuzzle/grading/TacticDetector.java
- backend/src/main/java/com/chesspuzzle/engine/UciEngine.java, EnginePool.java
- backend/src/main/java/com/chesspuzzle/chess/Board.java
- backend/src/test/java/com/chesspuzzle/grading/StockfishGradingTest.java
- docs/API.md, docs/DECISIONS.md
