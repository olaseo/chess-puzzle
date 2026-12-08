# 책·PDF 다이어그램 인식 검증

- 이미지: 사용자가 준 책 캡쳐 4장 — 저작권 때문에 저장소에 넣지 않음. recognizer/local/에 두고 실행 (.gitignore). 클라우드에서는 tmp-images 브랜치에서 꺼냄
- truth.json: 이미지별 판 배치 (위→아래, 왼쪽→오른쪽, 백이 아래). 사람이 확대해 눈으로 읽은 것 — **2026-12-07 사용자 확인 완료**
- turn_truth.json: 판별 ● 표시(흑 차례) 정답 — "b"(● 있음) / null(없음). 순서는 truth.json과 같음. 사람이 확대해 읽은 값, **2026-12-08 사용자 확인 완료** (● 없음 = 백 차례도 사용자 결정).
  ● 있는 판 4개(064901 1·8·9번째, image.png), 없는 판 19개 — 표본이 작음
- ambiguous.json: 사람도 판정이 어려운 칸 → 비교에서 뺀다 (064901 5번째 판 c7)
- common.py: 비교 공통 (판 완전 일치, 빈칸/기물 구분, 기물 정확, 틀렸는데 불확실 표시 안 된 칸)
- eval_book.py: 현재 인식기와 비교
- eval_perturb.py: 같은 페이지를 축소·확대·JPEG·밝기·대비로 변형해 다시 측정 (기준값 과적합 확인용).
  인자: [파일 이름 일부 → 그 파일의 틀린 판만 출력, '-' → 출력 안 함] [변형 이름 ...]
- 실행 (recognizer/ 에서): `python3 ../experiments/book_check/eval_book.py`, `python3 ../experiments/book_check/eval_perturb.py`
- eval_turn.py: ● → 흑 차례 판정을 turn_truth.json과 비교 (원본 + eval_perturb와 같은 변형 15종). 실행 (recognizer/ 에서): `python3 ../experiments/book_check/eval_turn.py`
