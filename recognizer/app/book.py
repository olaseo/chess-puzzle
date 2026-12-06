"""책·PDF 다이어그램 칸 읽기 (docs/DECISIONS.md "책 다이어그램 기물 읽기").

사이트 화면은 cburnett 기물이 칸에 정해진 크기로 그려지므로 recognize.classify(그대로 합성 비교)가 정확하다.
책은 기물 글꼴·크기·위치·잉크 농도가 제각각이고 칸에 빗금·점무늬가 있어 그 방식이 깨진다. 여기서는
1. 판 전체 밝기를 늘려(인쇄·스캔의 옅은 검정 → 0) 회색(채널 최대값)으로 다루고, 판 테두리 굵은 선을 지운다.
2. 칸 점유: 살짝 흐린 칸에서 "배경과 밝기 차이"의 98% 분위값. 빗금·점은 흐리면 배경과 섞이고, 기물 윤곽·흰 속은 남는다.
   경계 구간이면 3의 맞춤이 칸 무늬를 얼마나 설명하는지도 본다 (진한 빗금·얼룩은 기물 모양으로 설명되지 않음).
3. 기물 종류: cburnett 기물(흑·백 모두)을 크기(칸의 55~100%)·위치(±10px)·진하기(0.6~1.1배)를 바꿔 가며 맞춰
   가장 잘 맞는 모양. 위치·크기·진하기 차이를 흡수한다.
4. 색: 그 자리에서 "흰 그림에선 흰 속, 흑 그림에선 검은" 픽셀들이 어두우면 흑. 작은 그림에서 흰 퀸 왕관이
   뭉개져 흑 퀸 템플릿이 더 잘 맞는 경우가 있어 색은 주로 이것으로 정하고, 애매할 때만 템플릿 오차 비교.
5. 킹은 색마다 1개: 어긋나면 하나를 고친다 (흑 킹이 옅게 인쇄된 책, 판 모서리 킹).
"""
from __future__ import annotations

import cv2
import numpy as np

N = 64  # recognize.N과 같아야 함 (칸 크기)
RING = (2, 6)
OCC_BLUR = 1.5
OCC_THRESHOLD = 45.0  # 점유 점수(0~255, 판 정규화 기준) 이 값 이상이면 기물
OCC_UNSURE = (36.0, 56.0)  # 이 구간이면 "불확실"
MIN_GAIN = 0.15  # 불확실 구간에서는 가장 잘 맞는 기물이 칸 무늬(배경과의 차이)를 이만큼 이상 설명해야 기물
ID_BLUR = 1.5
SCALES = np.arange(0.55, 1.001, 0.05)
SHIFT = 10  # 위치 탐색 범위(px, N 기준)
AMP = (0.6, 1.1)  # 템플릿 진하기 배율 범위
ID_UNCERTAIN = 0.08  # 종류: (2등-1등)/2등 오차가 이보다 작으면 불확실
DARK_THRESHOLD = 0.53  # 몸통 어두움이 이보다 크면 흑 기물
DARK_UNSURE = 0.06  # 색: 몸통 어두움이 기준 ± 이 안이면 불확실
DARK_CLOSE = 0.05  # 몸통 어두움이 기준 ± 이 안이면 색은 흑·백 템플릿 오차 비교로 정한다
FRAME_DEPTH = 12  # 판 가장자리에서 테두리 선을 찾는 깊이(px, N 기준)


def _gray(x: np.ndarray) -> np.ndarray:
    return x[..., 0] * 0.114 + x[..., 1] * 0.587 + x[..., 2] * 0.299


