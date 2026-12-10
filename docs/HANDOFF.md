# HANDOFF — 마지막 갱신: 2026-12-10 (서버 응수 결정성 조사)

## 사용자 판단 필요
1. **(결정) 분석 시간 상한 1초를 바꿀까요?** 서버 응수가 실행마다 바뀌는 원인은 1초 상한입니다: 어떤 포지션은 50만 노드에 1초 가까이(이 컨테이너 최대 1.15초) 걸려,
   CPU가 조금 느린 순간 탐색이 덜 된 채 멈춥니다. 지킬 선이라 이번에는 고치지 않고 경고 로그만 넣었습니다. 선택지 (DECISIONS "서버 응수가 실행마다 바뀌는 원인" 표):
   - A(추천) 상한 2초 (`analysis-time-ms: 2000`, 노드 50만 그대로): 같은 부하 조건 55회에서 흔들린 수 2 → 0, 평균 응답 그대로(1.39초). 느린 순간에만 최대가 늘 수 있음
   - B 상한 없이 노드만 (+ Java 쪽 안전 시간): 기기와 무관하게 항상 같음. 느린 기기에서 응답이 길어짐
   - 그대로: 연습 리소스 첫 수 1,400요청 중 5요청(0.4%)이 이 컨테이너에서 매번 1초를 넘음(부하 시 증가). 연습 화면은 Lichess 수순 위에서 Lichess 응수를 써서 안 보임
   → A·B를 고르시면 CLAUDE.md "기본 1초" 규칙·application.yml·DECISIONS를 고치고 같은 검증(리소스·흐름 2회 등)을 다시 함
2. (확인) "세션 후반" 결정들(메이트 칸당 25, 결과 패널 감지 전술 숨김, docker job 유지, 작은 책 판 안내 14px)을 되돌리고 싶으면 말씀만 — 각각 DECISIONS에 근거

## 현재 상태
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + 테마 연습(전술 5개 + **메이트 1~4수**, 정답 수순 끝까지)
- **CI**: .github/workflows/ci.yml — push(main, claude/**)·PR·수동마다 backend·recognizer·e2e(직접)·docker(compose e2e). 건너뜀 있으면 실패
- backend **141개**(건너뜀 0, 3회), recognizer **88**, e2e **23/23**(2회). Stockfish 19
- **main 병합 완료** (PR olaseo/chess-puzzle#9, 2026-12-09, merge commit 8168dd7). main CI 첫 실행 4 job 초록(backend 136·recognizer 88·e2e 23/23 직접·compose)

## 이번 세션에서 한 일 (2026-12-10, 서버 응수 결정성 — 프롬프트 docs/prompts/next-session-reply-determinism.md)
- **재현**: experiments/reply_repro.sh + theme_puzzle_flow.py `replies`. 부하 없는 순차(새 서버 40회·다른 요청 150개 뒤 15회) 차이 0, 동시 요청(부하)에서 2wnl4 c5d6 2/55 재현
- **원인 = 1초 시간 상한(H3)** (H1 이력·H2 새/재사용 프로세스 아님 — SF19 소스 `ucinewgame`이 모두 초기화, probe `--server-order` 이력 k=0~100 16/16 같음).
  노드 44만~49만에서 예전 "다른 응수" 4개가 그대로 나옴, 같은 요청 시간이 ±30% 흔들림(2wnl4 729~1,172ms)
- **적용(판정 무변경)**: 분석이 노드 한도 전에 시간 상한에 닿으면 WARN 로그 (`Analysis.stoppedByTime`, GradingService). backend 141
- **검증**: 리소스 6개 바이트 동일, 흐름 2회 1000/1000·400/400 수별 차이 0(평가값 3수 다름 = 셋 다 WARN 요청), guard_check 2026-12-10과 같음,
  node_limit_check 8/8(스크립트 quit 대기 2→5초 수정: 부하 시 탐색이 잘리던 측정 결함), 응답 시간 전후 같음, backend 3회·e2e 2회
- 수치 VERIFICATION "2026-12-10 — 서버 응수 결정성", 결정 DECISIONS 같은 날, CLAUDE.md 규칙 한 줄. 측정 JSON /home/user/lichess/rep·ver (컨테이너와 함께 사라짐)

## 지난 세션 후반 (2026-12-09, 사용자: "7~9 빼고 마음대로 — 확인 불가")
- 메이트 연습 칸당 15 → **25**(mate.json 400, 흐름 2회 400/400·차이 0), 메이트 결과 패널 "감지된 전술" 숨김, CI docker job 모든 push 유지(근거 DECISIONS "후속 결정")
- **다른 수 경로 측정**(theme_puzzle_flow run-alt): 흐름은 정상, WRONG 10건은 첫 "다른 인정 수"가 지는 수였기 때문 → alt-evals로 전수 확인 후 아래 판정 수정
- **작은 책 판 안내**: 인식 응답 `notices`(풀이 안 막음), 책 판 칸 < 14px. eval_cellsize.py(판 310) 근거. recognizer 88, e2e 23/23
- **WIN_MATERIAL 평가 붕괴 검사 적용**(사용자 결정): "둔 뒤 평가 ≥ 최선 − 150cp"(최선수·메이트 평가 제외). 리소스 6개 바이트 동일, 흐름 1000/1000·400/400,
  다른 인정 수 139 → 0. e2e 4IENT cxd3 단계는 WRONG으로 교체 (VERIFICATION "WIN_MATERIAL 평가 붕괴 검사 적용")
- 2026-12-10: PR #10(CI docker 빌드 1회 재시도) 병합(7432658), main CI 초록. **150cp 검사 퍼즐 밖 점검**(win_material_guard_check.py, 포지션 1,221·수 654): 새 검사로 좋은 수 WRONG 0 —
  대신 기존 규칙의 약점 발견 → **사용자 결정으로 수정 적용**: BEST 허용 = max(50cp, 최선의 10%), WIN_MATERIAL도 평가가 최선과 50cp 이내면 OK.
  퍼즐 밖 좋은 수 WRONG 26 → 6, 나빠진 판정 0, 리소스 6개 동일, 흐름 1000/1000·400/400 (VERIFICATION 2026-12-10)
- PR [olaseo/chess-puzzle#9](https://github.com/olaseo/chess-puzzle/pull/9) → 사용자 지시로 main 병합(8168dd7)

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔. 측정 JSON은 저장소 밖(/home/user/lichess/ — 컨테이너와 함께 사라짐, 요약은 VERIFICATION)
- README는 저장소에 없어 CI 설명은 CLAUDE.md 명령에만 넣음

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 1 답에 따라 시간 상한 변경·재검증 (답이 "그대로"면 할 일 없음)
2. 그 밖에 남은 일은 모두 자료가 필요함(아래 "남은 할 일")
3. (검증 보강, 선택) 메이트 아닌 연습에서 Lichess와 다른 "좋은" 수로 이어 가는 경로 — 판정 수정 뒤 MultiPV 후보에는 그런 수가 없어 run-alt가 측정 대상 0. 화면 동작은 서버 응수 경로 그대로

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- 같은 채점 요청의 응수·평가가 실행마다 다르면: 서버 로그 WARN "시간 상한에 닿음"부터 볼 것. 재현 experiments/reply_repro.sh(서버 재시작 반복, SERVER_ARGS·JAR로 설정·빌드 비교), 엔진 직접 engine_determinism_probe.py --server-order
- 이 컨테이너는 같은 분석도 시간이 ±30% 흔들림 → 1초 근처 포지션은 부하에 민감. 측정 직전 서버 종료·컴파일도 영향(node_limit_check는 quit 대기 5초로 고침)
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
