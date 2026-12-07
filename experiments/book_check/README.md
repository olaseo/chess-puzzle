# 책·PDF 다이어그램 인식 검증

- 이미지: 사용자가 준 책 캡쳐 4장 — 저작권 때문에 저장소에 넣지 않음. recognizer/local/에 두고 실행 (.gitignore). 클라우드에서는 tmp-images 브랜치에서 꺼냄
- truth.json: 이미지별 판 배치 (위→아래, 왼쪽→오른쪽, 백이 아래). 사람이 확대해 눈으로 읽은 것 — **2026-12-07 사용자 확인 완료**
- ambiguous.json: 사람도 판정이 어려운 칸 → 비교에서 뺀다 (064901 5번째 판 c7)
- common.py: 비교 공통 (판 완전 일치, 빈칸/기물 구분, 기물 정확, 틀렸는데 불확실 표시 안 된 칸)
- eval_book.py: 현재 인식기와 비교
- eval_perturb.py: 같은 페이지를 축소·확대·JPEG·밝기·대비로 변형해 다시 측정 (기준값 과적합 확인용).
  인자: [파일 이름 일부 → 그 파일의 틀린 판만 출력, '-' → 출력 안 함] [변형 이름 ...]
- 실행 (recognizer/ 에서): `python3 ../experiments/book_check/eval_book.py`, `python3 ../experiments/book_check/eval_perturb.py`
