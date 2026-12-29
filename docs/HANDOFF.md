# HANDOFF — 마지막 갱신: 2026-12-29 (복기 화면)

## 사용자 판단 필요
- (사용자가 직접) 병합된 원격 브랜치 `claude/great-lovelace-orkkty`·`claude/sweet-darwin-mj413h` 지우기 — 클라우드 세션은 브랜치 삭제가 막힘(API 403·push --delete 끊김). PR 페이지의 Delete branch
1. 점수 배율(평균 손실 × 10)·커리큘럼 목표 수치(안전 5점 등)가 괜찮은지 — 자체 설계, 1명 20판만 보고 정함(DECISIONS "대시보드")
2. (확인) "세션 후반" 결정들(메이트 칸당 25, 결과 패널 감지 전술 숨김, docker job 유지, 작은 책 판 안내 14px)을 되돌리고 싶으면 말씀만 — 각각 DECISIONS에 근거

## 현재 상태
- Windows: 저장소 루트 `chess-puzzle-update.exe`(업데이트)·`chess-puzzle-start.exe`(실행) — 사용자 PC에서 둘 다 동작 확인(2026-12-11)
- 메인 흐름(캡쳐 → 인식 → 확인 → 풀이) + 테마 연습(전술 5개 + 메이트 1~4수) + **대국 분석**(Lichess·Chess.com 아이디 → 실수·이유·충고, 2026-12-11)
- CI: .github/workflows/ci.yml — backend·recognizer·e2e(직접)·docker(compose e2e). 건너뜀 있으면 실패
- backend **235개**(건너뜀 0), recognizer 88, e2e **41/41**. Stockfish 19. 채점 시간 상한 **2초**·노드 50만
- **먼저 맞혀 보기 + 상대의 위협 찾기**(대국 분석의 켜기 버튼, 오늘 10분의 실수 포지션): ① 내 수 맞혀 보기 → ② 내 수 뒤 상대 최선 응수 찾기 — main 병합 완료(PR olaseo/chess-puzzle#22)
- **서버 응수 결정성 조사**(PR olaseo/chess-puzzle#13, 다른 세션 2026-12-10): 원인 1초 시간 상한, 채점 분석이 시간 상한에 먼저 닿으면 WARN 로그(engine/Analysis `stoppedByTime`). main 병합 완료(PR olaseo/chess-puzzle#23). **채점 시간 상한은 2026-12-15 2초로 바꿈**(사용자 결정 A, main 병합 완료 PR olaseo/chess-puzzle#24, main CI 초록)
- **대시보드 "내 기록"**(화면 위 탭): 점수(100 − 평균 손실 × 10)·원인별 감점·전략 커리큘럼 7단계·이것부터 3가지·오늘 10분(카드·내 실수 포지션·연습)·주 4일 목표·대국 표.
  저장 `GET/PUT /api/profile`(파일, Docker 볼륨 `profile`) — main 병합 완료(PR olaseo/chess-puzzle#21), 사용자 PC Docker에서 동작 확인(2026-12-13)
- 이기는 형세 코치(원칙 `WINNING_*`)·마무리 연습(채점 목표 `CONVERT`)·여러 판 마무리 통계 — main 병합 완료(PR olaseo/chess-puzzle#20)
- 대국 분석 속도(전용 엔진 풀·ReviewCache·빠른 분석: 20판 약 102초, 다시 볼 때 5초, 최대 50판)·총평(`overview`)·좋은 수(`praise`)·여러 대국 요약·실수 포지션 다시 풀기 — main 병합 완료(PR olaseo/chess-puzzle#19)
- 대국 분석·Docker 포트 18080은 **main 병합 완료**(PR olaseo/chess-puzzle#14, 67655e8, main CI 초록). Windows 실행기도 main(PR olaseo/chess-puzzle#15), exe를 저장소 루트에 커밋(PR 다음 것)

## 이번 세션 (2026-12-29, 사용자: "GM Noel Studer 영상에 맞게 복기 시스템" → "고친 설계로 만들기") — 브랜치 claude/peaceful-pascal-rxv4d7, PR 안 만듦
- 복기 화면: frontend/recap.js(새 파일), review.js·dashboard.js·book.js·app.js 연결, 서버 변경 없음. 설계·근거 DECISIONS, 저장 형식 API.md, 검증 VERIFICATION (모두 2026-12-29)
- 영상 내용은 못 봄(YouTube 봇 확인). 사용자가 자막을 붙여 주면 대조. 환경에 www.youtube.com·m.youtube.com·youtu.be·i.ytimg.com·nextlevelchess.com 허용됨(필요 없으면 빼도 됨)
- 후보: 블리츠 6판 묶음 복기(큰 실수·유형만), 진 10판 진단(이해됨 비율로 지식/실행 구분), 시간 사용을 핵심 장면에 붙이기, 취소 직후 재분석(ReviewService가 취소 중 작업을 돌려줌)

## 앞 세션 (2026-12-24, 사용자: "실수 복습장 만들기") — 브랜치 claude/zen-planck-t2jr6d, PR 안 만듦
- "내 기록"에서 푼 실수가 복습장에 쌓이고 1·3·7·21일 간격으로 "오늘 10분"에 다시 나옴 — frontend/{book,dashboard,review,app}.js, 서버 변경 없음
- 규칙·이유 DECISIONS "내 실수 복습장", 저장 형식 API.md `book`, 검증 VERIFICATION (모두 2026-12-24)
- 후보: 분석 화면의 "복습장에 넣기" 버튼, 간격 숫자 조정(자체 설계), 복습 기록을 커리큘럼 지표로

## 같은 세션 앞부분 (2026-12-24, 사용자: "리체스 기능 싹 훑어보고 차별점·넣을 기능 생각해봐") — 코드 변경 없음
- Lichess에 이미 있는 것: 테마 퍼즐(650만, 테마 60+)·퍼즐 대시보드·서버 분석(부정확·실수·블런더)·실수에서 배우기("더 좋은 수 찾기")·인사이트(시간·국면·기물별 통계)·오프닝 탐색기·테이블베이스
- Lichess에 없는 것(우리 차별점): 캡쳐·책 판 인식, 실수의 "왜"와 충고(Lichess 주석은 "Mistake. X was best."뿐 — lila modules/tree Advice.scala), Chess.com 대국까지 묶은 요약·점수·커리큘럼·오늘 10분, 상대의 위협 찾기
- 제안한 방향: ① 내 실수 복습장(간격 반복, 완료) — 아래는 사용자 결정 전 ② 시간 사용 분석은 통계가 아니라 "실수와 묶은 충고"로 ③ 책 다이어그램 여러 장 → 내 문제집 ④ 테마 퍼즐은 늘리지 말고 Lichess 테마 연습으로 링크
- 확인: Lichess 등급 경계는 승률(−1~1) 차 0.1·0.2·0.3 = 5·10·15%p — 우리 값과 같음(2026-12-24 master). 승률 곡선 상수는 아직 대조 안 함(scalachess 쪽)

## 앞 세션 (2026-12-24, 사용자: "지금 가장 중요하게 크게 고쳐야하는 부분", "체스닷컴 olaseo로도 해 봐") — 브랜치 claude/friendly-edison-j1s95d
- 대국 분석의 형세 실수에 "왜": 엔진이 확인한 위협(한 수 쉬어 보기)·폰·구조 이유 11개 — review/PositionExplainer, ReasonCode, ReviewAdvisor
- 버그 수정: 교환 도중에 잘린 기물 손해("8점 손해" 같은 거짓) → review/MaterialLine. 채점 쪽 `GradingService.materialGain`은 같은 방식 그대로(안 고침, 후보)
- 화면: 수순을 눌러 판에서 보기·재생, 화살표, 위협 수순 — frontend/review.js, vendor/cm-chessboard arrows 확장
- olaseo 20판에서 막연한 이유 67 → 16. 수치 VERIFICATION, 근거 DECISIONS, 형식 API.md (모두 2026-12-24). PR 안 만듦

## 앞 세션 (2026-12-20, 사용자: "이게 왜 핀이야?" → "전체 다 검증해봐" → "대국 분석만 수정") — 브랜치 claude/determined-bardeen-nm0qny
- 대국 분석 전술 이름: 의미 없는 폰 핀 제외(TacticDetector `createsMeaningfulPin`, 채점은 안 씀) + 내 수의 이름 순서 공짜 기물 먼저(ReviewJudge `MISSED_TACTICS`)
- 90판 276건 점검: 핀 37/98 → 26/35. 도구 experiments/tactic_label_audit, 수치 VERIFICATION·근거 DECISIONS(2026-12-20)
- 아직 PR 안 만듦. 채점의 PIN은 폰 핀을 계속 인정(불일치, 사용자 결정으로 둠)

## 앞 세션 (2026-12-19, 사용자: "'형세를 제대로 못 읽었다' 너무 두루뭉술한데" → "형세 세분화 먼저") — 브랜치 claude/determined-bardeen-nm0qny
- 형세 실수(POSITION)에 세부 이유 6개: `POSITION_KING_ACTIVITY`·`_KING_SQUARE`·`_PASSER_PUSH`·`_PASSER_STOP`·`_CHECK`·`_RECAPTURE` (review/ReviewJudge `positionDetail`, ReasonCode, ReviewAdvisor 문장·practice null, ReviewDashboard는 모두 "형세 판단"으로 묶음)
- 일반 POSITION 문장에 상대 최선 응수 추가. 근거·보류한 규칙 DECISIONS, 표본 2개 수치 VERIFICATION(2026-12-19), 표 API.md "형세 실수 세분화"
- main 병합 완료(PR olaseo/chess-puzzle#28). 형세 실수의 64~76%는 여전히 일반 문장

## 앞 세션 (2026-12-15, 사용자: "프론트엔드 디자인 미감 좋게 하고 싶어") — 브랜치 claude/sleepy-maxwell-4g7n0q
- frontend/style.css 전면 개편("체스 책 한 페이지": 볼펜 파랑·회청색 판·판정 주석 기호 ! !? ?), index.html 머리 문구 짧게, app.js 판 `cssClass: "ink"`, vendor/fonts(Source Serif 4, OFL)
- 근거 DECISIONS, 검증 VERIFICATION(같은 날): 스크린샷 데스크톱·휴대폰, e2e 35/35. **main 병합 완료**(PR olaseo/chess-puzzle#26, 브랜치 CI 초록)

## 앞 세션 (2026-12-15, 사용자: "시간 상한 2초로 바꿔줘")
- application.yml `engine.analysis-time-ms: 2000`(노드 50만 그대로, 대국 분석 전용 풀 5초·ReviewCache는 무관), node_limit_check.sh 둘째 인자(기본 2000), CI 문구, CLAUDE.md·API.md
- 검증(VERIFICATION 2026-12-15): backend 208 ×3, node_limit 8/8, 부하 재현 흔들림 0·WARN 0, 흐름 2회 1000/1000·400/400 차이 0·WARN 0, e2e 35/35. 리소스 재생성은 안 함

## 앞 세션 (2026-12-14, 사용자: "PR 13 내용 확인하고 머지해줘")
- PR #13 브랜치를 main 위로 병합: 충돌은 GradingService(CONVERT 상수 + 경고 로거 둘 다 유지)와 문서(양쪽 절 모두 유지)뿐

## 앞 세션 (2026-12-13, 사용자: "먼저 맞혀 보기랑 상대 위협 찾기 만들어줘")
- frontend review.js(답 가림·훈련 단계 drill, `stageFinished`), app.js(풀이 옵션 singleMove·orientation·prompt), index.html 켜기 버튼·"다음" 버튼
- "위협" = 내 수 뒤 상대 최선 응수로 정의(DECISIONS 같은 날), 실제 20판 40개 점검 VERIFICATION

## 앞 세션 (2026-12-13, 사용자: "대시보드에 커리큘럼 연결해서 같이 만들어줘")
- backend review/{ReviewDashboard,Curriculum}.java(요약 응답 `dashboard`), profile/(저장), 요약 요청에 `outcome`·`lessonsDone`
- frontend dashboard.js·curriculum.js(카드 21장, 자체 작성), review.js에 바깥용 API(batch·openPgn·startSolve·abandon), index.html 탭·과제 표시줄·카드 창
- 기준값 API.md "대시보드 · 커리큘럼 기준값", 설계·출처 DECISIONS, 수치 VERIFICATION (모두 2026-12-13)
- 화면 시안(구현 전 그림): https://claude.ai/artifact/YVo9M7z4TTJA2PGP4f8Wse ④

## 지난 세션 (2026-12-11, 사용자: "아이디로 대국 불러와 실수·충고, 규칙 기반으로 바로")
- 환경 `chess-puzzle`에 `lichess.org`·`api.chess.com` 허용(사용자 승인)
- backend `games/`(GET /api/games), `review/`(POST·GET·DELETE /api/review: 판정 ReviewJudge, 충고 ReviewAdvisor, 작업 ReviewService), 설정 application.yml `games`·`review`
- frontend `review.js` + index.html·style.css·app.js(review 모드): 목록 → 진행률 → 승률 그래프·요약·충고("연습하기" → 테마 연습)·수순, 판에 둔 수(빨강)·추천 수(초록)
- 설계·한계 DECISIONS "대국 분석", 수치 VERIFICATION 같은 이름, 형식 API.md

## 이번 세션에서 한 일 (2026-12-10, 서버 응수 결정성 — 프롬프트 docs/prompts/next-session-reply-determinism.md)
- **재현**: experiments/reply_repro.sh + theme_puzzle_flow.py `replies`. 부하 없는 순차(새 서버 40회·다른 요청 150개 뒤 15회) 차이 0, 동시 요청(부하)에서 2wnl4 c5d6 2/55 재현
- **원인 = 1초 시간 상한(H3)** (H1 이력·H2 새/재사용 프로세스 아님 — SF19 소스 `ucinewgame`이 모두 초기화, probe `--server-order` 이력 k=0~100 16/16 같음).
  노드 44만~49만에서 예전 "다른 응수" 4개가 그대로 나옴, 같은 요청 시간이 ±30% 흔들림(2wnl4 729~1,172ms)
- **적용(판정 무변경)**: 분석이 노드 한도 전에 시간 상한에 닿으면 WARN 로그 (`Analysis.stoppedByTime`, GradingService). backend 141
- **검증**: 리소스 6개 바이트 동일, 흐름 2회 1000/1000·400/400 수별 차이 0(평가값 3수 다름 = 셋 다 WARN 요청), guard_check 2026-12-10과 같음,
  node_limit_check 8/8(스크립트 quit 대기 2→5초 수정: 부하 시 탐색이 잘리던 측정 결함), 응답 시간 전후 같음, backend 3회·e2e 2회
- 수치 VERIFICATION "2026-12-10 — 서버 응수 결정성", 결정 DECISIONS 같은 날, CLAUDE.md 규칙 한 줄. 측정 JSON /home/user/lichess/rep·ver (컨테이너와 함께 사라짐)

## 지난 세션 후반 (2026-12-09, 사용자: "7~9 빼고 마음대로 — 확인 불가")
- 메이트 연습 칸당 15 → **25**(mate.json 400, 흐름 2회 400/400·차이 0), 메이트 결과 패널 "감지된 전술" 숨김, CI docker job 모든 push 유지(근거 DECISIONS "후속 결정")
- **다른 수 경로 측정**(theme_puzzle_flow run-alt): 흐름은 정상, WRONG 10건은 첫 "다른 인정 수"가 지는 수였기 때문 → alt-evals로 전수 확인 후 아래 판정 수정
- **작은 책 판 안내**: 인식 응답 `notices`(풀이 안 막음), 책 판 칸 < 14px. eval_cellsize.py(판 310) 근거. recognizer 88, e2e 23/23
- **WIN_MATERIAL 평가 붕괴 검사 적용**(사용자 결정): "둔 뒤 평가 ≥ 최선 − 150cp"(최선수·메이트 평가 제외). 리소스 6개 바이트 동일, 흐름 1000/1000·400/400,
  다른 인정 수 139 → 0. e2e 4IENT cxd3 단계는 WRONG으로 교체 (VERIFICATION "WIN_MATERIAL 평가 붕괴 검사 적용")
- 2026-12-10: PR #10(CI docker 빌드 1회 재시도) 병합(7432658), main CI 초록. **150cp 검사 퍼즐 밖 점검**(win_material_guard_check.py, 포지션 1,221·수 654): 새 검사로 좋은 수 WRONG 0 —
  대신 기존 규칙의 약점 발견 → **사용자 결정으로 수정 적용**: BEST 허용 = max(50cp, 최선의 10%), WIN_MATERIAL도 평가가 최선과 50cp 이내면 OK.
  퍼즐 밖 좋은 수 WRONG 26 → 6, 나빠진 판정 0, 리소스 6개 동일, 흐름 1000/1000·400/400 (VERIFICATION 2026-12-10)
- PR [olaseo/chess-puzzle#9](https://github.com/olaseo/chess-puzzle/pull/9) → 사용자 지시로 main 병합(8168dd7)

## 커밋 안 된 변경 / 미완성
- 없음. 서버·백그라운드 프로세스 모두 끔. 측정 JSON은 저장소 밖(/home/user/lichess/ — 컨테이너와 함께 사라짐, 요약은 VERIFICATION)
- README는 저장소에 없어 CI 설명은 CLAUDE.md 명령에만 넣음

## 바로 다음 할 일
0. 대시보드 뒤처리: 사용자 PC(Docker)에서 "내 기록"이 껐다 켜도 남는지 확인, 3·4단계용 구조 감지(고립·이중 폰, 열린 줄 — 지금은 지표 없음), 목표 수치를 더 많은 표본으로 조정
1. 사용자가 정한 순서(2026-12-12 브레인스토밍, "효과 큰 것부터"): ① 이기는 형세 코치·마무리 연습(완료) → ② 먼저 맞혀 보기 + 상대의 위협 찾기(완료) → ③ **시간 사용 분석**(PGN %clk) → ④ 내 실수 복습장(완료 2026-12-24)
   - ②의 뒤처리 후보: 맞힌 비율을 profile에 기록해 커리큘럼 1단계 지표로
   - 왜 나쁜 수인지 뒤처리 후보(2026-12-24): 새 이유의 정밀도 손 판정, 채점의 기물 득실도 교환이 끝난 지점까지 세기(퍼즐 리소스 재생성·검증 필요), "먼저 맞혀 보기"의 위협 단계에 `POSITION_THREAT_ALLOWED` 넣기
   - 형세 세분화 뒤처리 후보(2026-12-19): POSITION_CHECK를 "상대의 위협 찾기" 대상에 넣을지, 채점·테마 연습 PIN에서도 의미 없는 폰 핀 빼기(pin.json 재생성 필요, 2026-12-20 점검), 세부 이유 44개의 정밀도 손 판정(안 함), 기존 WINNING_ENDGAME 문장("킹 전진·앞으로 내고")도 최선이 킹 후퇴일 때 틀릴 수 있음
2. **분석 전용 화면**(시안: https://claude.ai/artifact/YVo9M7z4TTJA2PGP4f8Wse — 요약 성적표·핵심 장면·수순 탭, 평가 막대 — 화살표는 2026-12-24에 넣음). 사용자 "좋다", 화면 구성은 아직
3. 대국 분석의 등급 경계(5·10·15%p)·승률 곡선 상수를 Lichess 원문과 대조(기억 근거 — DECISIONS). CONVERT도 같은 값을 씀
4. 서버 응수 흔들림: 시간 상한 2초로 해결(2026-12-15). 사용자 PC(Docker)에서 `node_limit_check.sh 500000 2000`이 8/8인지는 확인 안 함

## 남은 할 일
- [ ] 다른 책의 ● 위치·모양 확인 (이미지 필요)
- [ ] 카메라 사진 인식: 원근 보정 (실물 책 사진 표본 필요)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰
- [ ] (낮음) 앱 스크린샷 다른 기물 세트, 배포, 휴대폰 Firefox·안드로이드 확인

## 알게 된 것 / 주의할 점
- gradle이 "Could not find …"(404)로 실패하면 Maven Central의 IP 요청 제한일 수 있음(2026-12-24, 응답에 retry-after). 저장소 밖 init 스크립트로 `https://maven-central.storage-download.googleapis.com/maven2`를 앞에 넣으면 됨(`./gradlew -I <파일>`)
- "내 기록"은 `profile.json` 하나(로컬 `~/.chess-puzzle/profile`, e2e는 시작할 때 `PUT {}`로 비움 — **e2e를 실제 쓰는 서버에 돌리면 기록이 지워짐**)
- 숨겼던 판을 다시 보이게 한 직후에는 cm-chessboard가 다시 그리는 중 — 바로 배치를 바꾸면 콘솔 경고(dashboard.js `BOARD_SETTLE_MS`)
- **Stockfish 버전·분석 명령을 바꾸면 `ReviewCache.VERSION`도 올린다**(저장된 엔진 분석이 예전 것이 됨). 저장 폴더: 로컬 `~/.chess-puzzle/review-cache`, Docker 볼륨 `review-cache`(지우기 `docker compose down -v`)
- 빠른 분석(20만 노드)은 경계선 수의 판정이 보통 분석과 다르다 — e2e·테스트를 경계선 판정에 기대지 않게 쓸 것
- CI docker job의 Maven Central 429가 2026-12-11에만 2번(재실행으로 통과) — 되풀이되면 이미지 빌드의 의존성 받기를 손봐야 함
- Docker 바깥 포트 기본값이 **18080**으로 바뀜(2026-12-11, 사용자 결정). bootRun·jar는 8080 그대로 (DECISIONS)
- Lichess API는 User-Agent가 curl 기본값이면 404 — curl로 확인할 때 `-A chess-puzzle-game-review`
- 이 컨테이너에는 recognizer 파이썬 패키지가 없었음: e2e 전에 `pip install -r recognizer/requirements-dev.txt`
- e2e에서 판 배치를 읽을 때는 그리기 대기열 때문에 기다려야 함(`waitPlacement`)
- 같은 채점 요청의 응수·평가가 실행마다 다르면: 서버 로그 WARN "시간 상한에 닿음"부터 볼 것. 재현 experiments/reply_repro.sh(서버 재시작 반복, SERVER_ARGS·JAR로 설정·빌드 비교), 엔진 직접 engine_determinism_probe.py --server-order
- 이 컨테이너는 같은 분석도 시간이 ±30% 흔들림 → 2초 상한에서는 이 컨테이너 최대(1.15초)에 여유 1.7배. 느린 기기·심한 부하면 다시 닿을 수 있음(WARN). 측정 직전 서버 종료·컴파일도 영향(node_limit_check는 quit 대기 5초로 고침)
- CI: 같은 커밋에 push·PR 실행이 겹치면 docker job의 이미지 빌드가 Maven Central 429로 가끔 실패(2026-12-09 1회, 재실행으로 통과). → 이미지 빌드 실패 시 60초 뒤 1회 재시도를 넣음. 그래도 되풀이되면 docker job을 PR·main에서만 돌리기
- Lichess DB는 앞 60만 행만 씀(약 30MB만 받아도 됨). 2026-12-08 판 GameUrl은 `https://lichess.org/game/<id>/...` 형식
- 생성·검증은 서버 채점이 결정적이어야 같은 결과: **측정 중에 컴파일 등 CPU 작업 금지**(1초 시간 상한에 먼저 닿으면 평가가 흔들림 — 재생성 때 평가값만 다른 1건 있었음)
- build 시간(이 컨테이너): theme당 4~11분(통과율 낮을수록 김). theme_puzzle_flow theme당 약 8~10분(정답 수순 끝까지). 백그라운드 30분 제한 → theme 하나씩
- MATE build는 구간당 약 90초(`--bin`), flow MATE 240개 약 6분. Lichess DB 2026-12-09 판 앞 60만 행에서 기존 전술 리소스가 바이트 그대로 재생성됨
- CI 결과·로그는 `gh api`로 읽을 수 있음(runs, jobs/{id}/logs, workflows/ci.yml/dispatches). actions/permissions 경로는 프록시가 막음
- e2e 도우미 `pieceAt`은 이동 테두리 표시가 있는 칸에서 null — 새 단계는 `g[data-piece]` 사용
- 서버 끄기 `pkill -f '^java .*-jar'`. jar 이름은 build/libs/chess-puzzle-backend-0.1.0.jar
- e2e는 `NODE_PATH=/usr/local/lib/node_modules_global node frontend/e2e/recognize_flow.cjs http://localhost:8080/ [스크린샷 폴더]` (인식 서버도 띄울 것)
- 클라우드 Docker: `(dockerd > /tmp/dockerd.log 2>&1 &)` → `bash experiments/docker_cloud_build.sh` → `docker compose up -d --no-build` (이번 세션은 Docker 확인 안 함)

## 관련 파일
- Windows 업데이트: chess-puzzle-update.exe(루트, 커밋), 소스 tools/updater/
- Windows 실행기: chess-puzzle-start.exe(루트, 커밋), 소스 tools/launcher/{main.go,platform_windows.go,platform_other.go,build.sh}
- 대시보드: backend/src/main/java/com/chesspuzzle/{review/ReviewDashboard.java,review/Curriculum.java,profile/}, frontend/{dashboard.js,curriculum.js}, e2e "내 기록" 4단계
- 대국 분석: backend/src/main/java/com/chesspuzzle/{games,review}/, 테스트 같은 패키지, frontend/review.js, e2e 대국 분석 3단계, experiments/review_check.mjs
- CI: .github/workflows/ci.yml, .github/actions/{install-stockfish,setup-playwright}/action.yml, .github/scripts/check_junit.py
- 메이트 연습: puzzles/PracticeKind.java, resources/puzzles/mate.json, PuzzleLibrary·PuzzleController, frontend/{index.html,app.js}(practiceMateIn), e2e 메이트 단계
- 정답 수순 끝까지: grading/{GradeRequest,GradingService}.java, GradingJudgeTest·GradeControllerTest, frontend/app.js(chooseReply·movesLeft), e2e, experiments/theme_puzzle_flow.py
- 테마 연습: backend/src/main/java/com/chesspuzzle/puzzles/, backend/src/main/resources/puzzles/*.json, backend/src/test/java/com/chesspuzzle/puzzles/,
  web/ApiExceptionHandler.java, frontend/{index.html,app.js,style.css}, frontend/e2e/recognize_flow.cjs, experiments/{build_theme_puzzles,theme_puzzle_flow}.py
- docs/DECISIONS.md·VERIFICATION.md "퍼즐 DB 테마 연습"·"정답 수순 끝까지", docs/API.md "GET /api/puzzles/random"
