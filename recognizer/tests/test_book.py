"""책 다이어그램 경로(app/book.py) 테스트. 책 이미지는 저작권 때문에 저장소에 없으므로 책 모양을 흉내 낸 합성 판을 쓴다:
회색조, 빗금 친 어두운 칸, 굵은 테두리 선, 칸보다 작고 아래로 치우친 기물, 옅은 잉크(검정이 회색으로 인쇄)."""
import cv2
import numpy as np
import pytest

from app import book
from app.recognize import _RGBA, _beyond_refine, _cell_pitch, _reading_order, _same_size_candidates, recognize, recognize_all

FENS = ["r1bqkb1r/pp3ppp/2n1pn2/3p4/2PP4/2N2N2/PP3PPP/R1BQKB1R",
        "6k1/5ppp/8/8/8/8/5PPP/3R2K1",
        "2r3k1/p1qn1p1p/1pp1p1p1/8/1P6/P4NPb/1B1Q1P1P/5RK1"]


def synth_board(fen: str, cell: int = 24, scale: float = 0.72, ink: float = 70.0, hatch: bool = True) -> np.ndarray:
    size = 8 * cell
    img = np.full((size + 40, size + 40), 255.0)
    yy, xx = np.mgrid[0:cell, 0:cell]
    dark = np.where((xx + yy) % 4 == 0, 120.0, 245.0) if hatch else np.full((cell, cell), 200.0)
    rows = [r.replace("1", ".").replace("2", "..").replace("3", "...").replace("4", "....")
            .replace("5", ".....").replace("6", "......").replace("7", ".......").replace("8", "........")
            for r in fen.split("/")]
    for r in range(8):
        for c in range(8):
            y0, x0 = 20 + r * cell, 20 + c * cell
            sq = dark.copy() if (r + c) % 2 else np.full((cell, cell), 255.0)
            p = rows[r][c]
            if p != ".":
                rgba = _RGBA[p]
                s = round(cell * scale)
                g = cv2.resize(rgba[..., :3].mean(2), (s, s), interpolation=cv2.INTER_AREA)
                a = cv2.resize(rgba[..., 3] / 255.0, (s, s), interpolation=cv2.INTER_AREA)
                g = ink + g * (255 - ink) / 255  # 옅은 잉크
                oy, ox = cell - s - 1, (cell - s) // 2  # 아래로 치우침
                region = sq[oy:oy + s, ox:ox + s]
                sq[oy:oy + s, ox:ox + s] = g * a + region * (1 - a)
            img[y0:y0 + cell, x0:x0 + cell] = sq
    cv2.rectangle(img, (19, 19), (20 + size, 20 + size), 0, 2)  # 테두리 선 (칸 안쪽으로 1px)
    return cv2.cvtColor(img.astype(np.uint8), cv2.COLOR_GRAY2BGR)


@pytest.mark.parametrize("fen", FENS)
@pytest.mark.parametrize("hatch", [True, False])
def test_book_style_board(fen, hatch):
    r = recognize(synth_board(fen, hatch=hatch), "white")
    assert r.placement == fen


def test_small_book_board_notice():
    """작은 책 판(칸 < SMALL_BOOK_CELL px)이면 풀이를 막지 않는 안내(notices), 보통 크기·화면 캡쳐는 없음 (DECISIONS "작은 책 판 안내")"""
    big = recognize(synth_board(FENS[1], cell=24), "white")
    assert big.book and big.notices == [] and big.warnings == []
    small = recognize(synth_board(FENS[1], cell=12), "white")
    assert small.book and len(small.notices) == 1 and "칸 약 12px" in small.notices[0]
    assert small.warnings == [] or small.placement != FENS[1]  # 안내는 warnings(풀이 막음)에 넣지 않음


def test_notices_only_for_book_path():
    from app.recognize import SMALL_BOOK_CELL, _notices
    assert _notices(True, 8 * (SMALL_BOOK_CELL - 0.5))
    assert _notices(True, 8 * SMALL_BOOK_CELL) == []
    assert _notices(False, 8 * 8) == []  # 화면 캡쳐 경로는 안내 대상 아님 (이번 측정은 책 판만)


def test_book_page_with_several_boards():
    boards = [synth_board(f) for f in FENS]
    page = np.full((boards[0].shape[0] + 40, sum(b.shape[1] for b in boards) + 80, 3), 255, np.uint8)
    x = 20
    for b in boards:
        page[20:20 + b.shape[0], x:x + b.shape[1]] = b
        x += b.shape[1] + 20
    assert [r.placement for r in recognize_all(page, "white")] == FENS


def _cell(p, errs=None, dark=0.5):
    return (p, False, {"errs": errs or {}, "dark": dark})


def test_fix_kings_two_white_kings_darker_becomes_black():
    grid = [[_cell("") for _ in range(8)] for _ in range(8)]
    grid[0][4] = _cell("K", dark=0.45)  # 흑 킹이 옅게 인쇄돼 흰 킹으로 읽힘 — 그래도 흰 킹보다는 어두움
    grid[7][4] = _cell("K", dark=0.10)
    book._fix_kings(grid)
    assert grid[0][4][0] == "k" and grid[0][4][1] is True and grid[7][4][0] == "K"


