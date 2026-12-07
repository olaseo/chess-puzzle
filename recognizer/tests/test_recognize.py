"""인식 테스트. 픽스처 = 실제 퍼즐 포지션(Lichess, CC0)을 cm-chessboard로 렌더한 화면 캡쳐
(판 색·크기·방향·테두리·JPEG·축소·큰 화면 안 배치 변형) + 우리 웹 UI 페이지 캡쳐. 만드는 법은 tests/fixtures/README.md."""
import json
from pathlib import Path

import cv2
import numpy as np
import pytest

from app.recognize import BoardNotFound, recognize, _looks_flipped, _warnings

FIX = Path(__file__).parent / "fixtures"
EXPECTED = json.loads((FIX / "expected.json").read_text())


@pytest.mark.parametrize("name", sorted(EXPECTED))
def test_recognizes_fixture(name):
    exp = EXPECTED[name]
    r = recognize(cv2.imread(str(FIX / name)))
    assert r.placement == exp["placement"]
    assert r.flipped == (exp["orientation"] == "black")
    assert r.warnings == []  # uncertain은 작은 판(칸 20px 안팎)에서 몇 칸 나올 수 있음 — 배치가 맞으면 됨


@pytest.mark.parametrize("name", sorted(EXPECTED))
def test_given_orientation_overrides_auto(name):
    """사용자가 반대 방향을 지정하면 그대로 따른다 (배치가 180도 돌아감)."""
    exp = EXPECTED[name]
    other = "white" if exp["orientation"] == "black" else "black"
    r = recognize(cv2.imread(str(FIX / name)), other)
    assert r.flipped == (other == "black")
    assert r.placement == rotate(exp["placement"])


def test_partial_board_is_not_found():
    """스크롤돼 판이 한 줄만 보이는 캡쳐 → 판 없음 (반쪽 판을 억지로 읽지 않음)."""
    with pytest.raises(BoardNotFound):
        recognize(cv2.imread(str(FIX / "partial_board.png")))


def test_no_board():
    img = np.full((400, 600, 3), 240, np.uint8)
    cv2.rectangle(img, (50, 50), (300, 300), (30, 120, 200), -1)  # 정사각형이지만 체크무늬 아님
    cv2.putText(img, "hello", (320, 200), cv2.FONT_HERSHEY_SIMPLEX, 1, (0, 0, 0), 2)
    with pytest.raises(BoardNotFound):
        recognize(img)


def test_bad_orientation_value():
    with pytest.raises(ValueError):
        recognize(cv2.imread(str(FIX / "ui_page_mobile.png")), "up")


# ---------- 방향 추정 규칙 ----------

def screen(rows):  # 화면 배치(행 0 = 위)를 문자열 8개로
    return [[c if c != "." else "" for c in r] for r in rows]


def test_pawn_on_back_rank_decides_orientation():
    # 흰 폰이 맨 위 줄 → 흑 시점일 수밖에 없음 (다른 기물 분포가 반대를 가리켜도)
    s = screen(["P.......", "........", "........", "........", "........", "........", "kq......", "K......."])
    assert _looks_flipped(s) is True


def test_pawns_mean_row():
    s = screen(["........", ".p......", "........", "........", "....K...", "........", ".....P..", "k......."])
    assert _looks_flipped(s) is False  # 흰 폰이 아래쪽 → 흰 쪽 아래


def test_no_evidence_defaults_to_white_bottom():
    assert _looks_flipped(screen(["........"] * 8)) is False


def test_warnings():
    assert _warnings("8/8/8/8/8/8/8/8") == ["흰 킹이 0개입니다", "검은 킹이 0개입니다"]
    assert _warnings("P3k3/8/8/8/8/8/8/4K3") == ["1·8랭크에 폰이 있습니다"]


def rotate(placement):
    rows = ["".join(c if not c.isdigit() else "." * int(c) for c in r) for r in placement.split("/")]
    rows = [r[::-1] for r in rows[::-1]]
    out = []
    for r in rows:
        s, n = "", 0
        for c in r:
            if c == ".":
                n += 1
            else:
                s += (str(n) if n else "") + c; n = 0
        out.append(s + (str(n) if n else ""))
    return "/".join(out)
