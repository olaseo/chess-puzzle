"""책 판 옆 ● → 흑 차례 (app/turn.py). 책 이미지는 저장소에 없으므로 합성 책 판(test_book.synth_board) 옆에 표시를 그린다.
책에서 본 ●: 판 오른쪽, 8랭크 옆, 지름 약 0.45칸, 판과 틈 약 0.18칸 (docs/VERIFICATION.md "● 조사")."""
from pathlib import Path

import cv2
import numpy as np
import pytest

from app import turn
from app.recognize import recognize, recognize_all
from tests.test_book import FENS, synth_board

FIX = Path(__file__).parent / "fixtures"
CELL = 24
TOP = LEFT = 20  # synth_board의 판 왼쪽 위 (테두리 바깥 여백 20px)


def with_margin(img: np.ndarray, right: int = 60, bottom: int = 0) -> np.ndarray:
    return cv2.copyMakeBorder(img, 0, bottom, 0, right, cv2.BORDER_CONSTANT, value=(255, 255, 255))


def dot(img: np.ndarray, cx: float, cy: float, d: float = 0.45 * CELL, filled: bool = True) -> np.ndarray:
    out = img.copy()
    cv2.circle(out, (round(cx * 8), round(cy * 8)), round(d / 2 * 8), (30, 30, 30), -1 if filled else 2 * 8,
               lineType=cv2.LINE_AA, shift=3)
    return out


def right_of_rank8(img, gap=0.18, d=0.45 * CELL, row=0.0):
    """판 오른쪽 변에서 gap칸 띄운 ●, 중심 높이는 8랭크 줄 가운데 + row칸."""
    x = LEFT + 8 * CELL + gap * CELL + d / 2
    y = TOP + (0.5 + row) * CELL
    return dot(img, x, y, d)


BASE = with_margin(synth_board(FENS[0]))


@pytest.mark.parametrize("orientation", ["white", "auto"])
def test_marker_right_of_rank8_is_black_to_move(orientation):
    assert recognize(right_of_rank8(BASE), orientation).turn == "b"


def test_no_marker_leaves_turn_empty():
    assert recognize(BASE, "white").turn is None  # ● 없음 ≠ 백 차례 (사용자 결정 전)


@pytest.mark.parametrize("gap", [0.12, 0.18, 0.4])
@pytest.mark.parametrize("d", [0.35, 0.45, 0.6])
def test_size_and_gap_range(gap, d):
    assert recognize(right_of_rank8(BASE, gap=gap, d=d * CELL), "white").turn == "b"


@pytest.mark.parametrize("name, draw", [
    ("1랭크 옆", lambda im: right_of_rank8(im, row=7)),
    ("4랭크 옆", lambda im: right_of_rank8(im, row=4)),
    ("판 왼쪽", lambda im: dot(im, LEFT - 0.18 * CELL - 0.225 * CELL, TOP + 0.5 * CELL)),
    ("판 위쪽", lambda im: dot(im, LEFT + 7.5 * CELL, TOP - 0.4 * CELL)),
    ("멀리 오른쪽(1.5칸)", lambda im: right_of_rank8(im, gap=1.5)),
    ("판 안 빈 칸", lambda im: dot(im, LEFT + 6.5 * CELL, TOP + 3.5 * CELL)),
    ("너무 작음(0.2칸)", lambda im: right_of_rank8(im, d=0.2 * CELL)),
    ("너무 큼(0.9칸)", lambda im: right_of_rank8(im, d=0.9 * CELL)),
])
def test_marks_elsewhere_are_ignored(name, draw):
    assert recognize(draw(BASE), "white").turn is None, name


def test_hollow_circle_is_not_the_marker():
    x, y = LEFT + 8 * CELL + 0.18 * CELL + 5.4, TOP + 0.5 * CELL
    img = BASE.copy()
    cv2.circle(img, (round(x), round(y)), 5, (30, 30, 30), 2)
    assert recognize(img, "white").turn is None


