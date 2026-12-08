# HANDOFF — 마지막 갱신: 2026-12-08 (퍼즐 DB 테마 연습)

## 진행 중 (세션 작업 일지, 2026-12-08 테마 연습 — 정답 수순 끝까지)
- [시작] 사용자 결정 반영: ① 메이트 아닌 연습 퍼즐도 **Lichess 정답 수순 끝까지** 두게, ② 걸러진 퍼즐(정의 밖)은 **그대로**. 다음: 설계(DECISIONS)·API
- [구현] GradeRequest.movesLeft(1~10), 2 이상이면 MATE 아니어도 이어감. 화면: Lichess 수순 위면 Lichess 응수. backend 125개(건너뜀 0, 3회). 다음: 흐름 검증 스크립트 갱신 → 1,000개 측정

## 사용자 판단 필요
1. (선택) 메이트 연습 모드(Lichess mateIn1~4만 고르기)를 전술 목록에 추가할까?
2. (선택) theme당 200개·난이도 4구간(~1199/1200–1599/1600–1999/2000~)이 적당한지
3. (선택, 이전) ●를 판 위·왼쪽·1랭크 옆에 찍는 다른 책이 있으면 이미지 한 장

## 사용자 결정 (2026-12-08, 테마 연습)
- 메이트 아닌 연습 퍼즐도 정답 수순 끝까지 둠 (구현 중)
- 걸러진 퍼즐(PIN "이미 있는 핀 이용", DISCOVERED_ATTACK 폰·보호받는 같은 값 목표 등)은 **그대로 제외** — 정의 변경 없음

## 현재 상태
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + **테마 연습**(전술·난이도 → Lichess 퍼즐 → 상대 첫 수 자동 → 같은 채점 → Lichess 정답·링크)
- backend **121개**(건너뜀 0, 3회), e2e **21/21**(기존 17 + 연습 4), recognizer 변경 없음. Stockfish 19
- 작업 브랜치 **claude/awesome-thompson-cu24oz** (pensive-euler 97c0f53 위). PR 없음, main 미병합

## 이번 세션에서 한 일 (2026-12-08, 목표: 퍼즐 DB 테마 연습)
- 설계 DECISIONS "퍼즐 DB 테마 연습": theme당 200개(레이팅 4구간 × 50)를 backend 리소스 JSON으로, Lichess 정답 첫 수가 theme=그 전술로 **CORRECT인 것만**, 상대 첫 수 자동,
  목표 mate 태그 → MATE(mateIn = 내 수 개수, 1~4), 그 밖 **WIN_MATERIAL**(goal 생략과 판정 차이 0/446, 생략은 13수 메이트로 추정한 1건 → 채택 안 함). 크기 상한 1MB(실제 272KB)
- 생성 experiments/build_theme_puzzles.py(candidates/probe/build/stats/rejects). 통과율 FORK 57%·PIN 35%·SKEWER 36%·DA 50%·HP 100%. 재생성 바이트 동일
- API `GET /api/puzzles/random?theme=&minRating=&maxRating=&exclude=`, `GET /api/puzzles/{id}?theme=` (docs/API.md). 400 BAD_REQUEST·404 PUZZLE_NOT_FOUND
- 화면: "테마 연습" 영역. 연습 중 편집 폼 숨김, "판 수정으로" → 연습 전 편집 상태 그대로. 출처 표기 "Lichess 퍼즐 DB (CC0)". 스크린샷 docs/screenshots/practice-*.png
- 검증 experiments/theme_puzzle_flow.py: 넣은 1,000개를 화면 흐름대로 → 첫 수 CORRECT **1000/1000**, 이후 수 WRONG 0, 메이트 95/95 체크메이트까지, 2회 차이 0
- 걸러진 유형: 대부분 전술이 준비 수 뒤에 나옴(FORK 40/40, SKEWER 36/40). PIN·DA는 절반쯤 정의 밖(이미 있는 핀 이용, 폰·보호받는 같은 값 목표) → 넣은 퍼즐은 "첫 수에 전술이 보이는" 쪽으로 편향
- 판정 허용 범위·엔진 설정·TacticDetector 정의는 그대로

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔. 측정 결과 JSON은 저장소 밖(/home/user/lichess/, 컨테이너와 함께 사라짐 — 요약은 VERIFICATION)

## 바로 다음 할 일
1. 위 "사용자 판단 필요" 1·2 결정 후 반영 (스크립트로 리소스 재생성)
2. 그 뒤 후보: 작은 책 판 경고(형식 결정 필요)

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- Lichess DB는 앞 60만 행만 씀(약 30MB만 받아도 됨). 2026-12-08 판 GameUrl은 `https://lichess.org/game/<id>/...` 형식
- 생성·검증은 서버 채점이 결정적이어야 같은 결과: **측정 중에 컴파일 등 CPU 작업 금지**(1초 시간 상한에 먼저 닿으면 평가가 흔들림 — 재생성 때 평가값만 다른 1건 있었음)
- build 시간(이 컨테이너): theme당 4~11분(통과율 낮을수록 김). theme_puzzle_flow theme당 약 4분. 백그라운드 30분 제한 → theme 하나씩
- e2e 도우미 `pieceAt`은 이동 테두리 표시가 있는 칸에서 null — 새 단계는 `g[data-piece]` 사용
- 서버 끄기 `pkill -f '^java .*-jar'`. jar 이름은 build/libs/chess-puzzle-backend-0.1.0.jar
- e2e는 `NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/ [스크린샷 폴더]` (인식 서버도 띄울 것)
- 클라우드 Docker: `(dockerd > /tmp/dockerd.log 2>&1 &)` → `bash experiments/docker_cloud_build.sh` → `docker compose up -d --no-build` (이번 세션은 Docker 확인 안 함)

## 관련 파일
- 이번 세션: backend/src/main/java/com/chesspuzzle/puzzles/, backend/src/main/resources/puzzles/*.json, backend/src/test/java/com/chesspuzzle/puzzles/,
  web/ApiExceptionHandler.java, frontend/{index.html,app.js,style.css}, frontend/e2e/recognize_flow.cjs, experiments/{build_theme_puzzles,theme_puzzle_flow}.py
- docs/DECISIONS.md "퍼즐 DB 테마 연습", docs/VERIFICATION.md "퍼즐 DB 테마 연습", docs/API.md "GET /api/puzzles/random"
