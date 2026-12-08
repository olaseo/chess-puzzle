# 다음 세션 프롬프트 — 전술 감지 확장 (SKEWER → DISCOVERED_ATTACK → HANGING_PIECE)

아래 "---" 아래를 그대로 새 세션에 붙여 넣는다. (2026-12-08 작성, 근거: docs/HANDOFF.md "바로 다음 할 일", 사용자 결정 "전술 감지부터")

---

작업 브랜치: main에서 새 브랜치로 시작. 단 `origin/claude/sleepy-tesla-mjzuly`가 main보다 앞서 있으면(HANDOFF·이 프롬프트 파일 커밋) 그 위에서 시작.

나는 자리를 비우고 끝날 때까지 아무것도 볼 수 없다. 질문 없이 끝까지 진행하고, 내 결정이 필요한 것은 docs/HANDOFF.md 맨 위 "사용자 판단 필요"에 질문으로 남길 것.
시간은 얼마나 걸려도 된다. 서두르지 말고 측정을 충분히 반복할 것. 답변은 한국어로.

## 0. 연속성 규칙 (세션이 끊기거나 컨텍스트가 요약돼도 이어지게)
- 시작하자마자 docs/HANDOFF.md 맨 위에 "## 진행 중 (세션 작업 일지)" 칸을 만들고, 큰 단계가 끝날 때마다
  [단계, 한 일, 결과 숫자, 결과 파일 경로, 다음 단계] 한두 줄을 추가하고 **즉시 커밋·푸시**. 세션 종료 시 "이번 세션에서 한 일"로 정리.
- 측정 결과(JSON·로그)는 저장소 밖, 요약 숫자는 그때그때 docs/VERIFICATION.md에 적고 커밋.
- 측정 스크립트는 experiments/에 두고 커밋 (사용법은 파일 맨 위 docstring). Lichess 표본(CC0)은 experiments/data/에 커밋해도 됨.
- 컨텍스트가 요약된 뒤 재개할 때는 HANDOFF "진행 중" 칸과 `git log --oneline -15`부터 읽는다. 끝난 측정은 다시 돌리지 않는다.
- 백그라운드 명령은 30분 제한 → 측정 하나씩. 동시에 돌리지 않는다. 백그라운드 명령에 heredoc 없는 `cat > 파일` 금지.
- 서버 끄기는 `pkill -f '^java .*-jar'` (jar 이름 든 pkill은 자기 셸을 죽임).

## 1. 시작 전 확인 (실패하면 멈추고 HANDOFF에 기록)
1. docs/HANDOFF.md, CLAUDE.md, docs/DECISIONS.md "PIN 전술 감지 정의"와 FORK 관련 절, docs/API.md 채점 형식·판정 규칙(theme 부분),
   docs/VERIFICATION.md "PIN 감지: Lichess 실제 퍼즐", backend/.../grading/{TacticDetector,GradingService,Theme}.java, TacticDetectorTest를 읽는다.
2. 환경 chess-puzzle, `/usr/games/stockfish compiler | head -1` = Stockfish 19
3. backend `./gradlew test` 통과·**건너뜀 0** 확인(첫 실행 Maven 오류면 재실행). 기준선: 서버 띄우고
   `python3 experiments/lichess_pin_check.py experiments/data/lichess_pin_sample.json <저장소 밖>/pin.json` → 지난 기록(pin 첫 수 22/60, 대조군 첫 수 6/60)과 같은지

## 2. 목표
연습 전술(theme) 중 감지되지 않는 3개를 감지해 채점에 반영한다. 지금 `TacticDetector.SUPPORTED` = FORK, PIN뿐이고
SKEWER·DISCOVERED_ATTACK·HANGING_PIECE는 theme으로 골라도 판정에 안 쓰인다(feedback 안내만).
순서: **SKEWER → DISCOVERED_ATTACK → HANGING_PIECE**, 하나씩 끝까지(정의 → 구현·테스트 → Lichess 검증 → 문서 → 커밋) 한 뒤 다음.
시간이 모자라면 끝낸 것까지만 SUPPORTED에 넣고, 나머지는 HANDOFF "바로 다음 할 일"로.

