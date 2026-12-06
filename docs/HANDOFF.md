# HANDOFF — 마지막 갱신: 2026-12-06

## 현재 상태
- 설계 완료, 본 코드 없음. 채점 방식 재설계 완료(목표별 판정 + 전술 감지, 3단계 채점).
- Stockfish로 MATE 판정이 되는 것은 실험으로 확인함.

## 이번 세션에서 한 일
- 서비스 구조·기술 스택·배포 전략 결정 → docs/DECISIONS.md
- 채점 방식을 "엔진 1순위 일치"에서 "목표별 규칙 + 전술 패턴"으로 변경 → docs/DECISIONS.md 하단
- API 형식 초안 → docs/API.md
- Stockfish 판정 실험 → experiments/stockfish_grading_demo.py (Python, 참고용)

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (1개)
- 채점 API 구현: Spring Boot(backend/) + Stockfish UCI 연동 + `POST /api/grade`
  - 1차 범위: goal=MATE, WIN_MATERIAL, BEST 판정 + 3단계 verdict
  - 전술 감지(theme)는 FORK 하나만 먼저
  - 실험 스크립트의 두 포지션을 자동 테스트로 옮기기

## 남은 할 일
- [ ] 전술 감지 확장 (PIN, SKEWER, DISCOVERED_ATTACK, HANGING_PIECE)
- [ ] 여러 수짜리 퍼즐 (상대 응수 포함) 흐름
- [ ] 웹 체스판 UI + FEN 직접 입력 + 채점 결과 표시
- [ ] Python 인식 서버 (`POST /recognize`, 템플릿 매칭)
- [ ] 인식 결과 확인/수정 화면
- [ ] 피드백 문장 생성
- [ ] 배포 (로컬 → 터널 → VPS)
- [ ] (나중에) 퍼즐 DB 테마 연습, Maia 난이도 추정

## 알게 된 것 / 주의할 점
- 환경 준비: `apt-get install -y stockfish` → /usr/games/stockfish (Stockfish 16 확인). Java는 설치돼 있었음(버전 확인 필요).
- 빌드: Gradle + Java 21 예정 (환경의 Java 버전에 맞춰 조정 가능)
- 짧은 분석 시간에서는 메이트 수(M14 vs M6)가 흔들림 → MATE 판정은 시간을 늘리거나 `go mate N` 검증
- 자바 체스 규칙 처리는 chesslib 후보 (유지보수 상태 확인 필요)
- docs/API.md의 "미정" 항목은 구현하며 정하고 DECISIONS.md에 기록

## 관련 파일
- CLAUDE.md
- docs/DECISIONS.md
- docs/API.md
- experiments/stockfish_grading_demo.py
