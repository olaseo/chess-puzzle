# 다음 세션 프롬프트 — 채점 흔들림 없애기 (goal 추정·verdict 결정성)

아래 "---" 아래를 그대로 새 세션에 붙여 넣는다. (2026-12-07 작성, 근거: docs/HANDOFF.md "바로 다음 할 일")

---

작업 브랜치: main에서 새 브랜치로 시작. 단 `origin/claude/inspiring-keller-7r9mfc`가 main보다 앞서 있으면(HANDOFF·이 프롬프트 파일 커밋) 그 위에서 시작.

나는 자리를 비우고 끝날 때까지 아무것도 볼 수 없다. 질문 없이 끝까지 진행하고, 내 결정이 필요한 것은 docs/HANDOFF.md 맨 위 "사용자 판단 필요"에 질문으로 남길 것.
시간은 얼마나 걸려도 된다. 서두르지 말고 측정을 충분히 반복할 것.

## 0. 연속성 규칙 (세션이 끊기거나 컨텍스트가 요약돼도 이어지게)
- 시작하자마자 docs/HANDOFF.md 맨 위에 "## 진행 중 (세션 작업 일지)" 칸을 만들고, 큰 단계가 끝날 때마다
  [단계, 한 일, 결과 숫자, 결과 파일 경로, 다음 단계] 한두 줄을 추가하고 **즉시 커밋·푸시**한다. 세션 종료 시 이 칸은 정리해 "이번 세션에서 한 일"로 옮긴다.
- 측정 결과(JSON·로그)는 저장소 밖에 두되(용량), 요약 숫자는 그때그때 docs/VERIFICATION.md에 적고 커밋한다. 스크래치 폴더는 지워질 수 있다는 전제로.
- 측정 스크립트를 새로 만들면 experiments/에 두고 커밋한다 (재현 가능하게, 사용법을 파일 맨 위 docstring에).
- 컨텍스트가 요약된 뒤 재개할 때는 HANDOFF "진행 중" 칸과 `git log --oneline -15`부터 읽고 이어 간다. 이미 끝난 측정은 다시 돌리지 않는다.
- 백그라운드 명령은 30분 제한 → 측정 하나씩 따로 실행, 필요하면 timeout을 늘린다. 측정은 동시에 돌리지 않는다(CPU 경합으로 엔진 결과가 흔들림 — 이번 주제의 핵심 변수).
- 백그라운드 명령에 heredoc 없는 `cat > 파일`을 넣지 말 것 (입력을 기다리며 멈춤).

## 1. 시작 전 확인 (실패하면 거기서 멈추고 HANDOFF에 기록)
1. docs/HANDOFF.md, CLAUDE.md, docs/DECISIONS.md "채점 방식 재설계"·"채점 API 구현"·"Stockfish 버전 고정", docs/API.md 판정 규칙 표를 읽는다. 답변은 한국어로.
2. 환경 chess-puzzle, `/usr/games/stockfish compiler | head -1` = Stockfish 19 (PATH에 /usr/games 없음 → 전체 경로로)
3. backend `./gradlew test` 83개 통과·건너뜀 0 (첫 실행 Maven 429면 재실행), recognizer `python3 -m pytest -q` 45개 통과
4. 이 컨테이너의 코어 수(`nproc`)와, 서버 외 다른 무거운 프로세스가 없는지 기록

## 2. 목표
"같은 포지션·같은 수 → 항상 같은 채점 결과(goal 추정·verdict·acceptedMoves)"에 가깝게 만든다. 판정 허용 범위 상수(GradingService의 TOLERANCE·MIN_MATERIAL_GAIN 등)는 **바꾸지 않는다**.

배경 (지난 세션까지 확인한 사실):
- 요청에 goal이 없으면 서버가 추정한다: 최선이 메이트 → MATE, 최선 수순 12반수 안 기물 득실 ≥ 2 → WIN_MATERIAL, 그 외 BEST (GradingService.judge).
  책 다이어그램은 사용자가 목표를 거의 정하지 않으므로 메인 흐름은 이 추정에 기대고 있다.
- 16 vs 19 재측정에서 PIN 표본 282수 중 goal이 16수 달랐고, **19끼리 두 번 돌려도 6수가 달랐다** (verdict는 모두 같았음). docs/VERIFICATION.md "Stockfish 16(apt) → 19".
- 엔진은 이미 Threads=1(UciEngine), 요청마다 `ucinewgame`으로 해시를 비운다(EnginePool). 남은 비결정 원인으로 추정되는 것은 `go movetime 1000`
  (시간 기준이라 실행마다 탐색 노드 수가 다름). 이것은 **추정**이므로 먼저 확인할 것.
- Stockfish 19 소스(/opt/stockfish/sf_19/stockfish/src/search.cpp 2127~2128줄)는 movetime과 nodes 제한을 함께 검사해 먼저 닿는 쪽에서 멈춘다
  → `go nodes N movetime 1000`이면 1초 상한(CLAUDE.md 규칙)을 지키면서, 상한 안에서는 탐색량이 고정된다.

