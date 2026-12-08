# HANDOFF — 마지막 갱신: 2026-12-08 (세션 종료)

## 진행 중 (세션 작업 일지 — 2026-12-08, 목표: 책 판 옆 ● → 흑 차례 미리 채움)
- [시작] 브랜치 claude/sleepy-tesla-mjzuly = origin/claude/gracious-clarke-sijioy(f8ae12d) 위. 다음: 시작 전 확인(환경·테스트·기준선)
- [시작 전 확인] Stockfish 19, recognizer 45 통과, backend 84(건너뜀 0), eval_book 22/23·기물 417/418, eval_perturb 15종 지난 기록과 같음 (VERIFICATION "● → 흑 차례"). 다음: ① ● 조사
- [① 조사] ● 판 4/23 (064901 #1·#8·#9, image.png), 모두 판 오른쪽 8랭크 옆, 지름 0.45~0.49칸, 틈 0.16~0.20칸. B형은 같은 자리에 랭크 숫자 8. 정답 experiments/book_check/turn_truth.json(사용자 확인 전). 다음: ② recognizer 구현
- [② recognizer] app/turn.py + recognize.py(책 경로·안 뒤집힘일 때만) + main.py `turn`. 테스트 80 통과(+35). eval_turn: 찾음 59/60(변형 15종), 오탐 0/285, 원본 4/4·0/19. 다음: 기물 결과 회귀(eval_book·perturb)·사이트 렌더 오탐·속도, 그다음 ③ frontend
- [회귀·오탐] 사이트 렌더 4시드 800/800·칸 오류 0·차례 오탐 0, fixtures turn 모두 null, eval_book·perturb diff 없음, pytest 81. frontend 변경·e2e 단계 커밋됨(미실행). 다음: 속도, e2e, 화면 확인

## 사용자 판단 필요
- 없음 (다음 세션 확인할 것: 책 판 옆 ● **없을 때** = 백 차례인가? 답 전에는 ● 없음 → 차례 미선택 유지)

## 사용자 결정 (2026-12-08)
- 책 판 옆 **● = 흑 차례**. 다음 세션 목표로 지정
- 메이트 퍼즐 보장 범위 **4수** (Lichess DB 메이트 퍼즐 99.68%가 4수 이하). 7수 이상 확인 안 함
- 노드 한도 **50만 확정**. PR #7 병합(사용자 지시로 Claude가 병합)
- 앱 스크린샷(다른 기물 세트) 인식은 우선순위 낮춤 → 앱의 FEN 복사·FEN 입력으로 대신. 카메라 사진(원근 보정)은 실물 책 생기면. 배포 방식(혼자 쓰기/공개)은 나중에 — 지금 기능 코드와 무관
- 이전(12-07) 책 인식 결정: 퀸 색 띠 ±0.06, 윤곽 최소 변 64px, 간격 후보, 속도 +18% 그대로

## 현재 상태
- 메인 흐름 완성. backend 테스트 **84개**, recognizer 45개, e2e 14/14 (Docker 없이·Docker 이미지 둘 다). Stockfish 19 고정
- 채점 분석: `go nodes 500000 movetime 1000` (application.yml `engine.analysis-nodes`, 0이면 예전처럼 시간만). 같은 요청 → 같은 결과 (이 컨테이너)
- **main 병합 완료: PR #7**. 이후 커밋(HANDOFF·다음 세션 프롬프트)은 claude/gracious-clarke-sijioy에만 있음 → 다음 세션은 그 위에서 시작

## 이번 세션에서 한 일 (2026-12-07~08, 목표: 채점 흔들림 없애기)
- 원인 확인: `go movetime 1000`의 탐색량이 실행마다 ±30% → PV·득실·goal 변동. → `go nodes 500000 movetime 1000` 채택
  PIN 282수 흔들림 14 → 0, verdict 변화 0, 메이트 44/44·44/44, 4~6수 메이트 경계 72/72, 응답 평균 1.77 → 0.95s, backend 84 × 5회 (VERIFICATION·DECISIONS "채점 흔들림")
- 사용자 PC(Windows Docker) 확인: 노드 한도 8/8 먼저(클라우드와 nodes 동일), Docker 이미지 e2e 14/14, Edge 동작, 아이폰 Safari 접속·캡쳐 인식 양호, Stockfish tar sha256 두 개 공식 값과 일치
- 문제 발견: 체스 앱 스크린샷(다른 기물 세트) 18개 중 7개 — cburnett 템플릿뿐이라서 / 카메라 사진 — 회전·원근 보정 없음 (VERIFICATION "체스 앱 스크린샷 인식 실패")
- Lichess 퍼즐 DB 전체 메이트 길이 분포 집계 → 보장 범위 4수 (VERIFICATION "메이트 퍼즐 길이 분포")
- PR #7 main 병합. 다음 세션 프롬프트 docs/prompts/next-session-turn-marker.md

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일
1. **책 판 옆 ●(흑 차례) 인식 → 차례 미리 채움** — 세션 프롬프트: **docs/prompts/next-session-turn-marker.md** (사용자 부재 전제, 연속성 규칙 포함)

## 남은 할 일
- [ ] 카메라 사진 인식: 판 네 꼭짓점 찾기 → 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] (낮음) 앱 스크린샷 다른 기물 세트: 여러 세트에 통하는 분류기 (점유 판정은 문턱값으로 분리됨 — 표본 1장)
- [ ] 배포: 혼자 쓰기(Tailscale/Cloudflare 임시 터널, 코드 변경 없음) 또는 공개(VPS·요청 제한·NNUE 대응 소스 결정·GPLv3 고지)
- [ ] 휴대폰 Firefox·안드로이드 확인 (아이폰 Safari·PC Edge는 됨)

