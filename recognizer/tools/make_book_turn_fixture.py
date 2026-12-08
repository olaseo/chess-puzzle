"""tests/fixtures/book_synth_turn.png 만들기: 합성 책 판 3개(tests/test_book.synth_board) 가로 배치, 가운데 판 오른쪽
8랭크 옆에 ●(흑 차례 표시). 책 이미지는 저작권 때문에 저장소에 없으므로 e2e·테스트용으로 흉내 낸 것.
기물 그림은 cburnett (CC BY-SA 3.0). 실행: cd recognizer && python3 tools/make_book_turn_fixture.py"""
import sys
from pathlib import Path

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from tests.test_book import FENS, synth_board  # noqa: E402
from tests.test_turn import right_of_rank8, with_margin  # noqa: E402

boards = [right_of_rank8(with_margin(synth_board(f), right=0)) if i == 1 else synth_board(f) for i, f in enumerate(FENS)]
page = np.full((boards[0].shape[0] + 40, sum(b.shape[1] for b in boards) + 80, 3), 255, np.uint8)
x = 20
for b in boards:
    page[20:20 + b.shape[0], x:x + b.shape[1]] = b
    x += b.shape[1] + 20
out = Path(__file__).resolve().parent.parent / "tests/fixtures/book_synth_turn.png"
cv2.imwrite(str(out), page)
print(out, page.shape)
