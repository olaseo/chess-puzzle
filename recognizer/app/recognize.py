"""화면 캡쳐 이미지 → FEN 배치(placement). 템플릿 합성 비교 방식 (docs/DECISIONS.md "인식 서버 1차").

1. 판 찾기: 윤곽선에서 정사각형 후보를 모으고, 칸 경계선의 밝기 변화(그래디언트)로 위치·크기를 다듬은 뒤
   "칸 색이 체크무늬로 번갈아 나오는 정도"가 가장 큰 후보를 판으로 고른다.
2. 칸 분류: 칸마다 테두리 픽셀의 중앙값을 배경색으로 보고, 기물 템플릿(알파 포함)을 그 배경에 합성한
   "예상 그림"과 실제 칸을 비교해 가장 가까운 것(빈 칸 포함)을 고른다. 판 색·하이라이트와 무관하게 동작.
   책·PDF 다이어그램(기물 그림이 cburnett와 안 맞고 판이 무채색)이면 칸은 app/book.py 방식으로 읽는다.
3. 방향: 흰 기물이 화면 위쪽에 몰려 있으면 뒤집힌 판(흑 시점)으로 본다. 사용자가 지정할 수도 있음.

4. 차례: 책 다이어그램 판 오른쪽 8랭크 옆 ● = 흑, 확실히 없으면 백 (app/turn.py). 애매하거나 화면 캡쳐면 비워 둔다.

알려진 한계: 템플릿에 없는 기물 디자인(예: 다른 사이트의 기본 기물)은 인식하지 못한다. 캐슬링·앙파상과
화면 캡쳐의 차례는 이미지에서 알 수 없으므로 돌려주지 않는다 (사용자 입력, CLAUDE.md).
"""
from __future__ import annotations

from dataclasses import dataclass, field
from pathlib import Path

import cv2
import numpy as np

from . import book, turn

N = 64  # 칸을 이 크기(px)로 맞춰 비교
RING = (2, 6)  # 배경색 추정에 쓰는 테두리 띠 (칸 가장자리에서 안쪽으로 px, N 기준). 맨 바깥 2px는 이웃 칸과
               # 섞인 픽셀(축소·작은 판)이라 뺀다. cburnett 기물은 칸 가장자리에서 약 10%(6.8px) 떨어져 있음
SCALES = (0.85, 0.92, 1.0)  # 사이트마다 칸 대비 기물 크기가 조금씩 다름
PIECES = "KQRBNPkqrbnp"
UNCERTAIN_MARGIN = 0.25  # (2등 오차 - 1등 오차) / 2등 오차가 이보다 작으면 "불확실"
MIN_CHECKER = 2.0  # 체크무늬 점수가 이보다 낮으면 판이 없다고 본다
MIN_CONTOUR = 64  # 윤곽선 판 후보의 최소 변(px). _checker_score가 재는 최소 크기와 같음
SEARCH_BLUR = 1.5  # 판 찾기에 함께 쓰는 흐린 이미지의 가우시안 sigma (책 다이어그램 빗금 칸용)
OUTER_LINES = False  # 경계선 맞추기에 판 바깥 테두리도 포함
BOOK_MISFIT = 20.0  # cburnett 맞춤 오차(_cburnett_misfit)가 이보다 크고
SMALL_BOOK_CELL = 14.0  # 책 판 칸이 이 크기(px) 미만이면 notices에 안내 (판 약 112px). 근거: DECISIONS "작은 책 판 안내"
BOOK_MAX_SATURATION = 12.0  # 칸 색이 무채색(채도 중앙값 이하)이면 책 다이어그램 방식(app/book.py)으로 읽는다

TEMPLATE_DIR = Path(__file__).parent / "templates"


class BoardNotFound(Exception):
    pass


@dataclass
class Result:
    placement: str
    flipped: bool
    board: tuple[int, int, int]  # x, y, size (원본 이미지 픽셀)
    uncertain: list[str] = field(default_factory=list)  # 판정이 애매한 칸 (예: "e4")
    warnings: list[str] = field(default_factory=list)
    turn: str | None = None  # 책 판: "b"(● 있음)·"w"(확실히 없음). None: 애매함·화면 캡쳐·뒤집힌 판 (app/turn.py)
    book: bool = False  # 책·PDF 다이어그램 방식(app/book.py)으로 읽었는가
    notices: list[str] = field(default_factory=list)  # 풀이를 막지 않는 안내 (작은 책 판 등). warnings와 달리 확인만 권함


# ---------- 템플릿 ----------

