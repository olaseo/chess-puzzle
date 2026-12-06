# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 채점 API `POST /api/grade` (backend/, 테스트 76개) + 웹 UI 동작. 전술 감지 FORK·PIN.
- 인식 서버 recognizer/ (FastAPI `POST /recognize`, 테스트 30개): 사이트 화면 캡쳐 → FEN 배치. cburnett(Lichess 기본) 기물 템플릿 합성 비교.
  - 사이트 화면 렌더 600장: 판 찾기 600/600, 배치 완전 일치 600/600 (튜닝에 쓴 묶음 포함 → 새 시드로 재확인 필요)
- **주 인식 대상은 책·PDF 다이어그램** (사용자 결정, docs/DECISIONS.md 하단 2개 항목). 판 여러 개 찾기 `find_boards`/`recognize_all`은 됨(책 4장 23판 전부), 기물 읽기가 미완.
- 인식 결과 확인·수정 화면, docker-compose 없음.

## 이번 세션에서 한 일
- 우선순위 재조정(메인 흐름 먼저) → CLAUDE.md "우선순위", DECISIONS
- 인식 서버 구현·문서: recognizer/README.md, docs/API.md "인식 서버", DECISIONS "인식 서버 1차", experiments/recognizer_check.py
- 책 다이어그램: 판 찾기(빗금 대응 흐림, 한 칸·1px 크기 언덕 오르기, 다중 판), recognizer/app/styles.py(책 판으로 예시 학습 — 효과 없음, 아래)
- 기준 포지션(눈으로 읽음, 사용자 확인 전): experiments/book_check/truth.json

## 책 다이어그램 현재 수치 (experiments/book_check/)
- cburnett 템플릿 그대로: B형(빗금) 13판 중 8판 완전 일치, 틀린 칸은 판 가장자리(h8·f8·d8). A형(점무늬 사진) 10판 0판 — 흰 기물→빈 칸, 흑→백, 흑 킹이 흰색으로 인쇄됨
- styles.py 예시 학습: 나머지 판 전부로 배워도 B형 6/13, A형 0/10 → cburnett보다 나쁨. 판 1~3개로 배우면 더 나쁨(기물 종류가 다 안 나옴)

## 커밋 안 된 변경 / 미완성
- 없음. 책 이미지는 저작권 때문에 저장소에 없음 → `tmp-images` 브랜치(사용자가 올림, 작업 끝나면 삭제)에서 받아 recognizer/local/(git 제외)에 둠

## 바로 다음 할 일 (1개)
- 책 다이어그램 기물 읽기: cburnett 방식을 기본으로 A형 개선(판별 정규화·색 판정) + B형 가장자리 칸(테두리 선 오염) 수정. styles.py는 개선 없으면 삭제. 측정은 eval_book.py

## 남은 할 일 (메인 흐름 먼저)
- [ ] 인식 결과 확인/수정 화면 (업로드 → 판 여러 개면 고르기 → 판에 표시·수정 → 풀이). ●(판 옆)=흑 차례로 미리 채움
- [ ] API에 다중 판 응답 (recognize_all) 반영, docs/API.md 갱신
- [ ] backend Dockerfile + docker-compose, 배포
- [ ] 사이트 화면 새 시드 재검증, "느리지만 메이트" 실제 퍼즐 검증, 여러 수 퍼즐 프론트 자동 테스트
- [ ] (차순위) 퍼즐 DB 테마 연습 + 전술 감지 확장 (PIN 기존 핀 이용 22/60·대조군 6/60 기준, SKEWER 등)

## 알게 된 것 / 주의할 점
- 저장소는 공개. 책 이미지·책에서 뽑은 그림은 커밋 금지. GitHub 업로드 후 나오는 PR 화면에서 병합하면 main에 들어감(PR #1에서 실제로 발생 → 사용자가 삭제)
- 이 세션의 GitHub 권한은 작업 브랜치만 쓰기 가능 (다른 브랜치 삭제·main 수정 불가 → 사용자가 직접)
- 판 찾기: 경계선 점수는 한 칸 어긋나도 비슷함 → 체크무늬 점수로 판정. 원본·흐린 이미지 점수는 섞어 비교하지 말 것
- 사이트 화면 검증: `python3 -m http.server 8765 --bind 127.0.0.1 &` 후 experiments/recognizer_check.py (node playwright, 200장 약 3분)
- 첫 gradle 실행은 Maven 429로 실패할 수 있음 → 재실행. 기물 그림 CC BY-SA 3.0 출처 표기 유지

## 관련 파일
- recognizer/app/recognize.py, recognizer/app/styles.py, recognizer/app/main.py
- experiments/book_check/, experiments/recognizer_check.py
- docs/API.md, docs/DECISIONS.md, docs/VERIFICATION.md
