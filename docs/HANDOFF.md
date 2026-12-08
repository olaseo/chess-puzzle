# HANDOFF — 마지막 갱신: 2026-12-08 (전술 감지 확장: SKEWER·DISCOVERED_ATTACK·HANGING_PIECE)

## 진행 중 (세션 작업 일지, 2026-12-08 퍼즐 DB 테마 연습)
- [시작] 브랜치 claude/awesome-thompson-cu24oz = origin/claude/pensive-euler-1nt0ii(97c0f53) 위에서 시작. 다음: 시작 전 확인
- [시작 전 확인] Stockfish 19, backend 109·건너뜀 0, e2e 17/17, pin 표본 재추출 일치 (VERIFICATION "퍼즐 DB 테마 연습"). DB는 /home/user/lichess/(저장소 밖). 다음: ① 설계 DECISIONS
- [① 설계·② 측정] DECISIONS "퍼즐 DB 테마 연습" 설계. probe(theme당 100): 첫 수 CORRECT FORK 64·PIN 46·SKEWER 53·DA 57·HP 100, goal 생략=WIN_MATERIAL 판정 차이 0 → WIN_MATERIAL 채택(생략은 13수 메이트 추정 1건). 결과 /home/user/lichess/probe_*.json. 다음: API 구현·테스트, build 생성
- [② 생성·③ API·④ 화면·⑤ e2e] 리소스 5×200(272KB, 재생성 HP·FORK 바이트 동일). API GET /api/puzzles/random·/{id}, backend 121개·건너뜀 0. 화면 "테마 연습" 영역, e2e 21/21(기존 17 + 연습 4). 다음: ⑥ 흐름 검증 2회, 걸러진 유형

## 사용자 판단 필요
4. (선택) ●를 판 위·왼쪽·1랭크 옆에 찍는 다른 책이 있으면 이미지 한 장 — 지금은 오른쪽 8랭크 옆만 읽음

## 사용자 결정 (2026-12-08)
- 스큐어 교환형(킹이 비키며 뒤 기물 지킴) **거르지 않음**(그대로). 이 브랜치 **main 병합**(fast-forward)
- DISCOVERED_ATTACK 목표 범위 **그대로**(가치 있는 목표만)
- BEST 목표도 **엔진 최선수면 결과 OK** → 구현함 (4dUNY WRONG → CORRECT)
- 다음 세션 = **전술 감지 확장** (작은 책 판 경고보다 먼저)
- 백 채움 비율(변형 포함 181/285 = 64%, 틀린 차례 0) **그대로 유지**
- 판 뒤집기 시 자동 차례 비움 **그대로 OK**, 이 브랜치 **main 병합**(fast-forward)
- **● 없음 = 백 차례**, turn_truth.json(● 판 4개) 사용자 확인 완료 → 이번 세션 구현
- 책 판 옆 **● = 흑 차례** (구현됨)
- 메이트 퍼즐 보장 범위 **4수**, 노드 한도 **50만 확정**, PR #7 main 병합
- 앱 스크린샷(다른 기물 세트) 인식은 우선순위 낮춤(FEN 입력으로 대신). 카메라 사진은 실물 책 생기면. 배포 방식은 나중에

## 현재 상태
- 메인 흐름 완성 + 책 판 차례 미리 채움. 전술 감지 **5개 전부 지원**(FORK, PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE) → theme 지정 시 모두 CORRECT↔ACCEPTED에 반영
- backend **109개**(건너뜀 0), recognizer 86개(이번 변경 없음), e2e **17/17**. Stockfish 19 고정
- 작업 브랜치 **claude/pensive-euler-1nt0ii** → main에 fast-forward 병합됨 (PR 없음)

## 이번 세션에서 한 일 (2026-12-08, 목표: 전술 감지 확장)
- 시작 전: Stockfish 19, backend 84개·건너뜀 0, PIN 기준선 22/60·6/60 그대로
- experiments/lichess_theme_check.py: `extract`(DB 앞 60만 행·seed 고정 — lichess_pin_sample.json을 똑같이 재추출해 방법 확인) / `check`(theme별 채점 + Python 독립 계산) / `misses`(놓침·오탐 + Lichess cook.py 조건 위치)
  표본 experiments/data/lichess_{skewer,discoveredAttack,hangingPiece}_sample.json (CC0). 화면 확인 experiments/theme_ui_check.cjs
