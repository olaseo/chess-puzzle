# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 설계만 완료, 코드 없음. 결정 사항은 docs/DECISIONS.md.

## 이번 세션에서 한 일
- 서비스 구조·기술 스택·배포 전략 결정
- 저장소 생성, CLAUDE.md / DECISIONS.md / HANDOFF.md 작성

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- docker-compose 뼈대 + Spring Boot 서버 + Stockfish 채점 API (`POST /api/grade`, FEN + 수 → 채점 결과)

## 남은 할 일
- [ ] 웹 체스판 UI + 채점 결과 표시
- [ ] Python 인식 서버 (`POST /recognize`, 템플릿 매칭)
- [ ] 인식 결과 확인/수정 화면
- [ ] 피드백 문장 생성
- [ ] 배포 (로컬 → 터널 → VPS)

## 알게 된 것 / 주의할 점
- 빌드: Gradle + Java 21로 진행 예정 (변경 가능)
- 채점 허용 오차 값은 아직 미정 → 채점 API 만들 때 결정

## 관련 파일
- CLAUDE.md
- docs/DECISIONS.md