## 3. 순서 (각 단계: 측정 → 기록 → 커밋·푸시)
① **흔들림 실측 (현재 코드, 변경 전 기준선)**
   - 서버(`cd backend && ./gradlew bootRun`)를 띄우고 `python3 experiments/lichess_pin_check.py experiments/data/lichess_pin_sample.json <결과.json>`을 **최소 3회**(1회 약 9~10분).
     회차별 goal·verdict·acceptedMoves를 (퍼즐, 수)마다 비교하는 스크립트를 experiments/에 만든다 (예: experiments/grading_stability_check.py).
   - 서버를 거치지 않는 직접 측정도 한다: 같은 포지션을 Stockfish에 `go movetime 1000`으로 여러 번(예: 흔들린 포지션 × 10회) 돌려 nodes·depth·PV·득실이 어떻게 달라지는지.
     흔들림의 원인이 정말 시간 기준 탐색인지, 득실 계산(materialGain: 수순 길이 짝수 맞추기·12반수 자르기)인지, 둘 다인지 구분한다.
   - 비교용: 메이트 `python3 experiments/lichess_mate_check.py experiments/data/lichess_mate_sample.json <mate.json>`(약 14분),
     경계 `python3 experiments/lichess_boundary_check.py <mate.json>`(약 20분, 메이트 결과 JSON을 입력으로)도 현재 코드로 1회씩 (변경 후와 비교할 기준선).

② **원인이 시간 기준 탐색이면: 노드 고정 분석 시험**
   - 이 컨테이너의 nps를 측정한다 (대표 포지션 20개 이상에서 movetime 1000의 nodes 분포: 최소·중앙값·최대).
   - 후보 N: 1초 안에 대부분 끝나는 값(예: nodes 분포의 하위 10~25% 근처)과 그보다 작은 값 1~2개.
     **N이 1초 상한보다 먼저 닿아야 결정적**이므로 "N에 먼저 닿은 비율"을 함께 기록 (느린 PC·Docker에서는 movetime이 먼저 닿아 다시 비결정적이 될 수 있음 → 이 한계도 기록).
   - 구현: EngineProperties에 노드 한도 설정 추가(예: `engine.analysis-nodes`, 0이면 지금처럼 movetime만), UciEngine.analyse가 `go nodes N movetime T`를 보냄.
     application.yml 기본값, docs/API.md(필요 시), docs/DECISIONS.md에 근거. 단위 테스트로 보내는 명령 확인.
   - 측정: 같은 PIN 표본 3회 → 흔들림이 줄었는지 (goal·verdict·acceptedMoves 불일치 수). 메이트·경계 검사 1회씩 → 변경 전 기준선과 비교.
     backend 테스트 **최소 5회**(`--rerun-tasks`, 건너뜀 0·실패 0 확인 — CLAUDE.md 규칙).
   - 응답 시간: 채점 1회 최대·평균이 변경 전보다 늘지 않는지 (1초 상한 유지).

③ **원인이 득실 계산 쪽이면** (또는 노드 고정 후에도 남으면)
   - 남은 흔들림 포지션을 하나씩 보고 원인을 적는다. 상수를 바꾸는 해결은 하지 말고 "사용자 판단 필요"로 후보만 남긴다
     (예: 추정 시 MultiPV 후보 여러 줄의 득실을 함께 보기, 히스테리시스 등 — 각 후보의 측정 결과를 붙여서).

## 4. 지킬 선 (변경을 채택하는 조건)
- 채택 조건: (a) 흔들림(3회 비교 불일치 수)이 줄고, (b) 메이트 검사 정답 흐름 44/44 매 수 CORRECT·"정답 아닌 첫 수" 기대 일치 44/44 유지,
  (c) 경계 검사 기대 일치 유지, (d) PIN 표본 verdict 분포가 크게 바뀌지 않음 — 바뀐 수는 전부 목록으로 남기고 이유를 본다,
  (e) backend 테스트 5회 모두 통과·건너뜀 0, (f) 1초 상한 유지
- **ACCEPTED/WRONG 경계가 움직이면(기대와 다른 판정이 새로 생기면) 채택하지 말고** 결과와 함께 "사용자 판단 필요"로 남긴다
- 판정 허용 범위 상수는 바꾸지 않는다. 만약 바꿔야 한다는 결론이면 바꾸지 말고 질문으로 남긴다 (바꿀 때는 API.md 표·DECISIONS 함께 고치는 규칙)
- 인식기(recognizer/)·프론트는 건드리지 않는다 (이번 목표 밖). Stockfish 버전·setup script·Dockerfile도 건드리지 않는다
- 엔진 결과는 실행마다 흔들린다는 전제: 한 번 측정으로 결론 내지 말 것. 숫자에 회차를 붙여 기록
- 과적합 주의: 노드 수 N은 이 컨테이너 속도로 정한 값 → DECISIONS에 측정 근거와 "다른 기기에서는 movetime이 먼저 닿을 수 있음"을 쓰고, HANDOFF에 사용자 확인 항목으로
- 사용자 PC(Windows Docker)에서만 확인 가능한 것(그 기기에서 N이 1초 안에 닿는지)은 확인 절차를 VERIFICATION에 적고 HANDOFF 질문으로

## 5. 끝나면
- docs/VERIFICATION.md: 변경 전→후 표 (흔들림 3회 비교, PIN verdict 분포, 메이트·경계, 응답 시간, backend 테스트 5회), 직접 측정(nodes·depth 분포)
- docs/DECISIONS.md: 채택·기각 이유, N 근거, 한계
- docs/HANDOFF.md: 한 화면 분량, **내 판단이 필요한 질문은 맨 위**, "진행 중" 칸은 "이번 세션에서 한 일"로 정리
- 작업 브랜치에 커밋·푸시. **PR은 만들지 말 것.** 중간에도 큰 단계마다 커밋·푸시
- 서버·백그라운드 프로세스를 모두 끄고 끝낸다