- 정의(DECISIONS 3절)·구현(TacticDetector)·테스트(+24) 순서대로 SKEWER → DISCOVERED_ATTACK → HANGING_PIECE
- Lichess 60+60 첫 수 감지 / 대조군 첫 수: SKEWER 36/3, DISCOVERED_ATTACK 34/0, HANGING_PIECE 60/0. 서버≠Python 0, 반복 3회 같음, FORK·PIN 결과 변화 0.
  놓침은 모두 정의 차이로 분류(대부분 "전술이 두 번째 이후 수에서 나옴" — 그 수에서는 감지). VERIFICATION 4절
- 기존 테스트 기대값 3개 갱신(판정은 그대로, themesFound에 새 전술 추가): GradingJudge Rh8+ → [SKEWER], 디스커버드 핀 → +DISCOVERED_ATTACK, 디스커버드 스큐어 → +DISCOVERED_ATTACK
- 화면: 전술 옵션의 "감지 미지원" 표기 제거, 라벨 "(첫 수에서 감지해 판정에 반영)". 스크린샷 docs/screenshots/{skewer,discovered,hanging}-correct.png
- 한계: 표본 60+60. HANGING_PIECE는 Lichess 정의와 거의 같아 60/60은 구현 확인일 뿐. 이후 수 "수확 잡기"도 themesFound에 나옴(판정은 첫 수만)

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔

## 바로 다음 할 일
1. **퍼즐 DB 테마 연습** (사용자 선택). 프롬프트 docs/prompts/next-session-puzzle-db.md
2. 그 뒤 후보: 작은 책 판 경고(형식 결정 필요), PIN "이미 있는 핀 이용" 포함 여부(지난 질문)

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요) — 지금 기준값은 책 1종 + 컬러 1장에서 정함
- [ ] 카메라 사진 인식: 판 네 꼭짓점 → 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- Lichess 퍼즐 DB는 database.lichess.org에서 약 20MB/분. 표본은 앞 60만 행만 쓰므로 30MB쯤 받고 끊어도 됨(`extract`가 잘린 zst 앞부분을 읽음). theme 채점 1회(120퍼즐) 약 8분
- ● 판정은 책 경로(`_is_book`)에 묶여 있음: 책 판이 화면 캡쳐 경로로 읽히면(어둡게 인쇄 등) ●도 안 읽음 → 놓치는 쪽이라 안전
- eval_turn.py는 기본 방향 auto(화면과 같음), `ORIENT=white`로 고정 가능. 16가지 한 번 약 5분
- recognizer_check.py 결과 줄 끝에 "차례 채움(오탐)" 추가 — 화면 캡쳐에서는 항상 0이어야 함
- 측정 시간(이 컨테이너): eval_perturb 약 5분 20초, 사이트 렌더 200장 1시드 약 4~5분, 책 9·12판 페이지 인식 약 8~9초
- 서버 끄기 `pkill -f '^java .*-jar'` (jar 이름 든 pkill은 자기 셸을 죽임). 백그라운드 명령에 heredoc 없는 `cat > 파일` 금지
- recognizer 테스트는 새 컨테이너에서 `pip install -r requirements-dev.txt` 먼저. 책 이미지는 tmp-images 브랜치 → recognizer/local/ (커밋 금지)
- e2e는 `NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/ [스크린샷 폴더]`
- 클라우드 Docker: `(dockerd > /tmp/dockerd.log 2>&1 &)` → `bash experiments/docker_cloud_build.sh` → `docker compose up -d --no-build`. 끝나면 `docker compose down`, `pkill dockerd`
- Windows PowerShell: `npm.cmd`·`npx.cmd`, `~` 대신 `$HOME`, 컨테이너 파일 넣기 `docker compose cp`. 클라우드: github.com 웹·API 403, releases/download는 됨

## 관련 파일
- 이번 세션: backend/.../grading/TacticDetector.java, TacticDetectorTest·GradingJudgeTest·StockfishGradingTest, experiments/lichess_theme_check.py, experiments/theme_ui_check.cjs, experiments/data/lichess_*_sample.json, frontend/index.html
- recognizer/app/{turn,recognize,main}.py, recognizer/tests/test_turn.py, frontend/{app.js,index.html,style.css}, frontend/e2e/recognize_flow.cjs
- experiments/book_check/ (turn_truth.json, eval_turn.py, stress_turn.py), experiments/recognizer_speed.py, experiments/recognizer_check.py
- docs/DECISIONS.md "책 판 옆 ● → 흑 차례 미리 채움", docs/VERIFICATION.md "책 판 옆 ● → 흑 차례 인식", docs/API.md `turn`
