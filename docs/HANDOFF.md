# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- **메인 흐름 완성**: 이미지 업로드(파일·붙여넣기·끌어 놓기) → 판 여러 개면 고르기 → 판 확인·수정(uncertain 강조, 경고 표시) → 차례·캐슬링·앙파상 입력 → 풀이·채점
- backend: `POST /api/grade`, `POST /api/recognize`(인식 서버 중계) — 테스트 82개. 웹 UI는 같은 서버 `/` (편집 모드 ↔ 풀이 모드)
- recognizer: `POST /recognize` → `{image, boards: [...]}` (판이 하나여도 배열) — 테스트 40개. 책 4장 23판 중 22판 완전 일치
- 브라우저 자동 테스트 frontend/e2e/recognize_flow.cjs 14/14 (두 서버 띄운 뒤 실행)
- docker-compose 없음

## 이번 세션에서 한 일
- recognizer API 다중 판 응답 (하위 호환 없음, 이유는 DECISIONS "다중 판 응답")
- Spring 중계 /api/recognize (CORS 직접 호출과 비교 → DECISIONS "Spring 중계"), 설정 recognizer.url (환경 변수 RECOGNIZER_URL)
- 확인/수정 화면 (사용자 결정: 한 페이지 모드 전환, 팔레트 + 칸 클릭). 차례는 비워 두고 사용자가 꼭 고르게 함
- 검증: docs/VERIFICATION.md 2026-12-07 "인식 결과 확인/수정 화면"

## 커밋 안 된 변경 / 미완성
- 없음. 책 이미지는 recognizer/local/(git 제외)에만 둠

## 바로 다음 할 일 (1개)
- backend Dockerfile + docker-compose (backend + recognizer, 인식 서버는 내부망만, RECOGNIZER_URL=http://recognizer:8001)

## 남은 할 일
- [ ] 사용자에게 truth.json 확인받기 (책 인식 수치의 기준)
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (이번엔 범위 밖으로 보류, 사용자 확인 후)
- [ ] 책 인식 약점: 저해상도 A형 옅은 흰 폰, 판 찾기가 1.3배 확대·JPEG60에서 판 하나 놓침, 다른 책 미검증
- [ ] 실제 모바일 기기·Firefox/Safari에서 업로드·붙여넣기 확인
- [ ] "느리지만 메이트" 실제 퍼즐 검증, 여러 수 퍼즐 프론트 자동 테스트
- [ ] (차순위) 퍼즐 DB 테마 연습 + 전술 감지 확장

## 알게 된 것 / 주의할 점
- 저장소는 공개. 책 이미지·책에서 뽑은 그림·책 화면 스크린샷 커밋 금지 (tmp-images 브랜치 → recognizer/local/)
- 이 세션의 GitHub 권한은 작업 브랜치만 쓰기 가능
- frontend/ 는 processResources로 jar static/에 복사됨 (e2e/는 제외). bootRun 중 프론트만 고쳤으면 backend/build/resources/main/static/에 복사하면 재시작 없이 반영
- e2e: 판 그리기는 비동기 → 기물 확인은 기다리며, 칸 클릭 전 스크롤 확인 (아래 버튼 클릭 뒤 판이 화면 밖일 수 있음)
- 첫 gradle 실행은 Maven 429로 실패할 수 있음 → 재실행. 기물 그림 CC BY-SA 3.0 출처 표기 유지

## 관련 파일
- frontend/app.js, frontend/index.html, frontend/style.css, frontend/e2e/recognize_flow.cjs
- backend/src/main/java/com/chesspuzzle/web/RecognizeController.java, backend/src/main/java/com/chesspuzzle/recognizer/
- recognizer/app/main.py, recognizer/app/recognize.py, recognizer/app/book.py
- docs/API.md, docs/DECISIONS.md, docs/VERIFICATION.md
