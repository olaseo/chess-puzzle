# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- 메인 흐름 완성 (업로드 → 판 고르기 → 확인·수정 → 풀이·채점). backend 테스트 **83개**, recognizer 42개, e2e 14/14 (Docker 없이)
- **Stockfish 19 고정** (공식 릴리스 sf_19 `x86-64-universal`, sha256 고정). 세 곳 맞춤: 클라우드 환경 setup script(사용자 승인·변경 완료), backend/Dockerfile, EngineVersionTest
- 작업 브랜치: claude/gallant-turing-0cc4o6 (main eb89401 위)

## 이번 세션에서 한 일 (목표: Stockfish 16 → 19)
- 최신 안정판 19 재확인. sf_19는 CPU별 빌드 없이 universal 단일 빌드(실행 시 CPU 선택) → avx2 등 선택 문제 사라짐
- 파일 이름은 sf_19 태그의 CI 매트릭스에서 찾음: `stockfish-linux-x86-64-universal.tar.gz` (arm64도 Dockerfile에 고정)
- 릴리스 tar에 같은 태그 소스 포함(태그 원본과 53개 파일 바이트 일치) → GPLv3 대응 소스는 이미지 안 /opt/stockfish/sf_19/stockfish/ 에 함께 둠
- 테스트 19로 5회: 83개 통과·건너뜀 0, 기존 기대값 변경 없음
- 로컬 Docker(사용자 Windows): Stockfish 19 이미지로 채점 동작 확인 (사용자 보고). 포트는 저장소 루트 `.env`의 `HOST_PORT=18080`으로 영구 변경(git 제외)
- 16 vs 19 재측정: PIN 22/60·대조군 6/60, 282수 verdict 모두 같음, 메이트 44/44·경계 후보 0 → **ACCEPTED/WRONG 경계 안 움직임**.
  서버의 goal 자동 추정(BEST↔WIN_MATERIAL)은 16수 달랐으나 19끼리도 6수 달라 흔들림이 주원인으로 보임
- 결정: docs/DECISIONS.md "Stockfish 버전 고정", "Stockfish GPLv3 고지"(갱신). 검증: docs/VERIFICATION.md "Stockfish 16(apt) → 19"

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일
1. (다음 클라우드 세션 시작 시) 새 setup script로 /usr/games/stockfish가 19인지 확인 (`stockfish compiler | head -1`) — 새 컨테이너에서는 아직 미확인
2. **다음 세션 목표 (사용자 지정): 책 인식 남은 실패** — 확대 2.0 판 수 불일치(064901·image.png, 미조사) → 어둡게(γ1.6) B형 흰 퀸→흑 퀸 5판 → 축소 0.5 판 못 찾음.
   사용자 부재 중 진행 예정: 나빠지는 변경은 버리고, 과적합 위험 변경은 "사용자 판단 필요"로 표시

## 남은 할 일
- [ ] goal 자동 추정이 경계 포지션에서 실행마다 바뀜(282수 중 6수, verdict는 불변) — 필요하면 16끼리·19끼리 반복 측정 후 판단
- [ ] 공개 배포 전: NNUE 파일(nn-1a298aa575a0.nnue)을 대응 소스와 함께 둘지 확인, sha256을 GitHub 릴리스 asset digest와 대조 (클라우드에서는 403)
- [ ] 책 인식 약점 (a): 다른 책 이미지 확보 후 작은 학습 분류기 검토, 또는 저해상도 책 판 경고(형식 결정 필요)
- [ ] 책 인식 남은 실패: 축소 0.5 판 못 찾음, 확대 2.0 판 수 불일치(미조사), 어둡게(γ1.6) B형 흰 퀸 → 흑 퀸 5판
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

## 알게 된 것 / 주의할 점
- 로컬 PC에 apt 16이 있으면 EngineVersionTest가 실패(의도) → `STOCKFISH_PATH`로 19 바이너리 지정
- Stockfish 버전 바꿀 때: setup script(사용자 승인)·Dockerfile(sha256 2개)·EngineVersionTest.EXPECTED + DECISIONS 고정값 표
- 측정 시간(4코어): PIN 약 9분, 메이트 약 14분, 경계 약 20분. 백그라운드 명령 30분 제한에 걸리므로 하나씩 나눠 실행하거나 제한을 늘릴 것. 동시 실행은 CPU 경합으로 결과가 흔들림
- 클라우드: github.com 웹 페이지·API·archive 403, releases/download와 raw.githubusercontent는 됨. 이번엔 받은 바이너리 실행이 거부되지 않음
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지. 첫 gradle 실행은 Maven 429 가능 → 재실행
- Windows에서 받은 저장소는 CRLF → 컨테이너에서 실행할 스크립트는 .gitattributes로 LF 고정

## 관련 파일
- backend/Dockerfile, backend/src/test/java/com/chesspuzzle/engine/EngineVersionTest.java
- experiments/lichess_pin_check.py, lichess_mate_check.py, lichess_boundary_check.py, experiments/data/
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
