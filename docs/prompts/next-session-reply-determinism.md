# 다음 세션 프롬프트 — 서버 응수(opponentReply)가 실행마다 바뀌는 원인 찾기·고치기

아래 "---" 아래를 그대로 새 세션에 붙여 넣는다. (2026-12-10 작성, 근거: docs/VERIFICATION.md 2026-12-09 "WIN_MATERIAL 평가 붕괴 검사 적용"·2026-12-10 "BEST 비율 허용" 절, 사용자 요청)

---

작업 브랜치: main에서 새 브랜치로 시작. 단 `origin/claude/relaxed-dirac-wlg793`이 main보다 앞서 있으면(이 프롬프트 파일·HANDOFF 커밋) 그 위에서 시작.

나는 자리를 비우고 끝날 때까지 아무것도 볼 수 없다. 질문 없이 끝까지 진행하고, 내 결정이 필요한 것은 docs/HANDOFF.md 맨 위 "사용자 판단 필요"에 질문으로 남길 것.
시간은 얼마나 걸려도 된다. 서두르지 말고 측정을 충분히 반복할 것. 답변은 한국어로.

## 0. 연속성 규칙 (세션이 끊기거나 컨텍스트가 요약돼도 이어지게)
- 시작하자마자 docs/HANDOFF.md 맨 위에 "## 진행 중 (세션 작업 일지)" 칸을 만들고, 큰 단계가 끝날 때마다
  [단계, 한 일, 결과 숫자, 결과 파일 경로, 다음 단계] 한두 줄을 추가하고 **즉시 커밋·푸시**. 세션 종료 시 "이번 세션에서 한 일"로 정리.
- 측정 결과(JSON·로그)는 저장소 밖(/home/user/lichess/ 등), 요약 숫자는 그때그때 docs/VERIFICATION.md에 적고 커밋.
- 스크립트는 experiments/에 두고 커밋(사용법은 파일 맨 위 docstring). 기존 experiments/engine_determinism_probe.py·theme_puzzle_flow.py는 확장해서 쓴다(복사본 만들지 않기).
- 컨텍스트가 요약된 뒤 재개할 때는 HANDOFF "진행 중" 칸과 `git log --oneline -15`부터 읽는다. 끝난 단계는 다시 하지 않는다.
- 백그라운드 명령은 30분 제한 → 오래 걸리는 측정은 나눠서. 측정은 **동시에 돌리지 않는다**. 측정 중 컴파일 등 CPU 작업 금지, 측정 전 `./gradlew --stop`.
- 서버 끄기는 `pkill -f '^java .*-jar'`. jar는 backend/build/libs/chess-puzzle-backend-0.1.0.jar. 백그라운드 명령에 heredoc 없는 `cat > 파일` 금지.

## 1. 시작 전 확인 (실패하면 멈추고 HANDOFF에 기록)
1. docs/HANDOFF.md, CLAUDE.md, docs/DECISIONS.md "채점 흔들림: 분석을 노드 한도로"·"채점 API 구현"(ucinewgame), docs/VERIFICATION.md "채점 흔들림"·2026-12-09~10 절,
   backend/src/main/java/com/chesspuzzle/engine/{EnginePool,UciEngine}.java, grading/GradingService.java(`grade`: 루트 분석 → 둔 뒤 분석 → `afterAnalysis.bestMove()`가 opponentReply),
   experiments/{engine_determinism_probe,theme_puzzle_flow}.py를 읽는다
2. 환경 chess-puzzle, `/usr/games/stockfish compiler | head -1` = Stockfish 19, `nproc`
3. backend `./gradlew test` **139개 통과·건너뜀 0**(첫 실행 Maven 429면 재실행). recognizer `python3 -m pytest -q` 88. e2e **23/23**
   (`NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/`, 인식 서버도 띄울 것)
