# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- 채점 API `POST /api/grade` (backend/, 테스트 76개) + 웹 UI 동작. 전술 감지 FORK·PIN.
- 인식 서버 recognizer/ (FastAPI `POST /recognize`, 테스트 39개). 판 여러 개 찾기 `find_boards`/`recognize_all`.
  - 사이트 화면(cburnett): 렌더 800장(시드 4개) 800/800
  - **책·PDF 다이어그램**: 판이 무채색 + cburnett와 안 맞으면 app/book.py 경로. 책 4장 23판 중 22판 완전 일치 (전 8판)
- 인식 결과 확인·수정 화면, docker-compose 없음.

## 이번 세션에서 한 일
- recognizer/app/book.py: 테두리 선 지우기 → 점유 판정 → 크기·위치·진하기 탐색 매칭(종류) → 몸통 어두움(색) → 킹 개수 규칙
- recognize.py에 책/화면 경로 나누기 (_is_book: 맞춤 오차 > 20 그리고 채도 ≤ 12)
- styles.py·eval_style.py 삭제 (효과 없음). experiments/book_check/eval_perturb.py 추가
- 수치·과적합 확인: docs/VERIFICATION.md 2026-12-07, 결정: docs/DECISIONS.md "책 다이어그램 기물 읽기"

## 커밋 안 된 변경 / 미완성
- 없음. 책 이미지는 저작권 때문에 저장소에 없음 → `tmp-images` 브랜치(사용자가 올림, 작업 끝나면 삭제)에서 받아 recognizer/local/(git 제외)에 둠

## 바로 다음 할 일 (1개)
- 인식 결과 확인/수정 화면 (업로드 → 판 여러 개면 고르기 → 판에 표시·수정(uncertain 칸 강조) → 풀이). ●(판 옆)=흑 차례로 미리 채움

## 남은 할 일 (메인 흐름 먼저)
- [ ] 사용자에게 truth.json 확인받기 (지금 수치의 기준)
- [ ] 책 인식 약점: 축소된 저해상도(칸 20px 미만) A형의 옅은 흰 폰 → 빈 칸, 판 찾기가 1.3배 확대(B형)·JPEG60(A형)에서 판 하나 놓침. 다른 책 미검증
- [ ] API에 다중 판 응답 (recognize_all) 반영, docs/API.md 갱신
- [ ] backend Dockerfile + docker-compose, 배포
- [ ] "느리지만 메이트" 실제 퍼즐 검증, 여러 수 퍼즐 프론트 자동 테스트
- [ ] (차순위) 퍼즐 DB 테마 연습 + 전술 감지 확장 (PIN 기존 핀 이용 22/60·대조군 6/60 기준, SKEWER 등)

## 알게 된 것 / 주의할 점
- 저장소는 공개. 책 이미지·책에서 뽑은 그림은 커밋 금지. GitHub 업로드 후 나오는 PR 화면에서 병합하면 main에 들어감(PR #1에서 실제로 발생 → 사용자가 삭제)
- 이 세션의 GitHub 권한은 작업 브랜치만 쓰기 가능 (다른 브랜치 삭제·main 수정 불가 → 사용자가 직접)
- 책 경로 기준값(점유 45, 색 0.53, 게이트 20/12)은 책 23판으로 정함 → 새 책 이미지로 재확인 필요. eval_perturb.py로 변형 확인
- 판 찾기: 경계선 점수는 한 칸 어긋나도 비슷함 → 체크무늬 점수로 판정. 원본·흐린 이미지 점수는 섞어 비교하지 말 것
- 사이트 화면 검증: `python3 -m http.server 8765 --bind 127.0.0.1 &` 후 experiments/recognizer_check.py (node playwright, 200장 약 3분)
- 첫 gradle 실행은 Maven 429로 실패할 수 있음 → 재실행. 기물 그림 CC BY-SA 3.0 출처 표기 유지

## 관련 파일
- recognizer/app/recognize.py, recognizer/app/book.py, recognizer/app/main.py, recognizer/tests/test_book.py
- experiments/book_check/, experiments/recognizer_check.py
- docs/API.md, docs/DECISIONS.md, docs/VERIFICATION.md
