# 책·PDF 다이어그램 인식 검증

- 이미지: 사용자가 준 책 캡쳐 4장 — 저작권 때문에 저장소에 넣지 않음. recognizer/local/에 두고 실행 (.gitignore)
- truth.json: 이미지별 판 배치 (위→아래, 왼쪽→오른쪽). 사람이 확대해 눈으로 읽은 것 — 사용자 확인 전
- eval_book.py: 현재 인식기와 비교 (판 완전 일치, 빈칸/기물 구분, 기물 정확, 틀렸는데 불확실 표시 안 된 칸)
- eval_perturb.py: 같은 페이지를 축소(0.8·0.65배)·확대(1.3배)·JPEG 압축해 다시 측정 (기준값 과적합 확인용). 인자로 파일 이름 일부를 주면 그 파일의 틀린 판만 출력
- 실행: recognizer/ 에서 `cp ../experiments/book_check/*.{py,json} local/ && python3 local/eval_book.py`
