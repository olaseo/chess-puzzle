"""책 판 옆 ● → 차례 (app/turn.py): ● = 흑 "b", 확실히 없음 = 백 "w", 애매 = None. 책 이미지는 저장소에 없으므로 합성 책 판(test_book.synth_board) 옆에 표시를 그린다.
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


def test_no_marker_is_white_to_move():
    assert recognize(BASE, "white").turn == "w"  # ● 없음 = 백 차례 (사용자 결정 2026-12-08)


@pytest.mark.parametrize("gap", [0.12, 0.18, 0.4])
@pytest.mark.parametrize("d", [0.35, 0.45, 0.6])
def test_size_and_gap_range(gap, d):
    assert recognize(right_of_rank8(BASE, gap=gap, d=d * CELL), "white").turn == "b"


# ●를 놓치면 이제 백(틀린 차례)이 된다 → ●일 수도 있는 것이 보이면 백으로 단정하지 않고 비운다 (None)
@pytest.mark.parametrize("name, draw", [
    ("1랭크 옆 원", lambda im: right_of_rank8(im, row=7)),
    ("4랭크 옆 원", lambda im: right_of_rank8(im, row=4)),
    ("판 왼쪽 원", lambda im: dot(im, LEFT - 0.18 * CELL - 0.225 * CELL, TOP + 0.5 * CELL)),
    ("판 위쪽 원", lambda im: dot(im, LEFT + 7.5 * CELL, TOP - 0.4 * CELL)),
    ("떨어진 원(0.8칸)", lambda im: right_of_rank8(im, gap=0.8)),
    ("떨어진 원(1.5칸)", lambda im: right_of_rank8(im, gap=1.5)),
    ("작은 원(0.2칸)", lambda im: right_of_rank8(im, d=0.2 * CELL)),
    ("큰 원(0.9칸)", lambda im: right_of_rank8(im, d=0.9 * CELL)),
    ("원 둘", lambda im: right_of_rank8(right_of_rank8(im), gap=0.9, d=0.4 * CELL)),
    ("테두리에 붙은 원", lambda im: right_of_rank8(im, gap=0.0)),
    ("테두리에 거의 붙은 원", lambda im: right_of_rank8(im, gap=0.05)),
])
def test_possible_marker_elsewhere_leaves_turn_empty(name, draw):
    assert recognize(draw(BASE), "white").turn is None, name


def test_filled_square_is_ambiguous():
    """●와 3가지 이상 닮은 덩어리(꽉 찬 사각형: 가로세로·구멍·진하기)는 찌그러진 ●일 수 있어 비운다."""
    img = BASE.copy()
    x0, y0 = LEFT + 8 * CELL + 4, TOP + 7
    img[y0:y0 + 11, x0:x0 + 11] = 30
    assert recognize(img, "white").turn is None


@pytest.mark.parametrize("text", ["8", "0", "a", "1"])
def test_rank_digit_next_to_rank8_is_white(text):
    """빗금 책(B형)은 ●와 같은 자리에 랭크 숫자가 있다 — ●가 아니므로 ● 없음 = 백."""
    img = BASE.copy()
    cv2.putText(img, text, (LEFT + 8 * CELL + 4, TOP + 17), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (0, 0, 0), 1, cv2.LINE_AA)
    assert recognize(img, "white").turn == "w"


def test_hollow_circle_is_white():
    """○는 ●가 아님 (속이 빔) → ● 없음 = 백. ○를 백 차례 표시로 쓰는 책과도 맞음."""
    x, y = LEFT + 8 * CELL + 0.18 * CELL + 5.4, TOP + 0.5 * CELL
    img = BASE.copy()
    cv2.circle(img, (round(x), round(y)), 5, (30, 30, 30), 2)
    assert recognize(img, "white").turn == "w"


def test_dot_inside_the_board_does_not_matter():
    assert recognize(dot(BASE, LEFT + 6.5 * CELL, TOP + 3.5 * CELL), "white").turn == "w"


@pytest.mark.parametrize("name, crop", [
    ("판 오른쪽 바로 옆에서 자름", lambda im: im[:, :LEFT + 8 * CELL + 3]),
    ("판 바로 위에서 자름(● 자리 위쪽이 안 보임)", lambda im: im[TOP - 3:, :]),
])
def test_unseen_marker_area_leaves_turn_empty(name, crop):
    """●가 있을 자리가 이미지 밖이면 "● 없음"을 확인할 수 없다."""
    assert recognize(crop(BASE), "white").turn is None, name


def test_small_cells_leave_white_unconfirmed():
    """칸 10px(● 약 4.5px)이면 ●가 없다고 믿을 수 없다 → 비움. ●가 보이면 흑은 읽는다(0.5배 테스트)."""
    small = cv2.resize(BASE, None, fx=10 / CELL, fy=10 / CELL, interpolation=cv2.INTER_AREA)
    assert recognize(small, "white").turn is None


def test_flipped_board_is_not_filled():
    """흑이 아래인 판이면 위쪽 옆은 백 진영 → 같은 ●의 뜻이 확인되지 않음 → 채우지 않는다 (●가 있든 없든)."""
    assert recognize(right_of_rank8(BASE), "black").turn is None
    assert recognize(BASE, "black").turn is None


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
    assert [r.turn for r in rs] == ["w", "b", "w"]


def test_book_fixture_for_e2e():
    """e2e(frontend/e2e/recognize_flow.cjs)가 올리는 합성 책 페이지 (tools/make_book_turn_fixture.py로 만듦)."""
    rs = recognize_all(cv2.imread(str(FIX / "book_synth_turn.png")))
    assert [r.placement for r in rs] == FENS
    assert [r.turn for r in rs] == ["w", "b", "w"]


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


def test_read_turn_reasons():
    b = (LEFT, TOP, 8 * CELL)
    assert turn.read_turn(right_of_rank8(BASE), b) == ("b", "●")
    assert turn.read_turn(BASE, b) == ("w", "● 없음")
    assert turn.read_turn(right_of_rank8(BASE, gap=0.0), b)[0] is None
