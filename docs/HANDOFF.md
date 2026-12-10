# HANDOFF — 마지막 갱신: 2026-12-10 (CI + 메이트 연습 모드 + 판정 점검)

## 진행 중 (세션 작업 일지, 2026-12-10~ 서버 응수 결정성 — 프롬프트 docs/prompts/next-session-reply-determinism.md)
- [시작] 브랜치 claude/sweet-darwin-mj413h = main e532165 (relaxed-dirac는 main과 같음). 다음: 시작 전 확인(환경·테스트·e2e·Lichess 후보)
- [1 시작 전 확인] 환경 chess-puzzle, SF19(avx512icl), nproc 4, backend 139 통과·건너뜀 0, recognizer 88, e2e 23/23, Lichess 후보 /home/user/lichess/cand.json. 다음: ① 서버 재현
- [① 재현 a·b] theme_puzzle_flow.py replies + reply_repro.sh. (a) 새 서버 10회×4 = 수마다 40회, (b) HP 150요청 뒤 5회×3 = 15회 → 응수·평가 차이 **0** (값: 5e7cj f6h7, 3gSgn f3h3, 2wnl4 c5d5, 0XP2X#2 d4f4 = 예전 1·3회차 값). 요청 평균 1.38s·최대 1.85s. 결과 /home/user/lichess/rep/. 다음: ② 엔진 직접(이력 k·nodes vs 1초), (c) 동시 요청
- [② 엔진 직접] probe --server-order, 이력 k=0·1·10·100 × 2(다른 이력) × 재사용 2 = 대상마다 16회: 둔 뒤 bestmove 1종(H1·H2 차이 0). 그러나 분석 시간 최대 760~1000ms, 5e7cj#1 루트 1회 **1000ms 먼저(nodes 489,743)** → 둔 뒤 평가 −735/−721. 노드 sweep 44만~49만이면 예전 "다른 응수"(g8h7·f3f7·c5d6·d4h4)가 그대로 나옴 → **H3 유력**. /home/user/lichess/rep/probe_server_order.json, sweep_*.json
- [① (c) 동시 요청] 서버 5회 × (동시 4회 + 순차 4회): 2wnl4#1 **c5d6 2/55** 재현(동시 1, 동시 뒤 순차 1), 2wnl4#2 둔 뒤 평가도 흔들림. 응답 평균 1.41~1.47s·최대 1.9s. 다음: 리소스 전체 첫 수 분석 시간 분포(nodes만, 영향 범위)
- [영향 범위] 연습 리소스 첫 수 1,400요청 probe `--go "nodes 500000"`: 50만 노드까지 분석 2,663회 중앙 602ms·99% 914ms·최대 1,153ms, ≥1s 5회(FORK 4·PIN 1요청). 같은 요청 반복 시간 ±30%(2wnl4 루트 729~1,172ms), 새 프로세스 첫 분석이 체계적으로 느리진 않음. /home/user/lichess/rep/scan_*.json
- [③ 원인·결정] DECISIONS "서버 응수가 실행마다 바뀌는 원인": 원인 = 1초 상한(H3). 지킬 선이라 판정·명령 그대로, **WARN 로그만 추가**(Analysis.stoppedByTime). backend 141(+2) 통과. 대안 A(2초)·B(노드만) → HANDOFF 질문
- [(c) 재측정 1초] 응수 55/55 같음, 평가 흔들림 2수, WARN 7. 다음: 같은 조건 2초(SERVER_ARGS, 대안 근거) → ⑤ 검증
- [대안 A 근거] (c) 같은 조건 `--engine.analysis-time-ms=2000`: 55회 흔들린 수 **0**, WARN 0, 응답 평균 1,387ms(1초 설정 1,393~1,426) /home/user/lichess/rep/c3_conc_2s.json
- [⑤ 리소스 재생성] 6개 **바이트 동일**(채점 수 FORK 349·PIN 574·SKEWER 548·DA 403·HP 200·MATE 구간별 100/100). 재생성 중 WARN 5(루트 1초 먼저, 결과 영향 없음) /home/user/lichess/ver/. 다음: flow 2회(재시작 사이)
- [⑤ flow 2회] 전술 1000/1000·메이트 400/400 두 번, 수별 차이(수·판정·goal·mateIn·**응수**·전술) **0**. 평가값만 3/3,382수 다름(FORK 57vKZ g8g7, PIN 4Lovf h4h3·25u8W g5f5) = 셋 다 1회차 WARN 요청. WARN 1회차 5·2회차 3 /home/user/lichess/ver/flow{1,2}_*.json. 다음: win_material_guard_check(offset 0·150·300)

## 사용자 판단 필요
1. (확인) "세션 후반" 결정들(메이트 칸당 25, 결과 패널 감지 전술 숨김, docker job 유지, 작은 책 판 안내 14px)을 되돌리고 싶으면 말씀만 — 각각 DECISIONS에 근거

## 현재 상태
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + 테마 연습(전술 5개 + **메이트 1~4수**, 정답 수순 끝까지)
- **CI**: .github/workflows/ci.yml — push(main, claude/**)·PR·수동마다 backend·recognizer·e2e(직접)·docker(compose e2e). 건너뜀 있으면 실패
- backend **139개**(건너뜀 0, 3회), recognizer **88**, e2e **23/23**(2회). Stockfish 19
- **main 병합 완료** (PR olaseo/chess-puzzle#9, 2026-12-09, merge commit 8168dd7). main CI 첫 실행 4 job 초록(backend 136·recognizer 88·e2e 23/23 직접·compose)

## 이번 세션 후반 (2026-12-09, 사용자: "7~9 빼고 마음대로 — 확인 불가")
- 메이트 연습 칸당 15 → **25**(mate.json 400, 흐름 2회 400/400·차이 0), 메이트 결과 패널 "감지된 전술" 숨김, CI docker job 모든 push 유지(근거 DECISIONS "후속 결정")
- **다른 수 경로 측정**(theme_puzzle_flow run-alt): 흐름은 정상, WRONG 10건은 첫 "다른 인정 수"가 지는 수였기 때문 → alt-evals로 전수 확인 후 아래 판정 수정
- **작은 책 판 안내**: 인식 응답 `notices`(풀이 안 막음), 책 판 칸 < 14px. eval_cellsize.py(판 310) 근거. recognizer 88, e2e 23/23
- **WIN_MATERIAL 평가 붕괴 검사 적용**(사용자 결정): "둔 뒤 평가 ≥ 최선 − 150cp"(최선수·메이트 평가 제외). 리소스 6개 바이트 동일, 흐름 1000/1000·400/400,
  다른 인정 수 139 → 0. e2e 4IENT cxd3 단계는 WRONG으로 교체 (VERIFICATION "WIN_MATERIAL 평가 붕괴 검사 적용")
- 2026-12-10: PR #10(CI docker 빌드 1회 재시도) 병합(7432658), main CI 초록. **150cp 검사 퍼즐 밖 점검**(win_material_guard_check.py, 포지션 1,221·수 654): 새 검사로 좋은 수 WRONG 0 —
  대신 기존 규칙의 약점 발견 → **사용자 결정으로 수정 적용**: BEST 허용 = max(50cp, 최선의 10%), WIN_MATERIAL도 평가가 최선과 50cp 이내면 OK.
  퍼즐 밖 좋은 수 WRONG 26 → 6, 나빠진 판정 0, 리소스 6개 동일, 흐름 1000/1000·400/400 (VERIFICATION 2026-12-10)
- PR [olaseo/chess-puzzle#9](https://github.com/olaseo/chess-puzzle/pull/9) → 사용자 지시로 main 병합(8168dd7)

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
1. **서버 응수(opponentReply)가 실행마다 바뀌는 원인 찾기·고치기** — 프롬프트 docs/prompts/next-session-reply-determinism.md
   (5e7cj·3gSgn·2wnl4·0XP2X: 같은 요청인데 서버 실행마다 응수가 두 값을 오감. 판정은 같음, 화면은 Lichess 응수라 지금은 안 보임)
2. 그 밖에 남은 일은 모두 자료가 필요함(아래 "남은 할 일")
3. (검증 보강, 선택) 메이트 아닌 연습에서 Lichess와 다른 "좋은" 수로 이어 가는 경로 — 판정 수정 뒤 MultiPV 후보에는 그런 수가 없어 run-alt가 측정 대상 0. 화면 동작은 서버 응수 경로 그대로

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- CI: 같은 커밋에 push·PR 실행이 겹치면 docker job의 이미지 빌드가 Maven Central 429로 가끔 실패(2026-12-09 1회, 재실행으로 통과). → 이미지 빌드 실패 시 60초 뒤 1회 재시도를 넣음. 그래도 되풀이되면 docker job을 PR·main에서만 돌리기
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
