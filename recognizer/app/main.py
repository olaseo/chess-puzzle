"""인식 서버: POST /recognize (화면 캡쳐·책 페이지 → 판마다 FEN 배치). 형식은 docs/API.md "인식 서버"."""
from fastapi import FastAPI, File, Form, Request, UploadFile
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from .recognize import BoardNotFound, Result, decode, recognize_all

MAX_BYTES = 10 * 1024 * 1024
MAX_PIXELS = 4096 * 4096  # 압축 폭탄 방지: 해독 뒤 크기도 제한

app = FastAPI(title="chess-puzzle recognizer")


def error(status: int, code: str, message: str) -> JSONResponse:
    return JSONResponse(status_code=status, content={"error": code, "message": message})


@app.exception_handler(RequestValidationError)
async def validation_error(_: Request, exc: RequestValidationError):
    missing = ", ".join(str(e["loc"][-1]) for e in exc.errors())
    return error(400, "BAD_REQUEST", f"요청 형식 오류 (multipart 필드 image 필요): {missing}")


@app.get("/health")
def health():
    return {"status": "ok"}


@app.post("/recognize")
async def recognize_endpoint(image: UploadFile = File(...), orientation: str = Form("auto")):
    if orientation not in ("auto", "white", "black"):
        return error(400, "BAD_REQUEST", "orientation은 auto, white, black 중 하나입니다")
    data = await image.read(MAX_BYTES + 1)
    if len(data) > MAX_BYTES:
        return error(413, "IMAGE_TOO_LARGE", "이미지는 10MB까지입니다")
    try:
        img = decode(data)
    except ValueError:
        return error(400, "INVALID_IMAGE", "PNG·JPEG·WebP 이미지를 읽을 수 없습니다")
    if img.shape[0] * img.shape[1] > MAX_PIXELS:
        return error(413, "IMAGE_TOO_LARGE", "이미지는 4096×4096 픽셀까지입니다")
    try:
        results = recognize_all(img, orientation)
    except BoardNotFound as e:
        return error(422, "BOARD_NOT_FOUND", f"이미지에서 체스판을 찾지 못했습니다: {e}")
    # 판이 하나여도 boards 배열 (형식 하나로 통일 — docs/DECISIONS.md "다중 판 응답")
    return {
        "image": {"width": int(img.shape[1]), "height": int(img.shape[0])},
        "boards": [board_json(r) for r in results],
    }


def board_json(r: Result) -> dict:
    x, y, size = r.board
    return {
        "placement": r.placement,
        "flipped": r.flipped,
        "board": {"x": x, "y": y, "size": size},
        "uncertain": r.uncertain,
        "warnings": r.warnings,
        "notices": r.notices,  # 풀이를 막지 않는 안내 (작은 책 판) — docs/API.md
        "turn": r.turn,  # "b" = 책 판 옆 ●(흑 차례)를 읽음, null = 모름 (사용자가 고름)
    }
