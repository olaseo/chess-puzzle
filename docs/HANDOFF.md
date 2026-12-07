# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- 메인 흐름 완성 (업로드 → 판 고르기 → 확인·수정 → 풀이·채점). backend 테스트 82개, recognizer 40개, e2e 14/14 (Docker 없이)
- **docker compose 동작 확인 (사용자 Windows 로컬)**: 두 이미지 빌드, 업로드→인식→풀이→채점, recognizer 내린 뒤 업로드 안내 수동 확인. 사용자 PC는 8080 사용 중 → `HOST_PORT=18080`
- PR #2(확인/수정 화면)·PR #3(Docker) 모두 main에 병합됨 (a4d807c)
- Stockfish는 16 (개발 환경 apt, 이미지 Ubuntu noble apt) — 테스트 기대값도 16 기준

## 이번 세션에서 한 일
- backend 이미지(멀티스테이지, Temurin 21 noble + apt stockfish 16), recognizer 이미지(python 3.13 slim), compose(외부엔 backend만, recognizer는 internal 망)
- Windows CRLF로 gradlew 실행 실패 → Dockerfile에서 `\r` 제거 + `.gitattributes` LF 고정. compose 바깥 포트 `HOST_PORT`(기본 8080)
- application.yml `engine.path`가 `STOCKFISH_PATH`를 읽도록
- 결정: docs/DECISIONS.md "Docker 이미지·compose", 검증: docs/VERIFICATION.md "backend Dockerfile + docker-compose"

## 커밋 안 된 변경 / 미완성
- 없음. 미확인: compose 상태 e2e 자동 14/14, 컨테이너 첫 인식 요청 시간. 이미지 크기 backend 531MB / recognizer 545MB

## 바로 다음 할 일 (사용자 지정: 2개, 순서대로)
1. 인식기 성능 개선 (책 다이어그램 약점부터, 아래 "남은 할 일"의 인식 항목). 기준 truth.json 사용자 확인 먼저
2. Stockfish 버전 업 (16 → 최신 안정판). 개발 환경·Docker 이미지·테스트 기대값을 같은 버전으로 맞춤

## 남은 할 일
- [ ] 사용자에게 truth.json 확인받기 (책 인식 수치의 기준)
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 책 인식 약점: 저해상도 A형 옅은 흰 폰, 1.3배 확대·JPEG60에서 판 하나 놓침, 다른 책 미검증
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

## 알게 된 것 / 주의할 점
- 클라우드 컨테이너: `dockerd`는 직접 띄우면 동작하지만 컨테이너 네트워크는 밖으로 못 나감, 외부 접속은 HTTPS 프록시뿐, apt 미러 차단. host 네트워크 우회는 권한상 거부됨
- Docker 빌드 컨텍스트는 저장소 루트 (frontend/를 jar static/으로 복사하기 때문). .dockerignore가 recognizer/local(책 이미지)을 제외
- 저장소는 공개. 책 이미지·책에서 뽑은 그림·책 화면 스크린샷 커밋 금지 (recognizer/local/만)
- Windows에서 받은 저장소는 CRLF → 컨테이너에서 실행할 스크립트는 .gitattributes로 LF 고정
- 책 이미지는 클라우드 컨테이너에 없음 (recognizer/local/은 git 제외). tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지
- 첫 gradle 실행은 Maven 다운로드 실패할 수 있음 → 재실행 (이번에도 1회 발생)

## 관련 파일
- docker-compose.yml, .dockerignore, .gitattributes, backend/Dockerfile, recognizer/Dockerfile
- backend/src/main/resources/application.yml
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