class Reader:
    def __init__(self, rgba: dict[str, np.ndarray]):
        self.pieces = list(rgba)
        self._ga = {p: (_gray(r[..., :3]), r[..., 3] / 255.0) for p, r in rgba.items()}
        self._cache: dict[tuple[str, float], tuple[np.ndarray, np.ndarray]] = {}

    def _scaled(self, p: str, sc: float) -> tuple[np.ndarray, np.ndarray]:
        key = (p, round(float(sc), 2))
        if key not in self._cache:
            g, a = self._ga[p]
            size = max(4, round(N * sc))
            self._cache[key] = (cv2.resize(g * a, (size, size), interpolation=cv2.INTER_AREA).astype(np.float32),
                                cv2.resize(a, (size, size), interpolation=cv2.INTER_AREA).astype(np.float32))
        return self._cache[key]

    @staticmethod
    def energy(cell: np.ndarray, bg: float) -> float:
        """빈 칸으로 볼 때의 오차 (identify와 같은 단위)."""
        return float(((cv2.GaussianBlur(cell, (0, 0), ID_BLUR) - bg) ** 2).mean()) + 1e-6

    def identify(self, cell: np.ndarray, bg: float) -> dict[str, tuple[float, float, int, int]]:
        """{기물: (오차, 크기, x, y)}. cell: 정규화 회색 칸(N×N). 오차 = 크기·위치·진하기를 바꿔 본 최소 제곱 오차,
        (크기, x, y) = 그때 템플릿 크기(칸 대비)와 왼쪽 위 위치(px, N 기준)."""
        lo, hi = AMP
        X = (cv2.GaussianBlur(cell, (0, 0), ID_BLUR) - bg).astype(np.float32)
        Xp = cv2.copyMakeBorder(X, SHIFT, SHIFT, SHIFT, SHIFT, cv2.BORDER_CONSTANT, value=0)
        tot = float((X ** 2).sum())
        out = {}
        for p in self.pieces:
            best = (np.inf, 1.0, 0, 0)
            for sc in SCALES:
                g, a = self._scaled(p, sc)
                # 템플릿을 칸 배경에 합성한 그림 - 배경 = 기물 부분만 0이 아님 → 상관으로 위치 탐색
                T = cv2.GaussianBlur(g - bg * a, (0, 0), ID_BLUR).astype(np.float32)
                tt = float((T ** 2).sum())
                if tt <= 0:
                    continue
                C = cv2.matchTemplate(Xp, T, cv2.TM_CCORR)
                k = np.clip(C / tt, lo, hi)
                E = tot - 2 * k * C + k * k * tt
                j = np.unravel_index(int(E.argmin()), E.shape)
                if E[j] < best[0]:
                    best = (float(E[j]), float(sc), int(j[1]) - SHIFT, int(j[0]) - SHIFT)
            out[p] = (best[0] / (N * N),) + best[1:]
        return out

    def _inside(self, p: str, sc: float) -> np.ndarray:
        """색 판정 영역: 기물 p의 흰 그림에서는 흰 속, 흑 그림에서는 검은 픽셀 (두 색이 실제로 다른 곳).
        흑 기물 안의 흰 장식선(예: 흑 퀸 받침 줄무늬)은 빠진다. 윤곽 번짐을 피하려 조금 깎는다."""
        key = ("in", p, round(float(sc), 2))
        if key not in self._cache:
            gw, aw = self._scaled(p.upper(), sc)
            gb, ab = self._scaled(p.lower(), sc)
            inside = ((aw > 0.95) & (gw / np.maximum(aw, 1e-6) > 200)
                      & (ab > 0.95) & (gb / np.maximum(ab, 1e-6) < 100))
            r = max(1, round(aw.shape[0] * 0.04))
            er = cv2.erode(inside.astype(np.uint8), np.ones((2 * r + 1, 2 * r + 1), np.uint8)).astype(bool)
            self._cache[key] = er if er.sum() >= 20 else inside  # 퀸·비숍은 속이 좁아 깎으면 거의 안 남음
        return self._cache[key]

    def darkness(self, cell: np.ndarray, bg: float, kind: str, sc: float, x: int, y: int) -> float:
        """맞춘 자리에서 "흰 기물이라면 흰 속이어야 할 픽셀"의 평균 어두움 (0 = 흰색, 1 = 검정).
        흰 기물은 속이 비어 밝고, 흑 기물은 채워져 어둡다 — 윤곽이 뭉개진 작은 그림·옅게 인쇄된 흑 킹에서도 유지된다."""
        m = self._inside(kind, sc)
        ys, xs = np.nonzero(m)
        ys, xs = ys + y, xs + x
        ok = (ys >= 0) & (ys < N) & (xs >= 0) & (xs < N)
        if not ok.any():
            return 0.5
        ref = max(bg, 200.0)  # 빗금·점무늬 칸은 배경이 회색이라 흰 속이 배경보다 밝음 → 흰색(255) 쪽 기준
        return float(np.median(np.clip((ref - cell[ys[ok], xs[ok]]) / ref, 0, 1)))  # 중앙값: 흑 기물 안의 가는 흰 장식선에 덜 흔들림


