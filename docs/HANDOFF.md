# HANDOFF — 마지막 갱신: 2026-12-08 (세션 종료: 책 판 옆 ● → 흑 차례)

## 진행 중 (세션 작업 일지 — 2026-12-08 이어서, 목표: ● 없음 → 백 차례)
- [사용자 결정] ● 정답(turn_truth.json) 맞음, **● 없음 = 백 차례**. 다음: recognizer에서 "확실히 ● 없음"일 때만 turn "w"
- [인식] turn.py 3값(b/w/null) 완료 · pytest 86 통과 · eval_turn 틀린 차례 0 (흑 59/60, 백 auto 181/285·white 192/285) · stress_turn.py로 가짜 ● 그려 점검 → 다음: 프론트 "w" 표시·e2e

## 사용자 판단 필요
1. (답함 2026-12-08: ● 없음 = 백, ● 정답 맞음 → 구현 중)
3. **"판 뒤집기"를 누르면 자동으로 고른 흑 차례를 비우는 동작** 괜찮은지 (●는 백이 아래인 판 기준이라 방향을 바꾸면 뜻이 불확실하다고 봄). 아니면 유지로 바꿀 수 있음
4. (선택) ●를 판 위·왼쪽·1랭크 옆에 찍는 다른 책이 있으면 이미지 한 장 — 지금은 오른쪽 8랭크 옆만 읽음

## 사용자 결정 (2026-12-08)
- **● 없음 = 백 차례**, turn_truth.json(● 판 4개) 사용자 확인 완료
- 책 판 옆 **● = 흑 차례** → 이번 세션 구현
- 메이트 퍼즐 보장 범위 **4수**, 노드 한도 **50만 확정**, PR #7 main 병합
- 앱 스크린샷(다른 기물 세트) 인식은 우선순위 낮춤(FEN 입력으로 대신). 카메라 사진은 실물 책 생기면. 배포 방식은 나중에
- 이전(12-07) 책 인식 결정: 퀸 색 띠 ±0.06, 윤곽 최소 변 64px, 간격 후보, 속도 +18% 그대로

## 현재 상태
- 메인 흐름 완성 + 책 ● → 흑 차례 미리 채움. backend 테스트 **84개**(건너뜀 0), recognizer **81개**, e2e **16/16**. Stockfish 19 고정
- 작업 브랜치 **claude/sleepy-tesla-mjzuly** (origin/claude/gracious-clarke-sijioy 위, main 미병합, PR 없음)

## 이번 세션에서 한 일 (2026-12-08, 목표: 책 판 옆 ● → 흑 차례)
- 시작 전 확인: Stockfish 19, recognizer 45·backend 84 통과, eval_book·eval_perturb 기준선 지난 기록과 같음
- ① 조사: ● 4판/23 — 모두 판 오른쪽 8랭크 옆, 지름 0.45~0.49칸, 틈 0.16~0.20칸. B형은 같은 자리에 랭크 숫자 "8" (VERIFICATION "● 조사")
- ② recognizer/app/turn.py: 책 경로·안 뒤집힌 판에서만, 오른쪽 띠의 원 모양 덩어리가 정확히 하나면 `boards[].turn = "b"`, 아니면 null ("w"는 안 냄)
- ③ 화면: 흑 라디오 미리 선택 + "● 이미지에서 읽음 — 확인하세요"·확인 목록 안내·판 목록 "●흑". 차례를 바꾸면 표시 사라짐, 판 뒤집기면 비움, 되돌리기로 복원
- ④ 측정 (VERIFICATION "책 판 옆 ● → 흑 차례 인식"):
  - 책 4장 원본 4/4·오탐 0/19, 변형 15종 **찾음 59/60·오탐 0/285** (놓친 1 = 어둡게 γ1.6 판이 책 경로에서 빠짐). 표본 작음(● 4판)
  - 사이트 렌더 4시드 800장 **차례 오탐 0**·판 800/800·칸 오류 0, fixtures 캡쳐 9장 null. 책 기물 결과 eval_book·eval_perturb **변화 0**
  - 속도: ● 판정 판당 0.3~0.7ms, 전후 비교 흔들림 안 (experiments/recognizer_speed.py)
- 새 파일: recognizer/app/turn.py, tests/test_turn.py, tests/fixtures/book_synth_turn.png(합성), tools/make_book_turn_fixture.py,
  experiments/book_check/{turn_truth.json, eval_turn.py}, experiments/recognizer_speed.py, docs/screenshots/recognize-6-turn-marker.png

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 1~3 답 반영 (● 없음 = 백이면 recognizer `turn: "w"` 조건 설계 + 오탐 재측정)
2. 브랜치 main 병합 여부 결정 (사용자)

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
- Windows PowerShell: `npm.cmd`·`npx.cmd`, `~` 대신 `$HOME`, 컨테이너 파일 넣기 `docker compose cp`. 클라우드: github.com 웹·API 403, releases/download는 됨

## 관련 파일
- recognizer/app/{turn,recognize,main}.py, recognizer/tests/test_turn.py, frontend/{app.js,index.html,style.css}, frontend/e2e/recognize_flow.cjs
- experiments/book_check/ (turn_truth.json, eval_turn.py), experiments/recognizer_speed.py, experiments/recognizer_check.py
- docs/DECISIONS.md "책 판 옆 ● → 흑 차례 미리 채움", docs/VERIFICATION.md "책 판 옆 ● → 흑 차례 인식", docs/API.md `turn`