4. Lichess DB 앞부분이 없으면: `curl -fsS https://database.lichess.org/lichess_db_puzzle.csv.zst | head -c 32000000 > /home/user/lichess/lichess_db_puzzle.csv.zst`, `pip install zstandard`,
   `python3 experiments/build_theme_puzzles.py candidates <db> /home/user/lichess/cand.json` (후보는 연습 리소스 재생성 확인에 필요)

## 2. 문제 (지금까지 확인한 사실)
- 같은 채점 요청인데 서버 응수(`opponentReply`)가 **서버 실행마다 두 값을 오간다**. 판정(verdict·goal·mateIn·themesFound)은 같다
  - DISCOVERED_ATTACK 5e7cj: 첫 수 d3h7 뒤 응수 g8h7 ↔ f6h7
  - HANGING_PIECE 3gSgn: 첫 수 e7g5 뒤 응수 f3f7 ↔ f3h3 / 2wnl4: 첫 수 g5d2 뒤 응수 c5d6 ↔ c5d5
  - 이전 세션 PIN 0XP2X: d4h4 ↔ d4f4
  - theme_puzzle_flow.py run 결과(/home/user/lichess/flow_da.json·flow_hp.json(1회), fix/flow_*.json(2회), fix2/flow_*.json(3회))에서 1↔2 다름, 2↔3 다름, 1↔3 같음
    (컨테이너가 바뀌었으면 파일이 없을 수 있음 — 재현부터)
- 화면은 Lichess 수순 위에서는 Lichess 응수를 써서 지금 사용자에게 보이는 영향은 없다. 하지만 사용자가 수순을 벗어나거나 자유 풀이(캡쳐·FEN)에서는 응수가 실행마다 달라질 수 있고,
  CLAUDE.md 규칙 "분석량은 노드 한도로 고정해 같은 요청은 같은 결과"에 어긋난다
- 엔진 설정: Threads 1, Hash 16, 루트 MultiPV 5 → 둔 뒤 MultiPV 1, `go nodes 500000 movetime 1000`. 풀 2개(EnginePool), 다시 쓰는 프로세스는 요청마다 `ucinewgame` + `isready`(UciEngine.newGame).
  새 프로세스는 newGame을 부르지 않는다. 한 요청 안에서 루트 분석의 해시를 둔 뒤 분석이 이어 씀(DECISIONS: 메이트 탐지에 필요)
- 노드 한도는 이 컨테이너·CI 러너 3종에서 1초보다 먼저 닿음(node_limit_check.sh 8/8) → 시간 상한이 원인일 가능성은 낮지만 이 포지션들로 직접 확인할 것

## 3. 원인 가설 (측정으로 가릴 것 — 가설을 확인된 사실처럼 쓰지 말 것)
- H1 **프로세스 이력**: `ucinewgame`이 지우지 않는 상태(예: TT 세대 값, 기타 전역 상태)가 남아, 같은 프로세스가 앞서 어떤 요청을 처리했는지에 따라 결과가 달라짐
  (두 실행은 서버 재시작 뒤 앞서 처리한 요청 — 리소스 재생성 등 — 이 달랐음)
- H2 **풀의 어느 프로세스가 받느냐**: 새 프로세스(newGame 안 부름)와 재사용 프로세스의 차이, 또는 두 프로세스의 이력 차이
- H3 **시간 상한**: 이 포지션들의 둔 뒤 분석이 1초에 먼저 닿음 (info의 nodes < 500000)
- H4 응수 후보가 같은 평가(동점)라 아주 작은 차이로 순서가 바뀜 — 원인이라기보다 증폭기일 수 있음

## 4. 단계
① **재현**: 서버를 새로 띄워 위 3(+1)개 요청을 그대로(POST /api/grade — theme_puzzle_flow.py가 보내는 본문과 같게: fen = Lichess FEN + 상대 첫 수, move, goal, theme, movesLeft)
   여러 번 보내 opponentReply를 센다. (a) 새 서버 직후 (b) 다른 요청 N개(예: 리소스 한 theme 채점) 뒤 (c) 동시 요청 2개로 두 프로세스가 생긴 뒤. 서버 재시작 포함 각 10회 이상
