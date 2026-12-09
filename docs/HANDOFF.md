# HANDOFF — 마지막 갱신: 2026-12-08 (테마 연습: 정답 수순 끝까지)

## 진행 중 (세션 작업 일지, 2026-12-09 — CI + 메이트 연습 모드)
- 0 시작: origin/claude/awesome-thompson-cu24oz(c665b94) 위, 브랜치 claude/relaxed-dirac-wlg793. 다음 → 시작 전 확인(테스트 125·pytest·e2e 21)
- 1 시작 전 확인: 환경 chess-puzzle·Stockfish 19, backend 125(건너뜀 0), recognizer 86, e2e 21/21, Lichess DB 앞 32MB(63.8만 행) → /home/user/lichess/
- A①② CI 설계(DECISIONS "CI (GitHub Actions)")·.github/{workflows/ci.yml,actions/*,scripts/check_junit.py}, actionlint 1.7.12 오류 0. push 거부 없음(workflow 권한 OK)
- A③ 첫 실행(run 48246080116, 9a424db): backend·recognizer·e2e 성공, docker 실패(stockfish compiler | head -1 SIGPIPE → 255) → sed -n 1p로 고쳐 재푸시(f685273).
  러너 Xeon 6975P-C 4 vCPU, 노드 한도 8/8 먼저(최대 480ms). 다음 → docker 결과 확인, B 빌드(구간별)
- B① 설계(DECISIONS "메이트 연습 모드", API.md): PracticeKind, mate.json = 구간 4 × mateIn 4 × 15 = 240, 수순 전체 기준
- B② build 구간 0: 60/60 통과(이후 수 90 CORRECT). 로그 /home/user/lichess/mate_b0.json. 다음 → 구간 1~3, assemble
- A③ 재실행(f685273) 4 job 초록: docker = 이미지 빌드 + compose e2e 21/21, 이미지 안 노드 한도 8/8
- B② 구간 1~3도 각 60/60 → mate.json 240개 63,647 bytes(합계 335,447), 탈락 0. 4구간 다시 돌려 sha256 동일(6f999bfd…), HANGING_PIECE 재생성도 바이트 동일
- B③④⑤ backend 131(건너뜀 0), 화면 "몇 수 메이트", e2e 22/22, 스크린샷 docs/screenshots/practice-mate-*.png. 커밋 9343090 → CI 초록(e2e 22/22 직접·compose)
- B⑥ theme_puzzle_flow MATE 2회: 240/240 모든 수 CORRECT + 체크메이트, 2회 차이 0. 다음 → 기존 5개 전술 1회씩, workflow_dispatch 결과

## 사용자 판단 필요
1. (선택) 메이트 연습 모드(Lichess mateIn1~4만 고르기)를 전술 목록에 추가할까?
2. (선택) theme당 200개·난이도 4구간(~1199/1200–1599/1600–1999/2000~)이 적당한지
3. (선택, 이전) ●를 판 위·왼쪽·1랭크 옆에 찍는 다른 책이 있으면 이미지 한 장

## 사용자 결정 (2026-12-08, 테마 연습) — 둘 다 반영 완료
- 메이트 아닌 연습 퍼즐도 정답 수순 끝까지 둠 → 구현·검증 완료
- 걸러진 퍼즐(PIN "이미 있는 핀 이용", DISCOVERED_ATTACK 폰·보호받는 같은 값 목표 등)은 그대로 제외 — 정의 변경 없음

## 현재 상태
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + 테마 연습(전술·난이도 → Lichess 퍼즐 → 상대 첫 수 자동 → **정답 수순 끝까지** 같은 채점 → Lichess 정답·링크)
- backend **125개**(건너뜀 0, 3회), e2e **21/21**(2회), recognizer 변경 없음. Stockfish 19
- **main 병합 완료** (PR olaseo/chess-puzzle#8, 2026-12-09, merge commit 7983179)

## 이번 세션에서 한 일 (2026-12-08)
- 테마 연습(앞 단계): Lichess CC0 퍼즐 theme당 200개(첫 수 theme CORRECT만), API `GET /api/puzzles/random`·`/{id}`, 화면 "테마 연습" — 세부는 DECISIONS·VERIFICATION "퍼즐 DB 테마 연습"
- **정답 수순 끝까지**(사용자 결정): `POST /api/grade`에 `movesLeft`(1~10) — 2 이상이면 MATE 아니어도 응수 주고 이어감(생략 시 기존과 같음).
  화면은 Lichess 수순 위면 Lichess 응수, 벗어나면 서버 응수. 상태에 "남은 내 수 n"
- 검증: 넣은 1,000개를 새 흐름으로 끝까지 → **1000/1000 모든 수 CORRECT**(이후 수 1,382개), 2회 판정 차이 0.
  서버 응수 ≠ Lichess 응수 19% → Lichess 응수 우선이 필요. 고르기 기준·리소스는 바꿀 필요 없음
- 판정 허용 범위·엔진 설정·TacticDetector 정의는 그대로

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔. 측정 JSON은 저장소 밖(/home/user/lichess/, 컨테이너와 함께 사라짐 — 요약은 VERIFICATION)

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 1·2 결정 후 반영 (스크립트로 리소스 재생성 → theme_puzzle_flow.py로 끝까지 검증)
2. 그 뒤 후보: 작은 책 판 경고(형식 결정 필요)
3. (제안) CI 없음 — PR마다 backend test·e2e를 돌리는 GitHub Actions (Stockfish 19 설치 절차를 backend/Dockerfile과 맞춰야 함)
4. (검증 보강) 연습 퍼즐에서 Lichess와 다른 수를 둔 뒤 서버 응수로 이어 가는 경로 측정 (지금은 e2e 1건만), Docker 전체 실행으로 연습 화면 확인

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- Lichess DB는 앞 60만 행만 씀(약 30MB만 받아도 됨). 2026-12-08 판 GameUrl은 `https://lichess.org/game/<id>/...` 형식
- 생성·검증은 서버 채점이 결정적이어야 같은 결과: **측정 중에 컴파일 등 CPU 작업 금지**(1초 시간 상한에 먼저 닿으면 평가가 흔들림 — 재생성 때 평가값만 다른 1건 있었음)
- build 시간(이 컨테이너): theme당 4~11분(통과율 낮을수록 김). theme_puzzle_flow theme당 약 8~10분(정답 수순 끝까지). 백그라운드 30분 제한 → theme 하나씩
- e2e 도우미 `pieceAt`은 이동 테두리 표시가 있는 칸에서 null — 새 단계는 `g[data-piece]` 사용
- 서버 끄기 `pkill -f '^java .*-jar'`. jar 이름은 build/libs/chess-puzzle-backend-0.1.0.jar
- e2e는 `NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/ [스크린샷 폴더]` (인식 서버도 띄울 것)
- 클라우드 Docker: `(dockerd > /tmp/dockerd.log 2>&1 &)` → `bash experiments/docker_cloud_build.sh` → `docker compose up -d --no-build` (이번 세션은 Docker 확인 안 함)

## 관련 파일
- 정답 수순 끝까지: grading/{GradeRequest,GradingService}.java, GradingJudgeTest·GradeControllerTest, frontend/app.js(chooseReply·movesLeft), e2e, experiments/theme_puzzle_flow.py
- 테마 연습: backend/src/main/java/com/chesspuzzle/puzzles/, backend/src/main/resources/puzzles/*.json, backend/src/test/java/com/chesspuzzle/puzzles/,
  web/ApiExceptionHandler.java, frontend/{index.html,app.js,style.css}, frontend/e2e/recognize_flow.cjs, experiments/{build_theme_puzzles,theme_puzzle_flow}.py
- docs/DECISIONS.md·VERIFICATION.md "퍼즐 DB 테마 연습"·"정답 수순 끝까지", docs/API.md "GET /api/puzzles/random"
