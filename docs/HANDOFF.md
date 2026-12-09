# HANDOFF — 마지막 갱신: 2026-12-09 (CI + 메이트 연습 모드)

## 사용자 판단 필요
1. (선택) 메이트 연습 240개 = 레이팅 4구간 × 1~4수 × 15. 칸당 15개가 적은지(반복이 잦으면 늘리기 — 스크립트 `--per-cell`만 바꾸면 됨, 1MB 안 여유 많음)
2. (선택) 메이트 연습 결과 패널에 "감지된 전술"(판정엔 안 쓰임)이 그대로 보임 — 숨길까?
3. (선택) CI의 docker job(이미지 빌드, 2~5분)을 PR·main에서만 돌릴까? 지금은 모든 push. 저장소가 public이라 분 제한 없음(private으로 바꾸면 줄여야 함)
4. (선택, 이전) theme당 200개·난이도 4구간이 적당한지 / ●를 다른 위치에 찍는 책 이미지 한 장

## 현재 상태
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + 테마 연습(전술 5개 + **메이트 1~4수**, 정답 수순 끝까지)
- **CI**: .github/workflows/ci.yml — push(main, claude/**)·PR·수동마다 backend·recognizer·e2e(직접)·docker(compose e2e). 건너뜀 있으면 실패
- backend **131개**(건너뜀 0, 로컬 3회 + CI), recognizer 86, e2e **22/22**(로컬 2회 + CI 직접·compose). Stockfish 19
- 작업 브랜치 claude/relaxed-dirac-wlg793 (awesome-thompson c665b94 위). PR 없음, main 미병합

## 이번 세션에서 한 일 (2026-12-09)
- **A. CI**: 설계 DECISIONS "CI (GitHub Actions)". Stockfish 설치 composite action(Dockerfile과 같은 절차, sha256), 건너뜀 검사(.github/scripts/check_junit.py),
  액션 SHA 고정, 실패 시 스크린샷·로그 artifact(e2e는 `E2E_FAIL_DIR`). 4회 실행: 첫 회 docker SIGPIPE 실패 → 고친 뒤 push 2 + workflow_dispatch 1 모두 초록.
  러너 CPU 3종(Xeon 6975P-C·EPYC 7763·Xeon 8573C) 모두 노드 한도 8/8(최대 702ms) → 판정 흔들림 없음. Docker 전체 실행 e2e도 CI에서 확인됨
- **B. 메이트 연습**: `PracticeKind`(Theme에 MATE 안 넣음), API `theme=MATE`·`mateIn` 필터·응답 `kind`(메이트는 theme null) — 하위 호환.
  mate.json 240개(구간 × mateIn × 15, 수순 전체 CORRECT + 체크메이트 기준 → 탈락 0), 재생성 sha256 동일. 화면 "메이트 (1~4수)" + "몇 수 메이트".
  흐름 검증 2회 240/240·차이 0, 기존 5개 전술 1000/1000 그대로
- 수치 VERIFICATION "CI"·"메이트 연습 모드", 설계 DECISIONS 같은 이름, API.md

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔. 측정 JSON은 저장소 밖(/home/user/lichess/ — 컨테이너와 함께 사라짐, 요약은 VERIFICATION)
- README는 저장소에 없어 CI 설명은 CLAUDE.md 명령에만 넣음

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 결정 후 반영
2. (검증 보강) 연습 퍼즐에서 Lichess와 다른 수를 둔 뒤 서버 응수로 이어 가는 경로 측정 (지금은 e2e 1건만)
3. 그 뒤 후보: 작은 책 판 경고(형식 결정 필요)

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- Lichess DB는 앞 60만 행만 씀(약 30MB만 받아도 됨). 2026-12-08 판 GameUrl은 `https://lichess.org/game/<id>/...` 형식
- 생성·검증은 서버 채점이 결정적이어야 같은 결과: **측정 중에 컴파일 등 CPU 작업 금지**(1초 시간 상한에 먼저 닿으면 평가가 흔들림 — 재생성 때 평가값만 다른 1건 있었음)
- build 시간(이 컨테이너): theme당 4~11분(통과율 낮을수록 김). theme_puzzle_flow theme당 약 8~10분(정답 수순 끝까지). 백그라운드 30분 제한 → theme 하나씩
- MATE build는 구간당 약 90초(`--bin`), flow MATE 240개 약 6분. Lichess DB 2026-12-09 판 앞 60만 행에서 기존 전술 리소스가 바이트 그대로 재생성됨
- CI 결과·로그는 `gh api`로 읽을 수 있음(runs, jobs/{id}/logs, workflows/ci.yml/dispatches). actions/permissions 경로는 프록시가 막음
- e2e 도우미 `pieceAt`은 이동 테두리 표시가 있는 칸에서 null — 새 단계는 `g[data-piece]` 사용
- 서버 끄기 `pkill -f '^java .*-jar'`. jar 이름은 build/libs/chess-puzzle-backend-0.1.0.jar
- e2e는 `NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/ [스크린샷 폴더]` (인식 서버도 띄울 것)
- 클라우드 Docker: `(dockerd > /tmp/dockerd.log 2>&1 &)` → `bash experiments/docker_cloud_build.sh` → `docker compose up -d --no-build` (이번 세션은 Docker 확인 안 함)

## 관련 파일
- CI: .github/workflows/ci.yml, .github/actions/{install-stockfish,setup-playwright}/action.yml, .github/scripts/check_junit.py
- 메이트 연습: puzzles/PracticeKind.java, resources/puzzles/mate.json, PuzzleLibrary·PuzzleController, frontend/{index.html,app.js}(practiceMateIn), e2e 메이트 단계
- 정답 수순 끝까지: grading/{GradeRequest,GradingService}.java, GradingJudgeTest·GradeControllerTest, frontend/app.js(chooseReply·movesLeft), e2e, experiments/theme_puzzle_flow.py
- 테마 연습: backend/src/main/java/com/chesspuzzle/puzzles/, backend/src/main/resources/puzzles/*.json, backend/src/test/java/com/chesspuzzle/puzzles/,
  web/ApiExceptionHandler.java, frontend/{index.html,app.js,style.css}, frontend/e2e/recognize_flow.cjs, experiments/{build_theme_puzzles,theme_puzzle_flow}.py
- docs/DECISIONS.md·VERIFICATION.md "퍼즐 DB 테마 연습"·"정답 수순 끝까지", docs/API.md "GET /api/puzzles/random"
