# HANDOFF — 마지막 갱신: 2026-12-07

## 사용자 판단 필요
1. **사용자 PC(Windows Docker)에서 50만 노드가 1초보다 먼저 닿는지** 확인해 주세요 (약 10초):
   `docker compose up -d --build` 후 `docker compose cp experiments/node_limit_check.sh backend:/tmp/node_limit_check.sh`, `docker compose exec -T backend sh /tmp/node_limit_check.sh 500000` → 마지막 줄 `N에 먼저 닿음 8/8`이면 OK.
   `1초 먼저 (!)`가 있으면 그 기기에서는 채점이 여전히 흔들릴 수 있음 → 결과(time 값)를 알려 주시면 N을 다시 정함. 절차: docs/VERIFICATION.md "채점 흔들림" 끝
2. **N = 50만 채택의 대가를 받아들일지**: 1초를 다 쓰던 때보다 탐색이 얕아 PIN 282수 중 15수의 goal(추정 목표)이 1초 결과와 달라짐(verdict는 0수 다름).
   그중 1수는 긴 메이트(M14)를 못 봐서 MATE → WIN_MATERIAL. 메이트 판정 여유는 이 표본에서 1.4배(Q5 Qg1이 35만 노드부터 보임), 7수 이상 메이트는 미확인.
   대안: (a) 그대로 50만 (권장, 이 컨테이너에서 1초 안에 항상 닿는 가장 큰 쪽) (b) 0으로 되돌림(예전 1초, 흔들림 14/282) (c) 배포 기기 속도를 보고 다시 정함

## 사용자 결정 (이전 세션, 2026-12-07)
- 책 인식: 퀸 색 불확실 띠 ±0.06, 윤곽 후보 최소 변 64px, 간격 후보 칸 크기, 속도 +18% — 모두 그대로

## 현재 상태
- 메인 흐름 완성. backend 테스트 **84개**, recognizer 45개, e2e 14/14 (Docker 없이). Stockfish 19 고정
- 채점 분석: `go nodes 500000 movetime 1000` (application.yml `engine.analysis-nodes`, 0이면 예전처럼 시간만). 같은 요청 → 같은 결과 (이 컨테이너)
- 작업 브랜치 claude/gracious-clarke-sijioy (keller 브랜치 + main 병합에서 시작). PR 안 만듦

## 이번 세션에서 한 일 (목표: 채점 흔들림 없애기)
- ① 기준선: PIN 282수 × 3회 → 한 번이라도 다른 수 goal 5·verdict 0·acceptedMoves 9 (합 14). 메이트 44/44·44/44
- 원인 확인 (엔진 직접 측정): 1초 nodes가 실행마다 ±30% → depth·PV 변동 → PV 따라 센 득실이 2 경계를 넘나듦. 득실 계산 규칙은 증폭기일 뿐. 최선수는 안 흔들림
- ② 노드 한도 구현 (EngineProperties.analysisNodes, UciEngine.goCommand, 단위 테스트) + N 비교 700k(1초가 먼저 닿아 흔들림)·**500k(채택)**·300k(긴 메이트 경계 71/72 → 기각)
- 500k 결과: 흔들림 14 → **0** (재시작·동시 실행 포함 6회), verdict 바뀐 수 0, 메이트 44/44·44/44, 4~6수 메이트 경계 72/72, 응답 평균 1.77 → 약 0.95s, backend 5회 84 통과·건너뜀 0
- ③ (노드 고정 후 남은 흔들림) 해당 없음 — 0. 판정 허용 범위 상수 변경 없음 → API.md 판정 규칙 표 그대로
- 새 스크립트: experiments/grading_stability_check.py(회차 비교), engine_determinism_probe.py(엔진 직접), long_mate_boundary.py(4~6수 메이트 경계), mate_node_sweep.py(메이트 필요 노드), node_limit_check.sh(기기별 확인). lichess_pin_check.py가 acceptedMoves·응답 시간도 기록
- 검증 docs/VERIFICATION.md "채점 흔들림", 결정 docs/DECISIONS.md "채점 흔들림: 분석을 노드 한도로"

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 1(사용자 PC 노드 확인) 결과 반영
2. (메인 흐름 우선) 실제 모바일 기기·Firefox/Safari 업로드 확인, 또는 배포 준비

## 남은 할 일
- [ ] 공개 배포 전: NNUE 파일 대응 소스 동봉 여부, sha256을 GitHub 릴리스 asset digest와 대조 (클라우드에서는 403)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름
- [ ] 7수 이상 메이트에서 노드 한도 50만의 메이트 판정 확인 (지금 표본은 최장 6수)

## 알게 된 것 / 주의할 점
- 서버는 요청 처음에만 `ucinewgame` → 둔 뒤 분석은 루트 분석 해시를 이어 씀. 엔진 직접 재현은 이 순서를 따라야 서버와 같은 결과 (mate_node_sweep.py)
- 노드 한도를 바꾸면 goal 추정이 15수 정도 바뀜(BEST ↔ WIN_MATERIAL 경계). 같은 N·같은 기기 안에서만 결정적
- 측정 시간(이 컨테이너): PIN 검사 1회 약 8분(1초) / 약 5분(500k), 메이트 약 14분, Lichess 경계 약 20분, 긴 메이트 경계 약 20분. 백그라운드 30분 제한·동시 실행 금지
- 측정 서버는 `./gradlew bootJar` 후 `java -jar`로 띄우면 gradle 데몬 CPU가 빠짐. 서버 끄기 `pkill -f '^java .*-jar'` (명령줄에 jar 이름이 든 pkill은 자기 셸을 죽임)
- recognizer 테스트는 새 컨테이너에서 `pip install -r requirements-dev.txt` 먼저 (cv2 없음). 첫 gradle 실행은 Maven 실패 가능 → 재실행
- 배경 명령에 `cat > 파일`(heredoc 없이)을 넣으면 입력을 기다리며 멈춤
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지. 로컬 PC에 apt 16이 있으면 EngineVersionTest 실패(의도) → `STOCKFISH_PATH`
- 클라우드: github.com 웹 페이지·API 403, releases/download와 raw.githubusercontent는 됨. Windows 저장소는 CRLF → 실행 스크립트는 .gitattributes로 LF

## 관련 파일
- backend/src/main/java/com/chesspuzzle/engine/{EngineProperties,UciEngine}.java, grading/GradingService.java, src/main/resources/application.yml
- experiments/ (위 새 스크립트), experiments/data/lichess_{pin,mate}_sample.json
- docs/DECISIONS.md, docs/VERIFICATION.md, docs/API.md, CLAUDE.md
