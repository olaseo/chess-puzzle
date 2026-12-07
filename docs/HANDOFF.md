# HANDOFF — 마지막 갱신: 2026-12-07

## 사용자 판단 필요 (먼저 봐 주세요)
1. **어둡게 인쇄된 책의 흰 퀸 색 오판**: 고치지 못함(아래). 색 "불확실" 띠를 ±0.06 → ±0.13으로 넓히면 오판 5칸이 모두 불확실 표시되지만,
   맞게 읽은 퀸도 변형마다 2~8칸 새로 표시됨. 넓힐까요? (상수는 이 5칸을 보고 정한 값 = 과적합 위험) — 근거 docs/DECISIONS.md "책 인식 남은 실패" ②
2. **이번에 바꾼 판 찾기 값 2개는 책 4장 실패를 보고 정함**: 윤곽 후보 최소 변 96 → 64px, 칸 격자 후보에 "이웃 칸 간격" 칸 크기 추가.
   다른 책 이미지가 있으면 그것으로 확인하고 싶음. 그대로 둘까요?
3. (해결) 속도: 사용자 지시로 속도 조건을 재측정 후 채택 → 사이트 캡쳐 +약 32% → **+약 18%** (변경 전 대비). 남은 +18%를 더 줄일지는 판단 필요

## 현재 상태
- 메인 흐름 완성. backend 테스트 83개, recognizer **45개**, e2e 14/14 (Docker 없이). Stockfish 19 고정
- 작업 브랜치: claude/inspiring-keller-7r9mfc (claude/gallant-turing-0cc4o6 63697dc 위, PR 없음 — 둘 다 main 미병합)
- 새 컨테이너에서 setup script의 Stockfish 19 설치 확인됨. 단 `/usr/games`가 PATH에 없어 확인은 `/usr/games/stockfish compiler`로

## 이번 세션에서 한 일 (목표: 책 인식 남은 실패)
- ① 확대 2.0 판 수 불일치 → **고침**. image.png는 원래 맞았고(지난 기록 오류), 064901 판 하나를 놓친 것.
  윤곽이 끊긴 판 + 점무늬 칸의 칸 크기 과대 추정(구멍+3px) → 이웃 칸 간격으로 잰 크기의 격자 후보를 **더함**. 판 찾기 14→23, A형 1→9
  ("바꾸기"는 밝게 γ0.6을 나쁘게 해 기각)
- ② 어둡게 γ1.6 B형 흰 퀸→흑 퀸 5판 → **고치지 않음**. 18px 칸의 흰 퀸은 원래 중간 회색이라 A형·B형을 함께 가르는 기준이 없음 (시도 6가지는 DECISIONS)
- ③ 축소 0.5 판 못 찾음 → **고침**. 판이 73px인데 윤곽 후보 최소 변이 96 → 64(체크무늬 점수 최소 크기). 판 찾기 11→23. 칸 9px라 기물 읽기는 여전히 약함(해상도 한계)
- 속도 조건(간격 후보는 판 크기 차가 경계선 맞추기 범위 밖일 때만) 추가 후 15종·사이트 800장·e2e 재측정 → 결과 그대로, 사이트 캡쳐 느려짐 +32% → +18%
- 15종 중 나빠진 항목 없음, 사이트 렌더 800장 200/200·칸 오류 0, e2e 14/14 → 검증 docs/VERIFICATION.md "책 인식 남은 실패", 결정 docs/DECISIONS.md 같은 제목

## 커밋 안 된 변경 / 미완성
- 없음

## 바로 다음 할 일 (위 질문 답에 따라)
1. ②의 불확실 띠 결정 반영 (넓히기로 하면 book.py DARK_UNSURE, 15종에서 불확실 표시 수 기록)

## 남은 할 일
- [ ] goal 자동 추정이 경계 포지션에서 실행마다 바뀜(282수 중 6수, verdict는 불변)
- [ ] 공개 배포 전: NNUE 파일 대응 소스 동봉 여부, sha256을 GitHub 릴리스 asset digest와 대조 (클라우드에서는 403)
- [ ] 책 인식 약점 (a) 저해상도 A형 옅은 흰 폰: 다른 책 이미지 확보 후 작은 학습 분류기, 또는 저해상도 책 판 경고(형식 결정 필요). 축소 0.5에서도 같은 오류가 주를 이룸
- [ ] 판 옆 ●(흑 차례 표시) 인식 → 차례 미리 채움 (보류, 사용자 확인 후)
- [ ] 실제 모바일 기기·Firefox/Safari 업로드·붙여넣기 확인
- [ ] 배포 (Cloudflare Tunnel/ngrok → VPS). 이미지 배포 시 DECISIONS의 GPLv3 고지 절차 따름

## 알게 된 것 / 주의할 점
- 칸 구멍 크기는 화면 캡쳐에서도 칸보다 약 1px만 작음(간격이 "+3"보다 대개 2px 작음). +3 후보는 경계선 다듬기가 메워 줘서 동작해 온 것
- 측정 시간(이 컨테이너, 4코어): eval_perturb 15종 약 5분, 사이트 렌더 200장 약 8분/시드(4시드 약 33분). 백그라운드 30분 제한 → 시드별로 나누거나 제한을 늘릴 것. 동시 실행 금지
- 배경 명령에 `cat > 파일`(heredoc 없이)을 넣으면 입력을 기다리며 멈춤 (이번에 30분 낭비)
- 책 이미지는 tmp-images 브랜치에서 recognizer/local/로 꺼내 쓰고 커밋 금지. 첫 gradle 실행은 Maven 429 가능 → 재실행
- 로컬 PC에 apt 16이 있으면 EngineVersionTest가 실패(의도) → `STOCKFISH_PATH`로 19 지정
- 클라우드: github.com 웹 페이지·API 403, releases/download와 raw.githubusercontent는 됨. Windows 저장소는 CRLF → 실행 스크립트는 .gitattributes로 LF

## 관련 파일
- recognizer/app/recognize.py (`_lattice_candidates`, `_cell_pitch`, `_beyond_refine`, `_lattice_windows`, `MIN_CONTOUR`), recognizer/app/book.py (색 판정 `DARK_*`)
- recognizer/tests/test_book.py, experiments/book_check/ (eval_perturb.py 등), experiments/recognizer_check.py
- docs/DECISIONS.md, docs/VERIFICATION.md, CLAUDE.md
