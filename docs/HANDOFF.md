# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- 메인 흐름 완성 (업로드 → 판 고르기 → 확인·수정 → 풀이·채점). backend 테스트 82개, recognizer **42개**, e2e 14/14 (Docker 없이)
- docker compose 동작 확인 (사용자 Windows 로컬). PR #2·#3 main 병합됨
- Stockfish는 16 (개발 환경 apt, 이미지 Ubuntu noble apt) — 테스트 기대값도 16 기준
- 작업 브랜치: claude/stoic-rubin-f8jsk3 (main a4d807c + HANDOFF 커밋 13ccc0f 병합 위)

## 이번 세션에서 한 일 (목표 ① 인식기 개선)
- truth.json 사용자 확인 완료 (수정 없음). 064901 5번째 판 c7은 사람도 판단 불가 → 채점 제외 (experiments/book_check/ambiguous.json)
- 측정 정리: experiments/book_check/common.py, eval_perturb.py 변형 15종(축소·확대·JPEG·밝기·대비)
- 약점 (b) 고침 — find_boards: 읽기 순서 줄 묶기 버그, 같은 크기 재탐색, 마무리 맞춤이 판을 망치면 거부.
  확대 1.3 B형 1→13/13, 확대 1.2 B형 10→13, JPEG60 A형 1→8, 밝게 판 찾기 14→23. 나빠진 곳 없음, 사이트 렌더 800장 그대로 200/200×4
- 약점 (a) 저해상도 A형 옅은 흰 폰: 특징 8가지 조사, 모두 빈칸(뒷장 비침 그림자·빗금)과 겹쳐 **고치지 않음** (과적합 회피)
- 결정: docs/DECISIONS.md "책 페이지 판 찾기 보강", 검증: docs/VERIFICATION.md "인식기 개선: 책 페이지 판 찾기"

## 커밋 안 된 변경 / 미완성
- 없음. 목표 ② Stockfish 버전 업은 사용자 결정으로 다음 세션에 (설치 방법 = 공식 바이너리)

## 바로 다음 할 일 (사용자 지정: 다음 세션)
1. Stockfish 버전 업 16 → 19 (최신 안정판, 2026-09 출시로 확인). **사용자 결정: 공식 릴리스 바이너리**
   - 세 곳을 같은 버전으로: 클라우드 환경 setup script(변경은 사용자 승인), backend/Dockerfile, 테스트 기대값. 엔진 테스트 최소 5회(건너뜀 0·실패 0)
   - CPU 최적화 빌드 선택(avx2 등)과 GPLv3 대응 소스 제공 방법을 DECISIONS "Stockfish GPLv3 고지"에 갱신
   - 막힐 수 있는 것: 이 컨테이너에서 받은 바이너리 실행이 자동 권한 검사에 거부된 적 있음(사용자 허용 필요).
     github.com 릴리스 페이지는 프록시 403 → sf_19 파일 이름 미확인 (sf_18 `stockfish-ubuntu-x86-64-avx2.tar`는 releases/download로 받아짐)

## 남은 할 일
- [ ] 책 인식 약점 (a): 다른 책 이미지 확보 후 작은 학습 분류기 검토, 또는 저해상도 책 판 경고(확인 화면에서 풀이를 막지 않는 안내 — 지금 warnings는 풀이를 막으므로 형식 결정 필요)
- [ ] 책 인식 남은 실패: 축소 0.5(칸 9~12px) 판 못 찾음, 확대 2.0 064901·image.png 판 수 불일치(미조사), 어둡게(γ1.6) B형 흰 퀸 → 흑 퀸 5판
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

## 알게 된 것 / 주의할 점
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지 (git 제외 폴더). 확인용 그림도 저장소 밖(스크래치)에만
- 체크무늬 점수는 판을 살짝 작게 잡아도 오른다 → 위치 정확도 기준으로 쓰지 말 것 (DECISIONS)
- 책 측정은 CPU를 많이 씀: eval_perturb 15종 약 15~25분(4코어 경합 시 더 김). 사이트 렌더 검증은 정적 서버 8765 필요
- 클라우드 컨테이너: 컨테이너 네트워크 외부 차단, apt 미러 차단, github.com 웹 페이지 403 (releases/download와 raw.githubusercontent는 됨)
- 첫 gradle 실행은 Maven 다운로드 실패(429)할 수 있음 → 재실행 (이번에도 1회)
- Windows에서 받은 저장소는 CRLF → 컨테이너에서 실행할 스크립트는 .gitattributes로 LF 고정

## 관련 파일
- recognizer/app/recognize.py (find_boards, _same_size_candidates, _reading_order), recognizer/tests/test_book.py
- experiments/book_check/ (truth.json, ambiguous.json, common.py, eval_book.py, eval_perturb.py, README.md)
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
