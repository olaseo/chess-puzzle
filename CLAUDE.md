# chess-puzzle

보드 캡쳐 → 포지션 인식 → 퍼즐 풀이 → Stockfish 채점·피드백 웹 서비스.

## 구조
- backend/    : Java 21 + Spring Boot (채점 API, Stockfish UCI 프로세스 풀)
- recognizer/ : Python + FastAPI (이미지 → FEN)
- frontend/   : 체스판 UI + chess.js
- docker-compose로 전체 실행

## 규칙
- 채점은 "엔진 1순위 수 일치"가 아니다. 퍼즐 목표(MATE / WIN_MATERIAL / BEST)별 규칙으로 판정한다
- 판정은 두 축: 결과(Stockfish: 메이트 유지·기물 득실) + 패턴(규칙 기반 전술 감지: 포크·핀 등)
- 결과는 정답(CORRECT) / 인정(ACCEPTED) / 오답(WRONG) 3단계
- 인식 결과는 항상 사용자가 확인/수정한 뒤 시작 (차례·캐슬링·앙파상은 사용자 입력)
- Stockfish 분석 시간에 상한을 둔다 (기본 1초)
- API 형식은 docs/API.md, 결정 이유는 docs/DECISIONS.md, 현재 진행 상황은 docs/HANDOFF.md 참고

## 세션 시작 시
1. docs/HANDOFF.md를 먼저 읽는다
2. "다음 할 일" 중 하나만 이번 세션 목표로 잡는다

## 세션 종료 시
- docs/HANDOFF.md를 갱신한다 (한 화면 분량, 파일은 경로만)