## 알게 된 것 / 주의할 점
- 서버는 요청 처음에만 `ucinewgame` → 둔 뒤 분석은 루트 분석 해시를 이어 씀. 엔진 직접 재현은 이 순서를 따라야 서버와 같은 결과 (mate_node_sweep.py)
- 노드 한도를 바꾸면 goal 추정이 15수 정도 바뀜(BEST ↔ WIN_MATERIAL 경계). 같은 N·같은 기기 안에서만 결정적
- 측정 시간(이 컨테이너): PIN 검사 1회 약 8분(1초) / 약 5분(500k), 메이트 약 14분, Lichess 경계 약 20분, 긴 메이트 경계 약 20분. 백그라운드 30분 제한·동시 실행 금지
- 측정 서버는 `./gradlew bootJar` 후 `java -jar`로 띄우면 gradle 데몬 CPU가 빠짐. 서버 끄기 `pkill -f '^java .*-jar'` (명령줄에 jar 이름이 든 pkill은 자기 셸을 죽임)
- recognizer 테스트는 새 컨테이너에서 `pip install -r requirements-dev.txt` 먼저 (cv2 없음). 첫 gradle 실행은 Maven 실패 가능 → 재실행
- 배경 명령에 `cat > 파일`(heredoc 없이)을 넣으면 입력을 기다리며 멈춤
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지. 로컬 PC에 apt 16이 있으면 EngineVersionTest 실패(의도) → `STOCKFISH_PATH`
- Windows PowerShell: npm은 실행 정책에 막힘 → `npm.cmd`·`npx.cmd`, node 인자의 `~`는 안 바뀜 → `$HOME`. 컨테이너에 파일 넣기는 `docker compose cp` (`<` 리디렉션 없음)
- 클라우드: github.com 웹 페이지·API 403, releases/download와 raw.githubusercontent는 됨. Windows 저장소는 CRLF → 실행 스크립트는 .gitattributes로 LF

## 관련 파일
- backend/src/main/java/com/chesspuzzle/engine/{EngineProperties,UciEngine}.java, grading/GradingService.java, src/main/resources/application.yml
- experiments/ (위 새 스크립트), experiments/data/lichess_{pin,mate}_sample.json
- docs/DECISIONS.md, docs/VERIFICATION.md, docs/API.md, CLAUDE.md
