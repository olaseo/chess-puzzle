import json
from pathlib import Path

import cv2
import numpy as np
from fastapi.testclient import TestClient

from app.main import app

FIX = Path(__file__).parent / "fixtures"
client = TestClient(app)


def post(path, name, **form):
    return client.post("/recognize", files={"image": (name, Path(path).read_bytes())}, data=form)


def test_recognize_ok():
    r = post(FIX / "ui_page_black.png", "x.png")
    assert r.status_code == 200
    body = r.json()
    assert body["image"] == {"width": 1280, "height": 860}
    assert len(body["boards"]) == 1  # 판이 하나여도 배열
    b = body["boards"][0]
    assert b["placement"] == "r1b2rk1/pp1nqppp/2p1p3/3pP3/1bPP4/2NB1N2/PP1Q1PPP/R3K2R"
    assert b["flipped"] is True
    assert b["board"] == {"x": 104, "y": 104, "size": 560}
    assert b["uncertain"] == [] and b["warnings"] == [] and b["notices"] == []
    assert b["turn"] is None  # 화면 캡쳐는 차례를 읽지 않음 (책 판 옆 ●만 — app/turn.py)
    assert "fen" not in b  # 캐슬링·앙파상은 사용자 입력 (CLAUDE.md)


def test_multiple_boards_in_reading_order():
    # 픽스처 두 장을 나란히 붙인 페이지 → 판 2개, 왼쪽부터 (저장소 밖 이미지는 쓰지 않음)
    expected = json.loads((FIX / "expected.json").read_text())
    names = ["gen_020_green_640_s0.75_black.png", "gen_092_black-and-white_200_black.png"]
    imgs = [cv2.imread(str(FIX / n)) for n in names]
    h = max(i.shape[0] for i in imgs) + 40
    page = np.full((h, sum(i.shape[1] for i in imgs) + 120, 3), 255, np.uint8)
    x = 40
    for i in imgs:
        page[20:20 + i.shape[0], x:x + i.shape[1]] = i
        x += i.shape[1] + 40
    ok, png = cv2.imencode(".png", page)
    r = client.post("/recognize", files={"image": ("page.png", png.tobytes())})
    assert r.status_code == 200
    boards = r.json()["boards"]
    assert [b["placement"] for b in boards] == [expected[n]["placement"] for n in names]
    assert boards[0]["board"]["x"] < boards[1]["board"]["x"]


def test_book_marker_turn_in_response():
    from tests.test_turn import BASE, right_of_rank8
    for img, expected in ((right_of_rank8(BASE), "b"), (BASE, "w")):
        ok, png = cv2.imencode(".png", img)
        r = client.post("/recognize", files={"image": ("book.png", png.tobytes())}, data={"orientation": "white"})
        assert r.status_code == 200
        assert r.json()["boards"][0]["turn"] == expected


def test_orientation_form_field():
    r = post(FIX / "ui_page_black.png", "x.png", orientation="white")
    assert r.status_code == 200 and r.json()["boards"][0]["flipped"] is False


def test_jpeg_upload():
    r = post(FIX / "gen_062_blue_517_embed_jpg85_black.jpg", "x.jpg")
    assert r.status_code == 200 and r.json()["boards"][0]["flipped"] is True


def test_errors():
    r = client.post("/recognize", files={"image": ("x.txt", b"not an image")})
    assert r.status_code == 400 and r.json()["error"] == "INVALID_IMAGE"
    r = post(FIX / "partial_board.png", "x.png")
    assert r.status_code == 422 and r.json()["error"] == "BOARD_NOT_FOUND"
    r = post(FIX / "ui_page_black.png", "x.png", orientation="up")
    assert r.status_code == 400 and r.json()["error"] == "BAD_REQUEST"
    r = client.post("/recognize", files={"image": ("big.png", b"0" * (10 * 1024 * 1024 + 1))})
    assert r.status_code == 413 and r.json()["error"] == "IMAGE_TOO_LARGE"
    r = client.post("/recognize")  # image 필드 없음 → 백엔드와 같은 오류 형식
    assert r.status_code == 400 and r.json()["error"] == "BAD_REQUEST"


def test_health():
    assert client.get("/health").json() == {"status": "ok"}
