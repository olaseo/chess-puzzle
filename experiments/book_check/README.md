# 책·PDF 다이어그램 인식 검증 (작업 중)

- 이미지: 사용자가 준 책 캡쳐 4장 — 저작권 때문에 저장소에 넣지 않음. recognizer/local/에 두고 실행 (.gitignore)
- truth.json: 이미지별 판 배치 (위→아래, 왼쪽→오른쪽). 사람이 확대해 눈으로 읽은 것 — 사용자 확인 전
- eval_book.py: 현재 인식기(cburnett 템플릿)와 비교. eval_style.py: 책 스타일 보정(app/styles.py) 평가
- 실행: recognizer/ 에서 `cp ../experiments/book_check/*.{py,json} local/ && python3 local/eval_book.py`