def test_fix_kings_missing_king_taken_from_same_colour():
    errs = lambda **e: {**{p: 9.0 for p in "KQRBNPkqrbnp"}, **e}  # noqa: E731
    grid = [[_cell("") for _ in range(8)] for _ in range(8)]
    grid[7][4] = _cell("K", errs(K=1.0))
    grid[0][7] = _cell("n", errs(n=1.0, k=1.2))  # 판 모서리 흑 킹이 나이트로 읽힘
    grid[1][0] = _cell("p", errs(p=1.0, k=2.5))
    book._fix_kings(grid)
    assert grid[0][7][0] == "k" and grid[1][0][0] == "p"


def test_reading_order_keeps_a_row_together():
    """1.2배 확대 책 페이지의 마지막 줄 (y 826·827·828): y를 판 크기 절반 단위로 반올림하면 줄이 갈라져
    (288, 524, 51) 순서가 됐다. 같은 줄은 왼쪽→오른쪽이어야 한다."""
    boards = [(50, 72, 176), (289, 72, 175), (524, 70, 176),
              (288, 826, 175), (524, 827, 174), (51, 828, 174)]
    assert [b[0] for b in _reading_order(boards)] == [50, 289, 524, 51, 288, 524]


def test_same_size_candidates_from_oversized_square():
    """판 윤곽 후보가 좌표 글자·테두리까지 포함해 판보다 크면(212 vs 약 190) 찾은 판들의 크기로
    네 모서리에 붙은 정사각형을 다시 만든다. 이미 찾은 판과 겹치는 후보·크기가 너무 다른 후보는 쓰지 않는다."""
    found = [(56, 78, 189), (313, 78, 190), (568, 77, 190)]
    pool = [(571, 900, 212), (60, 80, 230), (400, 400, 100)]
    cands = _same_size_candidates(pool, found, lambda pos: (True, 1.0, 0.0))
    corners = {(round(x), round(y), round(s)) for _, (x, y, s) in cands}
    assert corners == {(571, 900, 190), (593, 900, 190), (571, 922, 190), (593, 922, 190)}  # 크기 = 중앙값 190


def test_cell_pitch_from_neighbour_spacing():
    """칸 크기를 칸 후보(경계 안쪽 구멍) 크기 + 3 말고 이웃 칸 간격으로도 잰다. 책 점무늬 칸은 구멍이 칸과 거의 같아
    (2배 확대 064901: 구멍 48.5, 칸 49) +3이면 8칸에 24px 커지고 경계선 맞추기로 못 돌아와 판 하나를 놓쳤다."""
    # 체크무늬 밝은 칸만 구멍으로 잡힌 경우 (이웃은 대각선): 칸 49px, 구멍 48px
    cells = [(c * 49 + 1, r * 49 + 1, 48.0) for r in range(8) for c in range(8) if (r + c) % 2 == 0]
    assert _cell_pitch(cells) == 49.0
    # 가로 이웃 (두 칸 모두 구멍): 칸 30px
    cells = [(c * 30 + 2, r * 30 + 2, 27.0) for r in range(3) for c in range(4)]
    assert _cell_pitch(cells) == 30.0
    # 이웃이 없으면(흩어진 후보) 재지 않음 (구멍 + 3 후보만 쓴다)
    assert _cell_pitch([(0, 0, 20.0), (200, 0, 20.0), (0, 300, 20.0)]) is None


def test_small_boards_on_a_page_are_found():
    """축소한 책 페이지(칸 9~10px, 판 약 75px): 윤곽선 판 후보의 최소 변이 96px이면 후보가 없어 판을 놓쳤다
    (0.5배 12판 페이지 4/12). 64px(체크무늬 점수가 재는 최소 크기)까지 후보로 쓴다."""
    from app.recognize import find_boards
    boards = [synth_board(f, cell=24) for f in FENS]
    page = np.full((boards[0].shape[0] + 40, sum(b.shape[1] for b in boards) + 80, 3), 255, np.uint8)
    x = 20
    for b in boards:
        page[20:20 + b.shape[0], x:x + b.shape[1]] = b
        x += b.shape[1] + 20
    small = cv2.resize(page, None, fx=0.4, fy=0.4, interpolation=cv2.INTER_AREA)  # 판 약 77px
    found = find_boards(small)
    assert len(found) == 3
    assert all(74 <= s <= 80 for _, _, s in found)


def test_pitch_candidates_only_when_refine_cannot_reach():
    """간격 칸 크기 후보는 +3 후보와의 판 크기 차가 경계선 맞추기 한 번의 범위를 넘을 때만 만든다 (화면 캡쳐 속도).
    2배 확대 064901: 구멍 48.5 → +3 = 51.5, 간격 49 → 판 412 vs 392 (차 20 > 16) → 만든다.
    화면 캡쳐 칸 50px: 간격이 2px 작음 → 차 16 ≤ 16 → 만들지 않는다. 작은 칸(25px)은 차 16 > 8 → 만든다."""
    assert _beyond_refine(49.0, 51.5)
    assert not _beyond_refine(48.0, 50.0)
    assert _beyond_refine(23.0, 25.0)
