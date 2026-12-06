# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 채점 API `POST /api/grade` 동작 (Spring Boot 3.5 + Java 21 + Stockfish 16). 테스트 44개 통과.
- 웹 UI: FEN 입력(차례·캐슬링·앙파상 확인) → 목표/mateIn/theme → 판에서 수를 둠 → 결과 표시. Spring이 같은 출처로 서빙.
- 여러 수 퍼즐 동작: 내 수 채점 → opponentReply를 판에 애니메이션으로 둠 → 응수 반영 FEN + mateIn-1로 다음 수 → puzzleFinished까지. 수순(SAN)·수마다 판정 목록, 중간 WRONG이면 종료.
- 인식 서버·docker-compose는 아직 없음.

## 이번 세션에서 한 일
- frontend/app.js: 여러 수 흐름(continueOrFinish, finishPuzzle, 수순 목록), 퍼즐 전체 판정(WRONG > ACCEPTED > CORRECT), 중간 오류 시 그 수만 되돌림
- frontend/index.html, style.css: "수순" 패널, 판정 배지
- API 변경 없음 (기존 opponentReply/puzzleFinished로 충분). 결정 이유 → docs/DECISIONS.md 하단
- 브라우저(Playwright) 확인, 2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w mateIn=2:
  d2d8 → 응수 c8d8 애니메이션 → d1d8# 퍼즐 CORRECT / g2g4 즉시 WRONG / d2d8 후 d1e1 WRONG / 다시 풀기 → 시작 포지션
  스크린샷 → docs/screenshots/multi-*.png
- 4~6수 메이트 검증 (API, 각 3회 반복): KQK/KRK 6개 + 희생 있는 중반 3개(T4~T6) 모두 매 수 CORRECT로 메이트 완료, 엔진 응수도 3회 동일
  - 경계: 다른 정답 수(최선 아님, N수 메이트 유지) 6개×3회 전부 CORRECT / 느린 수(N+1수 이상)·비메이트 수 전부 WRONG, 흔들림 없음
  - 브라우저: T6(6수 메이트)를 끝까지 둬서 CORRECT → docs/screenshots/multi-long6-correct.png
  - 재현 스크립트: experiments/long_mate_flow.py (서버 띄운 뒤 실행)
- Lichess 실제 퍼즐 검증 (CC0, 인기 80+·플레이 300+ 중 무작위 44개: 2수 10·3수 10·4수 12·5수 이상 12, 흑 차례 21개)
  - 정답 흐름: 44/44 매 수 CORRECT → 메이트 완료 (총 162수). 엔진 응수가 Lichess 수순과 갈라진 2건도 제한 안에 메이트
  - 다른 첫 수 44개: 깊은 분석 기대값과 서버 판정 44/44 일치 (전부 WRONG)
  - 경계 검사(상위 후보 중 "느리지만 메이트" 수): 해당 수 0개 — Lichess는 정답이 하나뿐인 퍼즐이라 다른 후보는 대부분 오히려 메이트 당함
  - 2·3수 퍼즐을 제한 4수로: 정답 흐름 20/20 CORRECT, 다른 후보 100개 전부 WRONG (결과 변화 없음)
  - 응답 최대 2.0초. 스크립트: experiments/lichess_mate_check.py, lichess_boundary_check.py, 샘플: experiments/data/lichess_mate_sample.json

## 실행 방법
- `cd backend && ./gradlew bootRun` → 브라우저 http://localhost:8080/
- `cd backend && ./gradlew test` (Stockfish 없으면 엔진 테스트는 건너뜀, 경로는 STOCKFISH_PATH)
- 프론트 수정 후에는 bootRun 재시작 필요 (processResources 복사)

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- 피드백 문장 개선: 서버 feedback의 UCI 표기(예: "최선수: d1d8") → SAN. 서버에서 SAN 생성(Board에 SAN 출력 추가) 후 docs/API.md 반영

## 남은 할 일
- [ ] 전술 감지 확장 (PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)
- [ ] "느리지만 메이트"인 수(N+1수 이상) 판정을 실제 퍼즐로 검증 — Lichess 샘플엔 해당 수가 없었음 (무작위 생성 포지션에서는 WRONG 확인됨)
- [ ] 7수 이상 메이트 (Lichess mateIn5 태그는 5수 이상, 이번 샘플 최대 6수)
- [ ] 여러 수 퍼즐 프론트 자동 테스트 (지금은 수동 Playwright 확인만)
- [ ] Python 인식 서버, 인식 결과 확인/수정 화면
- [ ] backend Dockerfile + docker-compose (빌드 컨텍스트는 저장소 루트: ../frontend 참조), 배포
- [ ] (나중에) 퍼즐 DB 테마 연습, Maia 난이도 추정

## 알게 된 것 / 주의할 점
- 예시 "2수 메이트" 포지션(6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w)은 실제로 1수 메이트가 있음 → 여러 수 확인용으로는 2r3k1/5ppp/8/8/8/8/3R1PPP/3R2K1 w 사용
- goal=BEST에서 최선이 긴 메이트면 "메이트 유지"만 보므로 느린 수도 인정됨 (예: 8/P5k1/8/8/8/8/6K1/8 w 에서 Kf3). 의도 확인 필요
- 4~6수 메이트에서 응답은 최대 약 2초 (1초 분석 × 2). 정답 수순이 여러 개인 경우(다른 정답 수)도 메이트 수만 지키면 CORRECT
- 여러 수에서 theme은 첫 수에만 보냄. 엔진 응수는 Stockfish 최선 1개뿐 (퍼즐 DB의 정해진 수순 아님)
- Rd8+가 FORK로 감지됨 (킹+룩 동시 공격) — 판정엔 영향 없지만 체크 포크를 전술로 볼지 검토 필요
- 기물 그림은 CC BY-SA 3.0 (cm-chessboard 코드는 MIT) → 화면 하단 출처 표기 유지할 것
- cm-chessboard: validateMoveInput에서 true를 돌려준 뒤 라이브러리가 기물을 옮기므로 setPosition은 그 다음 틱에 해야 함
- 클라우드 환경 `chess-puzzle`: jitpack.io·database.lichess.org 허용, 시작 시 Stockfish 설치 (/usr/games/stockfish). 첫 gradle 실행은 --offline 불가(플러그인 다운로드 필요)
- `go mate N`은 메이트 당하는 쪽 차례에서는 일찍 멈추지 않음 → movetime 분석. 응답 약 2초, 풀 크기 2

## 관련 파일
- frontend/app.js, frontend/index.html, frontend/style.css
- backend/src/main/java/com/chesspuzzle/grading/GradingService.java
- docs/API.md, docs/DECISIONS.md, docs/screenshots/