@pytest.mark.parametrize("text", ["8", "0", "a", "1"])
def test_rank_digit_next_to_rank8_is_not_the_marker(text):
    """빗금 책(B형)은 ●와 같은 자리에 랭크 숫자가 있다."""
    img = BASE.copy()
    cv2.putText(img, text, (LEFT + 8 * CELL + 4, TOP + 17), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (0, 0, 0), 1, cv2.LINE_AA)
    assert recognize(img, "white").turn is None


def test_filled_square_is_not_the_marker():
    img = BASE.copy()
    x0, y0 = LEFT + 8 * CELL + 4, TOP + 7
    img[y0:y0 + 11, x0:x0 + 11] = 30
    assert recognize(img, "white").turn is None


def test_dot_touching_the_frame_is_not_read():
    """판 테두리에 붙은 점은 테두리와 한 덩어리가 되어 모양을 알 수 없다 → 읽지 않음 (놓쳐도 안전한 쪽)."""
    assert recognize(right_of_rank8(BASE, gap=0.0), "white").turn is None


def test_two_dots_are_ambiguous():
    img = right_of_rank8(right_of_rank8(BASE), row=0.0, gap=0.9, d=0.4 * CELL)
    assert recognize(img, "white").turn is None


def test_flipped_board_is_not_filled():
    """흑이 아래인 판이면 위쪽 옆은 백 진영 → 같은 ●의 뜻이 확인되지 않음 → 채우지 않는다."""
    assert recognize(right_of_rank8(BASE), "black").turn is None


def test_each_board_on_a_page_separately():
    boards = [right_of_rank8(with_margin(synth_board(f), right=0)) if i == 1 else synth_board(f)
              for i, f in enumerate(FENS)]
    page = np.full((boards[0].shape[0] + 40, sum(b.shape[1] for b in boards) + 80, 3), 255, np.uint8)
    x = 20
    for b in boards:
        page[20:20 + b.shape[0], x:x + b.shape[1]] = b
        x += b.shape[1] + 20
    rs = recognize_all(page, "white")
    assert [r.placement for r in rs] == FENS
    assert [r.turn for r in rs] == [None, "b", None]


def test_book_fixture_for_e2e():
    """e2e(frontend/e2e/recognize_flow.cjs)가 올리는 합성 책 페이지 (tools/make_book_turn_fixture.py로 만듦)."""
    rs = recognize_all(cv2.imread(str(FIX / "book_synth_turn.png")))
    assert [r.placement for r in rs] == FENS
    assert [r.turn for r in rs] == [None, "b", None]


@pytest.mark.parametrize("fx", [0.5, 1.5])
def test_scaled_page(fx):
    img = cv2.resize(right_of_rank8(BASE), None, fx=fx, fy=fx,
                     interpolation=cv2.INTER_AREA if fx < 1 else cv2.INTER_CUBIC)
    assert recognize(img, "white").turn == "b"


def test_screen_capture_is_never_filled():
    """사이트 화면 캡쳐(책 경로가 아님)는 ● 모양이 판 옆에 있어도 찾지 않는다 (화면의 다른 표시 오인 방지)."""
    img = cv2.imread(str(FIX / "ui_page_black.png"))
    r0 = recognize(img)
    x, y, s = r0.board
    c = s / 8
    img = dot(img, x + s + 0.18 * c + 0.225 * c, y + 0.5 * c, 0.45 * c)
    r = recognize(img)
    assert r.placement == r0.placement and r.turn is None


def test_find_marker_reports_position():
    m = turn.find_marker(right_of_rank8(BASE), (LEFT, TOP, 8 * CELL))
    assert m is not None
    assert abs(m["x"] - (LEFT + 8 * CELL + 0.18 * CELL + 0.225 * CELL)) < 1.5
    assert abs(m["y"] - (TOP + 0.5 * CELL)) < 1.5