② **엔진 직접**: engine_determinism_probe.py를 확장해 서버와 같은 순서(ucinewgame → isready → 루트 MultiPV 5 → 둔 뒤 MultiPV 1, 같은 옵션)로 그 포지션을 분석하되,
   앞서 다른 포지션 k개를 분석한 "이력"을 바꿔 가며(k = 0, 1, 10, 100) bestmove·마지막 info(nodes·depth·score·pv)를 기록. 새 프로세스와 비교. 1초 상한에 닿는지(H3)도 여기서
③ 원인 확정 → DECISIONS에 원인·근거·대안 비교를 먼저 적는다. 후보(측정 결과로 고를 것):
   - 요청마다 상태를 완전히 지우는 UCI 명령이 있으면 사용(Stockfish 19의 옵션 목록 `uci` 출력에서 확인 — 추측으로 쓰지 말 것)
   - 새 프로세스도 첫 요청 전에 newGame을 부르게 맞추기(H2라면)
   - 최후 수단: 요청마다 프로세스 새로 시작 — 응답 시간 증가를 측정해 기록(사용자 결정이 필요할 만큼 느려지면 HANDOFF 질문)
④ 구현 + 단위 테스트(엔진 없이 가능한 부분) + 엔진 테스트 여러 번(StockfishGradingTest 등, "건너뜀" 아닌지)
⑤ 검증 (CLAUDE.md "판정·감지 정의를 바꾸면" 절차와 같은 수준 — 엔진 결과가 바뀔 수 있으므로):
   - ①의 재현 조건 전부에서 응수 차이 0
   - 테마 연습 리소스 6개 재생성 → 바이트 동일인지(달라지면 원인·차이를 기록하고 새 리소스로 theme_puzzle_flow 전체 검증)
   - theme_puzzle_flow.py run 전술 5개·MATE를 **서버 재시작을 사이에 두고 2회** → 모든 수 CORRECT로 끝까지(1000/1000·400/400), 2회 수별 차이 **0**(응수 포함)
   - experiments/win_material_guard_check.py(퍼즐 밖 포지션) 1회 — 판정 분포가 2026-12-10 결과와 같은지
   - node_limit_check.sh, 응답 시간(평균·최대)을 전과 비교해 VERIFICATION에
   - backend 테스트 3회, e2e 23/23 2회, CI 초록
⑥ 원인이 Stockfish 내부라 우리 쪽에서 못 고치면: 고치지 않고 원인·재현 방법·영향 범위를 DECISIONS·VERIFICATION에 남기고 HANDOFF 질문으로

## 지킬 선
- 판정 허용 범위 상수·노드 한도 50만·시간 상한 1초·MultiPV·Hash·Threads·TacticDetector 정의는 바꾸지 않는다(바꿔야 결정성이 생긴다면 측정 근거와 함께 HANDOFF 질문으로)
- Stockfish 버전·설치 절차를 바꾸지 않는다. 체스 규칙 재구현 금지(합법성·메이트는 Stockfish, 화면은 chess.js), python-chess(GPL) 쓰지 않음
- 기존 e2e 23단계·backend 139·recognizer 88 유지. 엔진 관련 테스트는 여러 번 돌리고 "건너뜀"이 아닌지 확인

## 끝나면
- docs/VERIFICATION.md(재현 표·전후 비교), docs/DECISIONS.md(원인·결정), docs/HANDOFF.md(한 화면, 질문은 맨 위), 필요하면 CLAUDE.md 규칙 갱신
- 작업 브랜치에 커밋·푸시하고 PR을 만든다. **병합은 하지 않는다**(사용자 확인 후). 서버·백그라운드 프로세스를 모두 끄고 끝낸다
