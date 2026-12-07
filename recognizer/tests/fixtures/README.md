# 인식 테스트 픽스처

- expected.json : 파일 → {placement, orientation(아래쪽 색)}
- gen_*.{png,jpg} : experiments/recognizer_check.py가 만든 이미지 중 골라 담은 것 (seed 20261206).
  이름 = 번호_판색_판크기[_embed(큰 화면 안)][_s축소배율][_jpg품질]_방향. JPEG 것은 다시 품질 90으로 저장.
  포지션은 Lichess 퍼즐 DB(CC0), 판·기물은 cm-chessboard 렌더 (기물 CC BY-SA 3.0, recognizer/README.md).
- ui_page_black.png (1280×860), ui_page_mobile.png (420×860) : 우리 웹 UI(localhost:8080)에 FEN을 적용한 페이지 캡쳐
- partial_board.png : 스크롤돼 판이 한 줄만 보이는 캡쳐 → BOARD_NOT_FOUND 기대
