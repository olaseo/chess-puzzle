from pathlib import Path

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
    assert body["placement"] == "r1b2rk1/pp1nqppp/2p1p3/3pP3/1bPP4/2NB1N2/PP1Q1PPP/R3K2R"
    assert body["flipped"] is True
    assert body["board"] == {"x": 104, "y": 104, "size": 560}
    assert body["uncertain"] == [] and body["warnings"] == []
    assert "turn" not in body and "fen" not in body  # 차례·캐슬링은 사용자 입력 (CLAUDE.md)


def test_orientation_form_field():
    r = post(FIX / "ui_page_black.png", "x.png", orientation="white")
    assert r.status_code == 200 and r.json()["flipped"] is False


def test_jpeg_upload():
    r = post(FIX / "gen_062_blue_517_embed_jpg85_black.jpg", "x.jpg")
    assert r.status_code == 200 and r.json()["flipped"] is True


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
