# HANDOFF — 마지막 갱신: 2026-12-08

## 사용자 판단 필요
- 없음

## 사용자 결정 (2026-12-08)
- 메이트 퍼즐 보장 범위 **4수** (Lichess DB 메이트 퍼즐 99.68%가 4수 이하). 7수 이상 확인은 안 함
- 노드 한도 **50만 확정** (engine.analysis-nodes: 500000). 1초 결과와 goal이 다른 15수(긴 메이트 1수 포함)는 수용. PR #7 병합(사용자 지시로 Claude가 병합)

## 사용자 확인 결과 (2026-12-08)
- 새 Windows PC Docker에서 `node_limit_check.sh 500000` → **8/8 N 먼저, 140~513 ms**, 최종 nodes가 클라우드와 8개 모두 같음 → 이 PC에서도 채점 결정적 (VERIFICATION "채점 흔들림" 끝)

- Stockfish sf_19 tar sha256: x86-64 = 릴리스 페이지 digest **일치**, arm64 = 사용자 PC 직접 다운로드 `Get-FileHash` **일치**
- 같은 PC에서 Docker 이미지 상대 e2e **14/14** (VERIFICATION "Docker 이미지 상대 e2e")

## 사용자 결정 (이전 세션, 2026-12-07)
- 책 인식: 퀸 색 불확실 띠 ±0.06, 윤곽 후보 최소 변 64px, 간격 후보 칸 크기, 속도 +18% — 모두 그대로

## 현재 상태
- 메인 흐름 완성. backend 테스트 **84개**, recognizer 45개, e2e 14/14 (Docker 없이·Docker 이미지 둘 다). Stockfish 19 고정
- 채점 분석: `go nodes 500000 movetime 1000` (application.yml `engine.analysis-nodes`, 0이면 예전처럼 시간만). 같은 요청 → 같은 결과 (이 컨테이너)
- **main 병합 완료: PR #7** (노드 한도 50만 + 2026-12-08 사용자 PC 확인 기록). 다음 작업은 main에서 새 브랜치로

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
0. (2026-12-08 사용자 확인) 아이폰 Safari: 접속 양호. 문제 둘:
   - 다른 기물 세트 스크린샷 인식 실패 (체스 앱 화면 18개 중 7개) — 판·격자는 맞고 기물 분류가 cburnett 템플릿뿐이라서 (VERIFICATION "체스 앱 스크린샷 인식 실패").
     **우선순위 낮춤** (2026-12-08 논의): 앱은 기물 테마가 많고, 주 대상은 책(DECISIONS "인식 대상 변경"), 앱 화면은 앱의 FEN 복사 → FEN 입력이 더 정확(차례·캐슬링까지). 여러 세트에 통하는 분류기는 나중 후보
   - 카메라 사진 인식 약함 — 판 찾기에 회전·원근 보정 없음 (코드 확인). 사진 표본 필요
1. 외부 접속·배포 방식(혼자 쓰기 Tailscale/임시 터널 vs 공개 VPS)은 **나중에** (2026-12-08 사용자). 지금 기능 코드는 방식과 무관, 공개 시에만 요청 제한 등 추가
2. (메인 흐름 우선) 실제 모바일 기기·Firefox/Safari 업로드 확인, 또는 배포 준비

## 남은 할 일
- [ ] 공개 배포 전: NNUE 파일 대응 소스 동봉 여부. sha256 대조는 x86-64·arm64 모두 **일치 확인(2026-12-08)**
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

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