def _load_rgba(piece_set: str = "cburnett") -> dict[str, np.ndarray]:
    out = {}
    for p in PIECES:
        name = ("w" if p.isupper() else "b") + p.lower()
        rgba = cv2.imread(str(TEMPLATE_DIR / piece_set / f"{name}.png"), cv2.IMREAD_UNCHANGED)
        if rgba is None:
            raise FileNotFoundError(f"template {piece_set}/{name}.png")
        out[p] = rgba.astype(np.float32)
    return out


_RGBA = _load_rgba()
_TEMPLATE_CACHE: dict[int, dict[str, list[tuple[np.ndarray, np.ndarray]]]] = {}


def _templates(cell_px: int) -> dict[str, list[tuple[np.ndarray, np.ndarray]]]:
    """{기물: [(색 N×N×3, 알파 N×N×1)] (SCALES마다)}. 실제 칸 크기(cell_px)로 줄였다가 N으로 키운다 —
    작은 판 캡쳐는 칸을 N으로 키우며 흐려지므로, 템플릿도 같은 경로로 흐리게 만들어야 비교가 맞음."""
    cell_px = int(min(max(cell_px, 8), N))
    if cell_px not in _TEMPLATE_CACHE:
        out = {}
        for p, rgba in _RGBA.items():
            variants = []
            for sc in SCALES:
                size = max(1, round(cell_px * sc))
                small = cv2.resize(rgba, (size, size), interpolation=cv2.INTER_AREA)
                canvas = np.zeros((cell_px, cell_px, 4), np.float32)
                o = (cell_px - size) // 2
                canvas[o:o + size, o:o + size] = small
                # 알파를 미리 곱한 색으로 키워야 가장자리에 검은 테두리가 안 생김
                pre = np.concatenate([canvas[..., :3] * canvas[..., 3:4] / 255.0, canvas[..., 3:4]], axis=2)
                big = cv2.resize(pre, (N, N), interpolation=cv2.INTER_LINEAR) if cell_px != N else pre
                variants.append((big[..., :3], big[..., 3:4] / 255.0))
            out[p] = variants
        _TEMPLATE_CACHE[cell_px] = out
    return _TEMPLATE_CACHE[cell_px]


# ---------- 판 찾기 ----------

def _square_bg(cell: np.ndarray) -> np.ndarray:
    """칸 테두리 픽셀의 채널별 중앙값 = 배경색 (기물은 테두리에 거의 닿지 않음)."""
    a, b = RING
    inner = cell[a:N - a, a:N - a]
    w = b - a
    ring = np.concatenate([
        inner[:w].reshape(-1, 3), inner[-w:].reshape(-1, 3),
        inner[:, :w].reshape(-1, 3), inner[:, -w:].reshape(-1, 3),
    ])
    return np.median(ring, axis=0)


def _warp_board(img: np.ndarray, x: float, y: float, s: float, n: int) -> np.ndarray:
    """판 영역(소수 픽셀 위치)을 8n×8n float 이미지로."""
    k = 8 * n / s
    if k < 1:  # 줄일 때는 먼저 정수 영역을 INTER_AREA로 (계단 현상 방지), 소수 오프셋은 아래 warp로
        x0, y0 = max(0, int(np.floor(x))), max(0, int(np.floor(y)))
        x1, y1 = int(np.ceil(x + s)), int(np.ceil(y + s))
        img = cv2.resize(img[y0:y1, x0:x1], None, fx=k, fy=k, interpolation=cv2.INTER_AREA)
        x, y = (x - x0) * k, (y - y0) * k
        k = 1.0
    # 소수 픽셀 위치까지 반영해 판을 8N×8N으로 옮김 (화면 캡쳐는 칸 크기가 정수가 아닌 경우가 많음)
    m = np.float32([[k, 0, -x * k], [0, k, -y * k]])
    return cv2.warpAffine(img, m, (8 * n, 8 * n), flags=cv2.INTER_LINEAR,
                          borderMode=cv2.BORDER_REPLICATE).astype(np.float32)


def _cells(img: np.ndarray, x: float, y: float, s: float) -> list[list[np.ndarray]]:
    """판 영역을 8×8 칸으로 나눠 각 칸을 N×N float 이미지로 (행 0 = 화면 위)."""
    board = _warp_board(img, x, y, s, N)
    return [[board[r * N:(r + 1) * N, c * N:(c + 1) * N] for c in range(8)] for r in range(8)]


NS = 24  # 체크무늬 점수용 칸 크기 (판 찾기에서 수백 번 부르므로 작게)
_ring = np.zeros((NS, NS), bool)
_ring[1:NS - 1, 1:NS - 1] = True
_ring[3:NS - 3, 3:NS - 3] = False  # RING(2~6 / 64)과 같은 비율의 띠
_RING_IDX = np.nonzero(_ring)


