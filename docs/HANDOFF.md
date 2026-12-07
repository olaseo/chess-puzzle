# HANDOFF — 마지막 갱신: 2026-12-07

## 진행 중 (세션 작업 일지 — 2026-12-07, 목표: 채점 흔들림 없애기, 브랜치 claude/gracious-clarke-sijioy)
- [0 시작] 브랜치: origin/claude/inspiring-keller-7r9mfc + origin/main 병합에서 시작. 다음: 시작 전 확인(테스트·환경)
- [1 시작 전 확인] Stockfish 19(x86-64-avx512icl), nproc 4 (Xeon 2.1GHz, 다른 무거운 프로세스 없음), backend 83 통과·건너뜀 0(첫 실행 Maven 실패→재실행), recognizer 45 통과(cv2 없어 requirements-dev 설치 후). 서버는 bootJar 후 `java -jar`로 띄움(gradle 데몬 CPU 배제)
- [① 기준선] PIN 1회차 끝(498s, verdict 첫 수 22/60·6/60 그대로). 결과 스크래치 res/pin_before_N.json. 다음: 2·3회차 → 비교
- [① 기준선 끝] PIN 3회: 한 번이라도 다른 수 goal 5·verdict 0·acceptedMoves 9 (합 14/282), bestMove 0. 메이트 44/44·alt 44/44, 경계 후보 0개(시험 못 함) → experiments/long_mate_boundary.py 추가해 기준선 측정 중. VERIFICATION "채점 흔들림". 다음: 엔진 직접 측정(engine_determinism_probe.py)
- [① 직접 측정·② 노드 시험 끝] 원인 = 시간 기준 탐색(1초 nodes ±30%, depth 1~3 차 → PV·득실 변동). nodes 500k/300k는 N 먼저 100%, 반복 흔들림 0. 700k는 2/70이 1초 먼저→흔들림. VERIFICATION 표. 다음: 서버에 engine.analysis-nodes 구현, N=500k·300k로 PIN 3회·메이트·경계 측정
- [② 서버 측정 끝] 500k: PIN 3회 흔들림 0/282, verdict 변화 0, 메이트 44/44·44/44, 긴 메이트 경계 72/72, 응답 최대 2.0→1.8s(PIN)/1.07s(메이트). 300k: 흔들림 0이지만 긴 메이트 경계 71/72(Q5 Qg1 M5를 WRONG) → 기각. 서버 순서로 Q5 Qg1은 35만 노드 이상 필요 → 500k 여유 1.4배. 다음: 500k 재시작·동시 요청 확인, backend 테스트 5회, 문서

## 사용자 판단 필요
- 없음

## 사용자 결정 (2026-12-07)
- 어둡게 인쇄된 흰 퀸 색: 불확실 띠는 **±0.06 그대로** (넓히지 않음). 오판 5칸 중 2칸은 불확실 표시 없이 남음
- 윤곽 후보 최소 변 **64px 그대로**
- 칸 격자 후보의 "이웃 칸 간격" 칸 크기 **그대로**
- 속도: 변경 전 대비 사이트 캡쳐 +약 18% **이대로** (더 줄이지 않음)

## 현재 상태
- 메인 흐름 완성. backend 테스트 83개, recognizer **45개**, e2e 14/14 (Docker 없이). Stockfish 19 고정
- main 병합 완료: PR #5 (claude/inspiring-keller-7r9mfc, Stockfish 19 + 책 인식 판 찾기 보강). 다음 작업은 main에서 새 브랜치로
- 새 컨테이너에서 setup script의 Stockfish 19 설치 확인됨. 단 `/usr/games`가 PATH에 없어 확인은 `/usr/games/stockfish compiler`로

## 이번 세션에서 한 일 (목표: 책 인식 남은 실패)
- ① 확대 2.0 판 수 불일치 → **고침**. image.png는 원래 맞았고(지난 기록 오류), 064901 판 하나를 놓친 것.
  윤곽이 끊긴 판 + 점무늬 칸의 칸 크기 과대 추정(구멍+3px) → 이웃 칸 간격으로 잰 크기의 격자 후보를 **더함**. 판 찾기 14→23, A형 1→9
  ("바꾸기"는 밝게 γ0.6을 나쁘게 해 기각)
- ② 어둡게 γ1.6 B형 흰 퀸→흑 퀸 5판 → **고치지 않음**. 18px 칸의 흰 퀸은 원래 중간 회색이라 A형·B형을 함께 가르는 기준이 없음 (시도 6가지는 DECISIONS)
- ③ 축소 0.5 판 못 찾음 → **고침**. 판이 73px인데 윤곽 후보 최소 변이 96 → 64(체크무늬 점수 최소 크기). 판 찾기 11→23. 칸 9px라 기물 읽기는 여전히 약함(해상도 한계)
- 속도 조건(간격 후보는 판 크기 차가 경계선 맞추기 범위 밖일 때만) 추가 후 15종·사이트 800장·e2e 재측정 → 결과 그대로, 사이트 캡쳐 느려짐 +32% → +18%
- 15종 중 나빠진 항목 없음, 사이트 렌더 800장 200/200·칸 오류 0, e2e 14/14 → 검증 docs/VERIFICATION.md "책 인식 남은 실패", 결정 docs/DECISIONS.md 같은 제목

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (사용자 지정: 다음 세션 목표)
1. **채점 흔들림 없애기** — 같은 포지션·같은 수의 goal 추정·verdict가 실행마다 바뀜(19끼리 282수 중 6수). 원인 추정: `go movetime`(시간 기준 탐색).
   후보: `go nodes N movetime 1000`(1초 상한 유지, 상한 안에서는 탐색량 고정). 판정 허용 범위 상수는 안 바꿈, 경계가 움직이면 채택 안 하고 질문으로.
   **세션 프롬프트: docs/prompts/next-session-engine-determinism.md** (사용자 부재 전제, 연속성 규칙 포함)

## 남은 할 일
- [ ] 공개 배포 전: NNUE 파일 대응 소스 동봉 여부, sha256을 GitHub 릴리스 asset digest와 대조 (클라우드에서는 403)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요). 축소 0.5에서도 같은 오류가 주를 이룸
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

## 알게 된 것 / 주의할 점
- 칸 구멍 크기는 화면 캡쳐에서도 칸보다 약 1px만 작음(간격이 "+3"보다 대개 2px 작음). +3 후보는 경계선 다듬기가 메워 줘서 동작해 온 것
- 측정 시간(이 컨테이너, 4코어): eval_perturb 15종 약 5분, 사이트 렌더 200장 약 8분/시드(4시드 약 33분). 백그라운드 30분 제한 → 시드별로 나누거나 제한을 늘릴 것. 동시 실행 금지
- 배경 명령에 `cat > 파일`(heredoc 없이)을 넣으면 입력을 기다리며 멈춤 (이번에 30분 낭비)
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지. 첫 gradle 실행은 Maven 429 가능 → 재실행
- 로컬 PC에 apt 16이 있으면 EngineVersionTest가 실패(의도) → `STOCKFISH_PATH`로 19 지정
- 클라우드: github.com 웹 페이지·API 403, releases/download와 raw.githubusercontent는 됨. Windows 저장소는 CRLF → 실행 스크립트는 .gitattributes로 LF

## 관련 파일
- recognizer/app/recognize.py (`_lattice_candidates`, `_cell_pitch`, `_beyond_refine`, `_lattice_windows`, `MIN_CONTOUR`), recognizer/app/book.py (색 판정 `DARK_*`)
- recognizer/tests/test_book.py, experiments/book_check/ (eval_perturb.py 등), experiments/recognizer_check.py
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