def normalized_board(board: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """판 이미지(8N×8N BGR float) → (밝기 늘린 회색, 테두리 선 마스크).
    테두리: 변마다 바깥에서 FRAME_DEPTH px 안쪽까지 줄 단위로 "변 전체 중앙값이 어두운" 줄을 찾아 그 안쪽 1px까지."""
    g = board.max(2)  # 채널 중 가장 밝은 값: 검은 잉크는 모든 채널이 어둡고, 컬러 인쇄 번짐(무지개 띠)은 밝게 남는다
    lo, hi = np.percentile(g, [0.5, 99.5])
    g = np.clip((g - lo) * 255.0 / max(hi - lo, 1.0), 0, 255).astype(np.float32)
    mask = np.zeros(g.shape, bool)
    for side in range(4):
        gg, mm = np.rot90(g, side), np.rot90(mask, side)  # 뷰: mm에 쓰면 mask에 반영
        last = max((k for k in range(FRAME_DEPTH) if np.median(gg[k]) < 128), default=-1)
        if last >= 0:
            mm[:last + 2] = True
    return g, mask


def _ring(c: np.ndarray, m: np.ndarray) -> np.ndarray:
    a, b = RING
    parts = [(slice(a, b), slice(None)), (slice(N - b, N - a), slice(None)),
             (slice(None), slice(a, b)), (slice(None), slice(N - b, N - a))]
    return np.concatenate([c[s][~m[s]].ravel() for s in parts])


def occupancy(cell: np.ndarray, mask: np.ndarray) -> tuple[float, float, np.ndarray]:
    """(배경 밝기, 점유 점수, 테두리를 배경으로 채운 칸)."""
    rv = _ring(cell, mask)
    bg = float(np.median(rv)) if rv.size else float(np.median(cell))
    filled = np.where(mask, bg, cell).astype(np.float32)
    d = np.abs(bg - cv2.GaussianBlur(filled, (0, 0), OCC_BLUR))
    return bg, float(np.percentile(d[6:N - 6, 6:N - 6], 98)), filled


def read_board(reader: Reader, board: np.ndarray) -> list[list[tuple[str, bool, dict | None]]]:
    """판(8N×8N BGR float, 행 0 = 화면 위) → [[(기물 또는 '', 불확실 여부, 판정 정보)]].
    판정 정보: {"errs": {기물: 오차}, "dark": 몸통 어두움}."""
    g, mask = normalized_board(board)
    grid = []
    for r in range(8):
        row = []
        for c in range(8):
            sl = (slice(r * N, (r + 1) * N), slice(c * N, (c + 1) * N))
            bg, score, filled = occupancy(g[sl], mask[sl])
            unsure = OCC_UNSURE[0] <= score < OCC_UNSURE[1]
            if score < OCC_THRESHOLD:
                row.append(("", unsure, None))
                continue
            fits = reader.identify(filled, bg)
            errs = {p: f[0] for p, f in fits.items()}
            if unsure and 1 - min(errs.values()) / reader.energy(filled, bg) < MIN_GAIN:  # 진한 빗금·얼룩
                row.append(("", True, None))
                continue
            # 종류: 색과 무관하게 가장 잘 맞는 모양. 색: 그 자리에서 몸통이 어두운가
            kinds = sorted({p.upper() for p in errs}, key=lambda k: min(errs[k], errs[k.lower()]))
            k1, k2 = kinds[0], kinds[1]
            e1, e2 = min(errs[k1], errs[k1.lower()]), min(errs[k2], errs[k2.lower()])
            best = k1 if errs[k1] <= errs[k1.lower()] else k1.lower()
            dark = reader.darkness(filled, bg, k1, *fits[best][1:])
            if abs(dark - DARK_THRESHOLD) >= DARK_CLOSE:
                piece = k1.lower() if dark > DARK_THRESHOLD else k1
            else:  # 애매하면 흑·백 템플릿 중 더 잘 맞는 쪽
                piece = best
            unsure = unsure or (e2 - e1) / e2 < ID_UNCERTAIN or abs(dark - DARK_THRESHOLD) < DARK_UNSURE
            row.append((piece, unsure, {"errs": errs, "dark": dark}))
        grid.append(row)
    _fix_kings(grid)
    return grid


def _fix_kings(grid) -> None:
    """킹은 색마다 1개 (불확실 표시하고 고친다).
    - 한쪽 킹이 2개 이상, 다른 쪽이 0개: 몸통이 가장 어두운 킹을 흑 킹으로 (흑 킹이 옅게 인쇄된 책)
    - 한 색의 킹이 없음: 그 색 기물 중 킹으로 바꿨을 때 오차가 가장 덜 늘어나는 칸 (판 모서리 킹이 다른 기물로 읽힌 경우)"""
    for have, missing in (("K", "k"), ("k", "K")):
        at = [(r, c) for r in range(8) for c in range(8) if grid[r][c][0] == have]
        if len(at) >= 2 and not any(cell[0] == missing for row in grid for cell in row):
            pick = max if missing == "k" else min
            r, c = pick(at, key=lambda rc: grid[rc[0]][rc[1]][2]["dark"])
            grid[r][c] = (missing, True, grid[r][c][2])
    for k, same in (("K", str.isupper), ("k", str.islower)):
        if any(cell[0] == k for row in grid for cell in row):
            continue
        cand = [(r, c) for r in range(8) for c in range(8)
                if grid[r][c][0] and same(grid[r][c][0]) and grid[r][c][2] is not None]
        if cand:
            def cost(rc):
                cell = grid[rc[0]][rc[1]]
                errs = cell[2]["errs"]
                return min(errs["K"], errs["k"]) - min(errs[cell[0].upper()], errs[cell[0].lower()])
            r, c = min(cand, key=cost)
            grid[r][c] = (k, True, grid[r][c][2])