## 3. 전술마다 할 일
① 정의: DECISIONS "PIN 전술 감지 정의"와 같은 형식으로 먼저 적는다 (무엇을 보면 참인지, 경계 사례, PIN·FORK와 겹칠 때).
   - SKEWER 출발점: PIN 정의의 거울 — 둔 뒤 내 장거리 기물이 상대 X를 공격, 같은 줄 X 바로 뒤에 상대 Y, X가 킹이거나 X가 Y보다 비쌈(또는 같음?). 새로 생긴 것만
   - DISCOVERED_ATTACK: 내 기물이 비켜서 뒤의 내 장거리 기물이 상대 기물(킹 또는 값어치 있는 기물)을 새로 공격. 디스커버드 체크 포함 여부를 정할 것
   - HANGING_PIECE: 보호받지 않는(또는 덜 비싼 기물로 잡을 수 있는) 상대 기물을 잡는 수. "실제로 공짜인지"는 결과 축(Stockfish 득실)이 이미 본다는 점을 고려해 정의
   - Lichess 태그 정의(lichess-puzzler tagger/cook.py: skewer, discoveredAttack, hangingPiece)와 다른 점을 적어 둔다 (확인 못 하면 "확인 불가"로)
② 구현: TacticDetector에 추가, SUPPORTED에 넣기. **규칙 재구현 금지**(CLAUDE.md) — 공격은 `Board.attacksFrom`/`isAttacked`, 줄 따라가기는 PIN과 같은 기하 계산만.
   합법수 생성은 Java에 넣지 않는다. 단위 테스트(TacticDetectorTest): 참 사례·거짓 사례·경계(PIN/FORK와 동시) 각각.
③ Lichess 검증: lichess_pin_check.py를 일반화한 experiments/lichess_theme_check.py (theme 인자). Lichess 퍼즐 DB(CC0)에서 seed 고정으로
   해당 태그 퍼즐 60 + 태그 없는 대조군 60 추출 → 내 수 전부를 theme=그 전술로 채점. 표: 첫 수 감지 수, 이후 수, 놓침 유형, 대조군 오탐, Python 독립 계산과의 일치.
   놓침·오탐은 "정의 차이"로 설명되는지 하나씩 분류. 설명 안 되는 놓침이 있으면 고친다.
④ 문서: docs/API.md theme 감지 기준·"감지 미지원" 문장, DECISIONS 정의, VERIFICATION 표. 화면 frontend/index.html "(현재 감지는 포크·핀)" 문구 갱신 → Playwright로 직접 확인.

## 4. 지킬 선
- 판정 허용 범위·엔진 설정(노드 한도·시간)은 건드리지 않는다. theme은 CORRECT ↔ ACCEPTED만 바꾼다 (결과 축 WRONG은 그대로)
- 엔진 관련 테스트는 여러 번 돌려 확인 (실행마다 흔들림). "건너뜀"이 아닌지 확인
- 기존 FORK·PIN 결과가 바뀌면 안 됨 (lichess_pin_check 기준선 그대로, TacticDetectorTest 기존 사례 그대로)
- e2e(`node frontend/e2e/recognize_flow.cjs`) 17/17 유지
- 표본 60+60은 작다 → 숫자에 표본 크기, 한계를 DECISIONS에

## 5. 끝나면
- docs/VERIFICATION.md 표, docs/DECISIONS.md 정의·근거, docs/API.md, docs/HANDOFF.md(한 화면, 질문은 맨 위)
- 작업 브랜치에 커밋·푸시. PR은 만들지 말 것. 서버·백그라운드 프로세스를 모두 끄고 끝낸다
