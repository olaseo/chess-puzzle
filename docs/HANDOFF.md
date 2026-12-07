# HANDOFF — 마지막 갱신: 2026-12-07

## 현재 상태
- 메인 흐름 완성 (업로드 → 판 고르기 → 확인·수정 → 풀이·채점). backend 테스트 82개, recognizer 40개, e2e 14/14 (Docker 없이)
- **docker compose 동작 확인 (사용자 Windows 로컬)**: 두 이미지 빌드, recognizer healthy, 업로드→인식→풀이→채점, recognizer 내린 뒤 업로드 안내 수동 확인. 사용자 PC는 8080 사용 중 → `HOST_PORT=18080`
- 클라우드 컨테이너에서는 이미지 빌드 불가 (bridge 네트워크 외부 차단 + apt 미러 차단)
- 이 브랜치(claude/docker-compose-setup-kkv8of)는 claude/cool-volta-13hqg7(PR #2, 미병합)을 병합한 위에 있음

## 이번 세션에서 한 일
- Windows CRLF로 gradlew 실행 실패 → Dockerfile에서 `\r` 제거 + `.gitattributes` LF 고정. compose 바깥 포트 `HOST_PORT`(기본 8080)
- backend 이미지(멀티스테이지, Temurin 21 noble + apt stockfish 16), recognizer 이미지(python 3.13 slim), compose(외부엔 8080만, recognizer는 internal 망)
- application.yml `engine.path`가 `STOCKFISH_PATH`를 읽도록 (테스트와 같은 변수)
- 결정: docs/DECISIONS.md "Docker 이미지·compose" (베이스 이미지, 멀티스테이지, 포트, healthcheck, GPLv3 고지 방법)
- 검증·로컬 확인 절차: docs/VERIFICATION.md "backend Dockerfile + docker-compose"

## 커밋 안 된 변경 / 미완성
- 없음. 이미지 크기 backend 531MB / recognizer 545MB (압축 157/136MB). 미확인: compose 상태 e2e 자동 14/14, 컨테이너 첫 인식 요청 시간

## 바로 다음 할 일 (1개)
- PR #2(cool-volta)와 이 브랜치 병합 순서 정리 → 배포 1단계(Cloudflare Tunnel/ngrok로 compose 공개, 업로드 제한·요청 횟수 제한 확인)
  (선택) e2e `node frontend/e2e/recognize_flow.cjs http://localhost:18080/` 기록

## 남은 할 일
- [ ] PR #2(cool-volta) 병합 여부 결정 (이 브랜치가 그 위에 쌓여 있음)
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
- 첫 gradle 실행은 Maven 다운로드 실패할 수 있음 → 재실행 (이번에도 1회 발생)

## 관련 파일
- docker-compose.yml, .dockerignore, .gitattributes, backend/Dockerfile, recognizer/Dockerfile
- backend/src/main/resources/application.yml
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
