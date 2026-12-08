# HANDOFF — 마지막 갱신: 2026-12-08 (● 없음 → 백 차례, e2e 불법 수·Docker)

## 진행 중 (세션 작업 일지, 2026-12-08 전술 감지 확장)
- [0 시작] 브랜치 claude/pensive-euler-1nt0ii (main 10238f6 위, sleepy-tesla는 main과 같음). 다음: 시작 전 확인
- [1 시작 전 확인] Stockfish 19, backend 84개 통과·건너뜀 0. 기준선 lichess_pin_check: pin 첫 수 22/60, 대조군 6/60, 서버≠Python 0 (지난 기록과 같음, /home/user/results/pin_baseline.json). 표본 추출 스크립트 experiments/lichess_theme_check.py가 lichess_pin_sample.json을 똑같이 재추출함 → skewer·discoveredAttack·hangingPiece 표본 experiments/data/. 다음: SKEWER 검증
- [2 SKEWER 끝] 정의 DECISIONS, SUPPORTED에 추가. Lichess skewer 첫 수 36/60(놓침 24 = 이후 수 23 + 뒤 폰 1), 대조군 첫 수 3/60, 서버≠Python 0, 2회 같음, PIN 기준선 변화 0. 테스트 93개. 결과 /home/user/results/skewer_v1*.json. 다음: DISCOVERED_ATTACK
- [3 DISCOVERED_ATTACK 끝] 첫 수 34/60(놓침 26 = 이후 수 16 + 정의 밖 10), 대조군 첫 수 0·이후 2, 서버≠Python 0, 2회 같음, PIN 기준선 변화 0. 테스트 101개(3회). 대조군 4dUNY: 최선수인데 WRONG(기존 결과 축 문제, 질문으로). 결과 /home/user/results/disc_v1*.json. 다음: HANGING_PIECE

## 사용자 판단 필요
4. (선택) ●를 판 위·왼쪽·1랭크 옆에 찍는 다른 책이 있으면 이미지 한 장 — 지금은 오른쪽 8랭크 옆만 읽음

## 사용자 결정 (2026-12-08)
- 다음 세션 = **전술 감지 확장** (작은 책 판 경고보다 먼저)
- 백 채움 비율(변형 포함 181/285 = 64%, 틀린 차례 0) **그대로 유지**
- 판 뒤집기 시 자동 차례 비움 **그대로 OK**, 이 브랜치 **main 병합**(fast-forward)
- **● 없음 = 백 차례**, turn_truth.json(● 판 4개) 사용자 확인 완료 → 이번 세션 구현
- 책 판 옆 **● = 흑 차례** (구현됨)
- 메이트 퍼즐 보장 범위 **4수**, 노드 한도 **50만 확정**, PR #7 main 병합
- 앱 스크린샷(다른 기물 세트) 인식은 우선순위 낮춤(FEN 입력으로 대신). 카메라 사진은 실물 책 생기면. 배포 방식은 나중에

## 현재 상태
- 메인 흐름 완성 + 책 판 차례 미리 채움(● → 흑, ● 확실히 없음 → 백, 애매 → 비움). backend **84개**(이번 변경 없음), recognizer **86개**, e2e **17/17** (직접 실행·Docker 둘 다). Stockfish 19 고정
- 작업 브랜치 **claude/sleepy-tesla-mjzuly** (main에 fast-forward 병합됨, PR 없음)

## 이번 세션에서 한 일 (2026-12-08 이어서, 목표: ● 없음 → 백 차례)
- recognizer/app/turn.py `read_turn` → "b"/"w"/null + 이유. "w"는 ● 자리 전체가 보이고, ●와 비슷한 덩어리·작은 점·판 오른쪽 옆 속이 찬 잉크·둘레 다른 자리 원이 모두 없을 때만 (DECISIONS)
- 화면: "w"면 백 라디오 미리 선택 + "이미지에서 읽음 — 확인하세요"·확인 목록 "●가 없어 백으로 골라 두었습니다"·판 목록 "백". null이면 비움(기존)
- 측정 (VERIFICATION "● 없음 → 백 차례"): eval_turn **틀린 차례 0** (흑 59/60, 백 auto 181/285·white 192/285), 원본 백 17/19.
  가짜 ● 스트레스(experiments/book_check/stress_turn.py) 남은 구멍: 숫자 위에 겹친 아주 작은 점, 1.6칸 넘게 떨어진 ●. 사이트 렌더 200장 차례 오탐 0. read_turn 판당 1.3~4.3ms
- 표본 작음(책 1종 4장 23판, ● 4판) → 과적합 위험. 자동 차례는 항상 표시·변경 가능
- 새/바뀐 파일: experiments/book_check/stress_turn.py, docs/screenshots/recognize-7-turn-white.png
- 이어서: e2e에 "풀이 중 불법 수 거부" 단계 추가(체크 칸 킹·자기 기물 잡기·핀·폰 뒤로). 화면은 이미 막고 있었음(chess.js 합법수만 받음)
- Docker 전체 실행 e2e 17/17 (클라우드 빌드 experiments/docker_cloud_build.sh — 프록시 CA 때문). 인식 서버 끄면 503, 채점은 그대로

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔

## 바로 다음 할 일
1. **전술 감지 확장** (사용자 결정): SKEWER → DISCOVERED_ATTACK → HANGING_PIECE. 프롬프트 docs/prompts/next-session-tactics.md
2. 그 뒤 후보: 작은 책 판 경고(형식 결정 필요), 퍼즐 DB 테마 연습

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요) — 지금 기준값은 책 1종 + 컬러 1장에서 정함
- [ ] 카메라 사진 인식: 판 네 꼭짓점 → 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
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
- recognizer/app/{turn,recognize,main}.py, recognizer/tests/test_turn.py, frontend/{app.js,index.html,style.css}, frontend/e2e/recognize_flow.cjs
- experiments/book_check/ (turn_truth.json, eval_turn.py, stress_turn.py), experiments/recognizer_speed.py, experiments/recognizer_check.py
- docs/DECISIONS.md "책 판 옆 ● → 흑 차례 미리 채움", docs/VERIFICATION.md "책 판 옆 ● → 흑 차례 인식", docs/API.md `turn`