def _checker_score(img: np.ndarray, x: float, y: float, s: float) -> float:
    """칸 배경색이 체크무늬로 번갈아 나오는 정도: 두 색 무리 사이 거리 / 무리 안 흩어짐."""
    if s < 64 or x < -1 or y < -1 or x + s > img.shape[1] + 1 or y + s > img.shape[0] + 1:  # 1px는 테두리 복제로 허용
        return 0.0
    board = _warp_board(img, x, y, s, NS).reshape(8, NS, 8, NS, 3).transpose(0, 2, 1, 3, 4)
    bgs = np.median(board[:, :, _RING_IDX[0], _RING_IDX[1]], axis=2)  # (8, 8, 3) 칸별 테두리 띠 중앙값
    parity = (np.add.outer(np.arange(8), np.arange(8)) % 2).astype(bool)
    a, b = bgs[~parity], bgs[parity]
    between = np.linalg.norm(a.mean(0) - b.mean(0))
    within = (np.linalg.norm(a - a.mean(0), axis=1).mean() + np.linalg.norm(b - b.mean(0), axis=1).mean()) / 2
    return float(between / (within + 4.0))


def _refine(gx: np.ndarray, gy: np.ndarray, x: int, y: int, s: int) -> tuple[float, float, float]:
    """칸 경계선 7+7개 위의 그래디언트 합이 최대가 되도록 (x, y, s)를 소수 픽셀 단위로 옮겨 본다.
    이웃 칸은 항상 색이 다르므로 판 안쪽 경계선은 기물과 무관하게 강한 경계가 된다.
    경계 b(다음 칸 첫 픽셀)의 Sobel 응답 중심은 b-0.5 → 보간한 프로필에서 그 위치를 읽는다."""
    H, W = gx.shape
    d = max(3, s // 25)
    px = cv2.GaussianBlur(gx[max(0, y):min(H, y + s)].mean(0)[None], (0, 0), 0.8)[0]  # 열별 세로 경계 세기
    py = cv2.GaussianBlur(gy[:, max(0, x):min(W, x + s)].mean(1)[None], (0, 0), 0.8)[0]  # 행별 가로 경계 세기
    k = np.arange(0, 9) if OUTER_LINES else np.arange(1, 8)  # 0·8 = 판 바깥 테두리 (책 다이어그램은 테두리 선이 진함)
    best = (-1.0, float(x), float(y), float(s))
    for ss in np.arange(s - d, s + d + 0.01, 0.25):
        lines = ss / 8 * k - 0.5

        def best_start(profile, c):
            starts = np.arange(c - d, c + d + 0.01, 0.25)
            pos = starts[:, None] + lines[None, :]
            sc = np.interp(pos, np.arange(len(profile)), profile, left=-1e9, right=-1e9).sum(1)
            i = int(sc.argmax())
            return float(sc[i]), float(starts[i])

        (sx, bx), (sy, by) = best_start(px, x), best_start(py, y)
        if sx + sy > best[0]:
            best = (sx + sy, bx, by, float(ss))
    return best[1], best[2], best[3]


def _lattice_candidates(img: np.ndarray, m: int) -> set[tuple[int, int, int]]:
    """칸 하나하나에서 판 후보 만들기. 판 바깥 윤곽이 주변 UI에 붙어 정사각형이 아니어도
    칸(같은 크기 정사각형 여러 개)은 보인다. 같은 크기 칸 무리마다 격자를 맞춰 8×8 후보를 낸다."""
    edges = np.zeros(img.shape[:2], np.uint8)
    for ch in cv2.split(img):  # 채널별 Canny 합: 밝기 차가 작은 판 색도 경계가 잡히게
        edges |= cv2.Canny(ch, 20, 60)
    # 체크무늬의 X자 모서리에서 Canny 경계가 끊겨 대각선 두 칸이 한 영역으로 붙는다 → 1px 팽창으로 막음
    edges = cv2.dilate(edges, np.ones((3, 3), np.uint8))
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    cells = []
    for c in contours:
        x, y, w, h = cv2.boundingRect(c)
        if 8 <= w <= m / 7 and 0.85 <= w / h <= 1.18:
            cells.append((x, y, (w + h) / 2))
    out: set[tuple[int, int, int]] = set()
    if len(cells) < 6:
        return out
    sizes = np.array([c[2] for c in cells])
    for size in np.unique(np.round(sizes)):  # 칸 크기 후보마다
        group = [c for c in cells if abs(c[2] - size) <= max(1.5, 0.06 * size)]
        if len(group) < 6:
            continue
        cs = float(np.median([g[2] for g in group])) + 3  # 팽창한 경계 안쪽 구멍이라 칸보다 약 3px 작음
        out |= _lattice_windows(group, cs)
        # 책 점무늬 칸은 구멍이 칸과 거의 같아 +3이면 크다 → 이웃 칸 간격으로 잰 칸 크기로도 맞춘다.
        # 두 판 크기 차가 경계선 맞추기 한 번의 탐색 범위(_refine의 d) 안이면 다듬기로 닿으므로 만들지 않는다
        # (화면 캡쳐는 간격이 +3보다 대개 2px 작을 뿐이라 후보만 늘고 느려짐: 사이트 렌더 평균 약 +150ms)
        pitch = _cell_pitch(group)
        if pitch is not None and _beyond_refine(pitch, cs):
            out |= _lattice_windows(group, pitch)
    return out


def _beyond_refine(cs_a: float, cs_b: float) -> bool:
    """칸 크기 a·b로 만든 판 크기 차가 _refine 한 번의 크기 탐색 범위 d = max(3, 판 크기 // 25)를 넘는가."""
    return 8 * abs(cs_a - cs_b) > max(3, round(8 * cs_b) // 25)


def _cell_pitch(group: list[tuple[int, int, float]]) -> float | None:
    """칸 크기 = 이웃 칸 위치 차(가로·세로·대각선 이웃)의 중앙값. 이웃 쌍이 4개 미만이면 None.
    구멍(팽창한 경계 안쪽)은 화면 캡쳐에서 칸보다 약 3px 작지만, 책 점무늬 칸은 칸 크기와 거의 같다
    (064901 2배 확대: 구멍 48.5 / 실제 칸 49 → +3이면 8칸에 24px 커서 경계선 맞추기(±4%) 범위 밖, 판을 놓침)."""
    h = float(np.median([g[2] for g in group]))
    p = np.array([(g[0], g[1]) for g in group], np.float32)
    d = np.abs(p[:, None, :] - p[None, :, :])
    dx, dy = d[..., 0], d[..., 1]
    near = lambda v: (v > 0.6 * h) & (v < 1.6 * h)  # noqa: E731
    steps = np.concatenate([dx[near(dx) & (dy < 0.3 * h)], dy[near(dy) & (dx < 0.3 * h)],
                            dx[near(dx) & (np.abs(dy - dx) < 0.3 * h)]])
    return float(np.median(steps)) if len(steps) >= 4 else None


def _lattice_windows(group: list[tuple[int, int, float]], cs: float) -> set[tuple[int, int, int]]:
    """같은 크기 칸 후보 무리에 칸 크기 cs의 격자를 맞춰, 가장 많은 칸을 덮는 8×8 창(들)을 판 후보로."""
    out: set[tuple[int, int, int]] = set()
    xs, ys = np.array([g[0] for g in group]) - 1.5, np.array([g[1] for g in group]) - 1.5
    # 격자 원점: 칸 위치를 칸 크기로 나눈 나머지의 대표값
    ox = float(np.median(xs % cs)); oy = float(np.median(ys % cs))
    cols = np.round((xs - ox) / cs).astype(int); rows = np.round((ys - oy) / cs).astype(int)
    # 가장 많은 칸을 덮는 8×8 창. 찾은 칸이 8줄을 다 덮지 못하면 여러 창이 동점 → 모두 후보 (체크무늬 점수가 고름)
    windows = []
    for c0 in range(cols.min() - 7, cols.max() + 1):
        for r0 in range(rows.min() - 7, rows.max() + 1):
            k = int(((cols >= c0) & (cols < c0 + 8) & (rows >= r0) & (rows < r0 + 8)).sum())
            windows.append((k, c0, r0))
    top = max(w[0] for w in windows)
    if top >= 6:
        for k, c0, r0 in windows:
            if k == top:
                out.add((round(ox + c0 * cs), round(oy + r0 * cs), round(8 * cs)))
    return out


def _shift_by_cells(img: np.ndarray, x: float, y: float, s: float) -> tuple[float, tuple[float, float, float]]:
    """체크무늬 점수가 오르는 쪽으로 판을 옮긴다 (언덕 오르기).
    - 한 칸씩(상하좌우·대각선): 경계선 간격이 같아서 다듬기 단계는 한 칸 어긋난 위치를 잘 구별하지 못한다.
    - 크기 ±1px (왼쪽 위 또는 오른쪽 아래 모서리 고정): 테두리 밖 좌표 글자까지 판으로 잡은 경우."""
    cur = _checker_score(img, x, y, s)
    for _ in range(24):
        c = s / 8
        moves = [(x + dx * c, y + dy * c, s) for dx in (-1, 0, 1) for dy in (-1, 0, 1) if dx or dy]
        moves += [(x, y, s + d) for d in (-1, 1)] + [(x - d, y - d, s + d) for d in (-1, 1)]
        sc, pos = max((_checker_score(img, *m), m) for m in moves)
        if sc <= cur:
            break
        cur, (x, y, s) = sc, pos
    return cur, (x, y, s)


def find_board(img: np.ndarray) -> tuple[float, float, float]:
    """판 하나 (가장 점수 높은 판)."""
    return find_boards(img, limit=1)[0]


def find_boards(img: np.ndarray, limit: int = 16) -> list[tuple[float, float, float]]:
    """이미지 안의 판을 모두 찾는다 (책·PDF 페이지는 판이 여러 개).
    - 후보는 원본과 살짝 흐린 이미지 양쪽에서 모은다. 책 다이어그램의 빗금·점무늬 칸은 무늬 선마다
      경계가 생겨 경계선 맞추기가 흘러가는데, 흐리면 고른 회색이 된다. 화면 캡쳐는 원본이 더 날카롭다.
    - 점수는 원본 기준 (두 이미지의 점수는 기준이 달라 섞어 비교하면 안 됨). 원본에서 너무 낮을 때만 흐린 쪽.
    - 점수 높은 후보부터 한 칸씩 옮겨 보며 확정하고, 이미 확정한 판과 겹치는 후보는 버린다.
    순서는 위→아래, 같은 줄이면 왼쪽→오른쪽 (책의 문제 번호 순)."""
    blurred = cv2.GaussianBlur(img, (0, 0), SEARCH_BLUR)
    pool: list[tuple[float, float, float]] = []
    for work in (img, blurred):
        pool += _refined_candidates(work)
    if not pool:
        raise BoardNotFound("정사각형 판 후보가 없습니다")

    def score(pos):  # (원본 점수가 기준 이상인가, 원본 점수, 흐린 쪽 점수)
        so = _checker_score(img, *pos)
        return (so >= MIN_CHECKER, so, 0.0 if so >= MIN_CHECKER else _checker_score(blurred, *pos))

    grads = {id(w): _grads(w) for w in (img, blurred)}
    ranked = sorted(((score(p), p) for p in pool), key=lambda t: t[0], reverse=True)
    found: list[tuple[tuple, tuple[float, float, float]]] = []

    def confirm(cands: list[tuple[tuple, tuple[float, float, float]]], max_tries: int) -> None:
        tries = 0
        for sc, pos in cands:
            if len(found) >= limit or tries >= max_tries:
                break
            if any(_overlap(pos, f) > 0.3 for _, f in found):
                continue
            tries += 1
            src = img if sc[0] else blurred
            shifted = _shift_by_cells(src, *pos)[1]
            # 마무리: 경계선 기준으로 소수 픽셀 위치를 다시 맞춘다 (옮겨 보기는 1px·한 칸 단위라 거침).
            # 한 칸 가까이 흘러가거나(겹침 90% 미만) 판으로 볼 수 없게 되면(체크무늬 점수 < MIN_CHECKER) 쓰지 않음
            # (JPEG60 책 페이지: 판 왼쪽 바깥 글자 경계에 끌려 7px 밀리며 점수 4.1 → 0.3, 판을 놓침).
            # 점수가 조금 떨어지는 것은 허용: 체크무늬 점수는 판을 살짝 작게 잡아도 오르므로 위치 정확도의 기준이 아님
            gx, gy = grads[id(src)]
            polished = _refine(gx, gy, round(shifted[0]), round(shifted[1]), round(shifted[2]))
            if (_overlap(polished, shifted) >= 0.9
                    and _checker_score(src, *polished) >= min(MIN_CHECKER, _checker_score(src, *shifted))):
                shifted = polished
            if any(_overlap(shifted, f) > 0.3 for _, f in found):
                continue
            final = score(shifted)
            if not final[0] and final[2] < MIN_CHECKER:
                continue
            found.append((final, shifted))

    confirm(ranked, limit + 4)
    if not found:
        best = ranked[0][0]
        raise BoardNotFound(f"체크무늬 판을 찾지 못했습니다 (점수 {max(best[1], best[2]):.2f})")
    if limit == 1:
        return [found[0][1]]
    if len(found) >= 2:  # 책 페이지: 같은 크기 판이 여러 개 → 놓친 판을 같은 크기로 다시 찾는다
        confirm(_same_size_candidates(pool, [f for _, f in found], score), SAME_SIZE_TRIES)
    return _reading_order([f for _, f in found])


SAME_SIZE_TRIES = 8  # 같은 크기 재탐색에서 확인해 볼 후보 수


def _same_size_candidates(pool, boards, score) -> list[tuple[tuple, tuple[float, float, float]]]:
    """이미 찾은 판들의 크기(중앙값)로 남은 후보를 다시 만든다. 판 윤곽 후보가 좌표 글자·테두리·옆 글까지
    포함해 크기가 틀리면 경계선 맞추기(±4%)로는 못 돌아온다 (1.3배 확대한 12판 페이지에서 판 하나 놓침).
    후보 사각형의 네 모서리 중 하나에 판 모서리가 붙어 있다고 보고 같은 크기 정사각형 4개를 만든다."""
    S = float(np.median([b[2] for b in boards]))
    out, seen = [], []
    for x, y, s in pool:
        if not S * 0.95 <= s <= S * 1.6 or any(_overlap((x, y, s), b) > 0.3 for b in boards):
            continue
        for cx, cy in ((x, y), (x + s - S, y), (x, y + s - S), (x + s - S, y + s - S)):
            if any(abs(cx - a) + abs(cy - b) < 3 for a, b in seen):
                continue
            seen.append((cx, cy))
            pos = (cx, cy, S)
            out.append((score(pos), pos))
    return sorted(out, key=lambda t: t[0], reverse=True)


def _reading_order(boards: list[tuple[float, float, float]]) -> list[tuple[float, float, float]]:
    """위→아래, 같은 줄이면 왼쪽→오른쪽 (책의 문제 번호 순). 같은 줄 = 그 줄 첫 판과 높이 차가 판 크기 절반 이내.
    (y를 판 크기 절반 단위로 반올림해 묶으면 경계에 걸린 줄이 둘로 갈라진다: 1.2배 확대 페이지의 y 826·827·828)"""
    half = float(np.median([b[2] for b in boards])) / 2
    rows: list[list[tuple[float, float, float]]] = []
    for b in sorted(boards, key=lambda b: b[1]):
        if rows and b[1] - rows[-1][0][1] <= half:
            rows[-1].append(b)
        else:
            rows.append([b])
    return [b for row in rows for b in sorted(row, key=lambda b: b[0])]


def _overlap(a: tuple[float, float, float], b: tuple[float, float, float]) -> float:
    """두 판 영역이 겹치는 넓이 / 작은 판 넓이."""
    w = min(a[0] + a[2], b[0] + b[2]) - max(a[0], b[0])
    h = min(a[1] + a[2], b[1] + b[2]) - max(a[1], b[1])
    return max(0.0, w) * max(0.0, h) / min(a[2], b[2]) ** 2


def _grads(img: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """채널별 그래디언트 합: 초록 판처럼 두 칸 색의 밝기가 비슷해도 색 차이로 경계가 보이게."""
    f = img.astype(np.float32)
    return (np.abs(cv2.Sobel(f, cv2.CV_32F, 1, 0, ksize=3)).sum(2),
            np.abs(cv2.Sobel(f, cv2.CV_32F, 0, 1, ksize=3)).sum(2))


def _refined_candidates(img: np.ndarray, max_cands: int = 80) -> list[tuple[float, float, float]]:
    """정사각형 후보를 모아 경계선에 맞춰 다듬은 위치 목록."""
    H, W = img.shape[:2]
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    gx, gy = _grads(img)

    cands: set[tuple[int, int, int]] = set()
    m = min(H, W)
    if max(H, W) <= m * 1.15:  # 이미지 자체가 거의 정사각형 → 판만 잘라 온 캡쳐일 가능성
        cands.add(((W - m) // 2, (H - m) // 2, m))
    edges = cv2.dilate(cv2.Canny(gray, 30, 90), np.ones((3, 3), np.uint8))
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    for c in contours:
        x, y, w, h = cv2.boundingRect(c)
        if min(w, h) < MIN_CONTOUR or not 0.85 <= w / h <= 1.18:
            continue
        cands.add((x, y, min(w, h)))
        cands.add((x + w - min(w, h), y + h - min(w, h), min(w, h)))
    cands |= _lattice_candidates(img, m)
    # 큰 후보부터, 비슷한 후보는 하나만 (속도)
    picked: list[tuple[int, int, int]] = []
    for c in sorted(cands, key=lambda t: -t[2]):
        if all(abs(c[0] - p[0]) + abs(c[1] - p[1]) + abs(c[2] - p[2]) > 6 for p in picked):
            picked.append(c)
        if len(picked) >= max_cands:
            break

    refined = []
    for x, y, s in picked:
        # 탐색 범위 끝에 걸리면 그 자리에서 다시 (윤곽선이 테두리까지 포함한 경우). 단, 경계선 점수는
        # 한 칸 옮겨도 7줄 중 6줄이 맞아 거의 같으므로 반복하다 한 칸 옆으로 흘러갈 수 있다 →
        # 매 단계 체크무늬 점수를 재서 가장 좋은 단계를 쓰고, 나중에 한 칸씩 옮겨 본다(find_boards).
        rx, ry, rs = float(x), float(y), float(s)
        here = (-1.0, (rx, ry, rs))
        for _ in range(4):
            nx, ny, ns = _refine(gx, gy, round(rx), round(ry), round(rs))
            done = abs(nx - rx) + abs(ny - ry) + abs(ns - rs) < 1
            rx, ry, rs = nx, ny, ns
            here = max(here, (_checker_score(img, rx, ry, rs), (rx, ry, rs)))
            if done:
                break
        refined.append(here[1])
    return refined


# ---------- 칸 분류 ----------

def classify(cell: np.ndarray, cell_px: int = N) -> tuple[str, float]:
    """칸 하나 → ('' 빈 칸 또는 기물 문자, 확신도 0~1). cell_px = 원본에서 칸 한 변의 픽셀 수."""
    return _classify(cell, cell_px)[:2]


def _classify(cell: np.ndarray, cell_px: int) -> tuple[str, float, float]:
    """(기물, 확신도, 가장 잘 맞는 기물 템플릿의 오차)."""
    bg = _square_bg(cell)
    errs = {"": float(np.abs(cell - bg).mean())}
    for p, variants in _templates(cell_px).items():
        errs[p] = min(float(np.abs(cell - (pre + bg * (1 - a))).mean()) for pre, a in variants)
    ranked = sorted(errs.items(), key=lambda t: t[1])
    (p1, e1), (_, e2) = ranked[0], ranked[1]
    return p1, (e2 - e1) / e2 if e2 > 0 else 1.0, min(e for p, e in errs.items() if p)


def recognize(img: np.ndarray, orientation: str = "auto") -> Result:
    """판 하나 (점수가 가장 높은 판). img: BGR 이미지. orientation: auto | white(흰 쪽이 아래) | black."""
    return _read_board(img, find_board(img), orientation)


def recognize_all(img: np.ndarray, orientation: str = "auto") -> list[Result]:
    """이미지 안의 모든 판 (책·PDF 페이지). 순서는 위→아래, 왼쪽→오른쪽."""
    boards = find_boards(img)
    return [_read_board(img, b, orientation, [o for o in boards if o is not b]) for b in boards]


def _read_board(img: np.ndarray, board: tuple[float, float, float], orientation: str,
                others: list[tuple[float, float, float]] = ()) -> Result:
    x, y, s = board
    warped = _warp_board(img, x, y, s, N)
    cells = [[warped[r * N:(r + 1) * N, c * N:(c + 1) * N] for c in range(8)] for r in range(8)]
    full = [[_classify(c, round(s / 8)) for c in row] for row in cells]  # 화면 기준 (행 0 = 위)
    is_book = _is_book(warped, cells, full)
    if is_book:
        grid = [[(p, 0.0 if unsure else 1.0) for p, unsure, _ in row]
                for row in book.read_board(_book_reader(), warped)]
    else:
        grid = [[(p, conf) for p, conf, _ in row] for row in full]

    if orientation == "auto":
        flipped = _looks_flipped([[p for p, _ in row] for row in grid])
    elif orientation in ("white", "black"):
        flipped = orientation == "black"
    else:
        raise ValueError("orientation은 auto, white, black 중 하나")
    if flipped:  # 화면을 180도 돌리면 흰 쪽이 아래인 판
        grid = [row[::-1] for row in grid[::-1]]

    rows, uncertain = [], []
    for r, row in enumerate(grid):  # r=0 → 8랭크
        fen_row, empty = "", 0
        for c, (p, conf) in enumerate(row):
            if conf < UNCERTAIN_MARGIN:
                uncertain.append("abcdefgh"[c] + str(8 - r))
            if p == "":
                empty += 1
            else:
                fen_row += (str(empty) if empty else "") + p
                empty = 0
        rows.append(fen_row + (str(empty) if empty else ""))
    placement = "/".join(rows)
    # 차례(● = 흑, ● 없음 = 백)는 책에서만 읽고(화면 캡쳐의 다른 표시를 오인하지 않게), 판이 뒤집혔으면 위쪽 옆이 백 진영이라 애매 → 안 읽음
    side = turn.read_turn(img, board, others)[0] if is_book and not flipped else None
    return Result(placement, flipped, (round(x), round(y), round(s)), uncertain, _warnings(placement), side,
                  is_book, _notices(is_book, s))


def _is_book(warped: np.ndarray, cells, full) -> bool:
    """책·PDF 다이어그램인가: 기물 그림이 cburnett와 맞지 않고(오차 > BOOK_MISFIT) 판이 무채색(인쇄물).
    오차만 보면 아주 작은(120px)·기물 적은 화면 캡쳐가 20을 넘기도 해서 채도를 함께 본다. 흑백 테마 화면은
    무채색이지만 오차가 작다 (렌더 600장 중 흑백 78장 최대 18.8, 책 23판 최소 23.4 — docs/VERIFICATION.md)."""
    sat = np.median([np.ptp(_square_bg(c)) for row in cells for c in row])
    return sat <= BOOK_MAX_SATURATION and _cburnett_misfit(warped, full) > BOOK_MISFIT


def _cburnett_misfit(warped: np.ndarray, full) -> float:
    """기물로 읽힌 칸들에서 가장 잘 맞는 cburnett 템플릿 오차의 중앙값 (판 밝기 범위 0~255로 환산).
    사이트 화면 렌더 600장은 중앙값 8.2·최대 25.3(작은 판·기물 적은 판), 책 다이어그램 23판은 23~46."""
    g = warped.mean(2)
    lo, hi = np.percentile(g, [0.5, 99.5])
    es = [e for row in full for p, _, e in row if p]
    if not es:
        return 0.0
    return float(np.median(es) * 255.0 / max(hi - lo, 1.0))


_BOOK_READER: book.Reader | None = None


def _book_reader() -> book.Reader:
    global _BOOK_READER
    if _BOOK_READER is None:
        _BOOK_READER = book.Reader(_RGBA)
    return _BOOK_READER


def _looks_flipped(screen: list[list[str]]) -> bool:
    """화면 배치(행 0 = 위)가 흑 시점(뒤집힌 판)인지 추정. 사용자가 확인·수정하므로 추정이면 충분.
    1) 폰은 1·8랭크에 못 있음: 흰 폰이 맨 위 줄 / 검은 폰이 맨 아래 줄이면 뒤집힘 (반대면 아님)
    2) 양쪽 폰이 있으면 폰의 평균 행 비교 (흰 폰이 위쪽이면 뒤집힘) — 폰은 자기 진영 쪽에 남는 경향
    3) 그 밖에는 모든 기물의 평균 행 비교. 판단할 근거가 없으면 흰 쪽 아래."""
    if "P" in screen[0] or "p" in screen[7]:
        return True
    if "P" in screen[7] or "p" in screen[0]:
        return False

    def mean_row(pred):
        rows = [r for r, row in enumerate(screen) for p in row if p and pred(p)]
        return sum(rows) / len(rows) if rows else None

    w, b = mean_row(lambda p: p == "P"), mean_row(lambda p: p == "p")
    if w is None or b is None:
        w, b = mean_row(str.isupper), mean_row(str.islower)
    if w is None or b is None or w == b:
        return False
    return w < b


def _notices(is_book: bool, size: float) -> list[str]:
    """작은 책 판 안내 (docs/DECISIONS.md "작은 책 판 안내"): 책 경로이고 칸이 SMALL_BOOK_CELL px 미만이면 기물 읽기 오류가 많다."""
    cell = size / 8
    if is_book and cell < SMALL_BOOK_CELL:
        return [f"판이 작습니다(칸 약 {cell:.0f}px) — 옅은 흰 폰·빈 칸을 잘못 읽었을 수 있으니 원본과 칸마다 비교하세요. "
                f"더 크게(확대해서) 캡쳐하면 정확해집니다"]
    return []


def _warnings(placement: str) -> list[str]:
    out = []
    for k, name in (("K", "흰 킹"), ("k", "검은 킹")):
        if placement.count(k) != 1:
            out.append(f"{name}이 {placement.count(k)}개입니다")
    ranks = placement.split("/")
    if any(ch in "Pp" for ch in ranks[0] + ranks[7]):
        out.append("1·8랭크에 폰이 있습니다")
    return out


def decode(data: bytes) -> np.ndarray:
    img = cv2.imdecode(np.frombuffer(data, np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("이미지를 읽을 수 없습니다")
    return img
