"""책 다이어그램 판 옆 ● 표시 → 흑 차례 (docs/DECISIONS.md "책 판 옆 ● → 흑 차례").

책은 흑 차례인 문제의 판 오른쪽, 8랭크(맨 위 줄) 옆에 작은 검은 원(●)을 찍는다 (사용자 확인 2026-12-08:
● = 흑 차례). ● 없음의 뜻(백 차례인지)은 확인되지 않아 여기서는 "● 있음"만 판정한다.

틀린 차례는 채점 전체를 틀리게 하므로 **애매하면 찾지 않은 것으로 한다** (오탐이 미탐보다 나쁨):
- 판 오른쪽 변 바로 옆 띠(폭 1.5칸, 판 안쪽 0.25칸 포함)만 본다. 다른 변·멀리 떨어진 점은 보지 않는다.
- 덩어리 하나가 위치(8랭크 옆)·크기(칸의 0.3~0.75)·모양(원)·진하기(판의 검은 잉크 쪽)를 모두 만족해야 하고,
  그런 덩어리가 띠 안에 정확히 하나이고 판에서 0.6칸 안에 있어야 한다. 띠 경계에 걸린 덩어리(판 테두리·잘린 그림)는 버린다.
- 기준값은 칸 크기에 비례 (해상도와 무관). 근거: 책 4장의 ● 4개 — 지름 0.45~0.49칸, 판과의 틈 0.16~0.20칸,
  중심 높이 0.35~0.52칸(판 위 변 기준), 채움 0.72~0.80. 같은 자리의 랭크 숫자 "8"은 가로세로 비 약 0.6.
  변형 15종 포함 ● 60개는 모양 검사 5개(가로세로·채움·구멍·원 겹침·진하기)를 모두 통과, 위치·크기 창에 든
  다른 덩어리 170개(랭크 숫자 등)는 모두 3개 이상 탈락 (docs/VERIFICATION.md).
호출하는 쪽(recognize._read_board)이 책 경로이고 판이 뒤집히지 않았을 때만 부른다.
"""
from __future__ import annotations

import cv2
import numpy as np

STRIP = 1.5  # 판 오른쪽 변에서 이만큼(칸) 바깥까지 본다 (책의 이웃 판은 2.1칸 이상 떨어져 있었음)
INSET = 0.25  # 띠를 판 안쪽으로 이만큼(칸) 더 잡는다: 찾은 판 영역이 실제보다 조금 커도 판 테두리 선이 띠 안에
              # 긴 덩어리로 들어와 ●와 갈린다 (0.5배 축소에서 ●와 판 영역 사이 틈이 1px)
MAX_INSIDE = 0.15  # ● 왼쪽 끝이 판 영역 안으로 들어와도 되는 정도(칸). 중심은 반드시 판 밖
CENTER_Y = (-0.25, 1.0)  # ● 중심 높이 범위(칸, 판 위 변 기준) = 8랭크 줄 옆
MAX_GAP = 0.6  # 판 오른쪽 변과 ● 왼쪽 끝 사이 최대 틈(칸)
SIZE = (0.3, 0.75)  # ● 지름(상자 긴 변) 범위(칸)
MIN_PX = 4  # 이보다 작은 점은 모양을 판단할 수 없다
MIN_ASPECT = 0.8  # 상자 짧은 변 / 긴 변
FILL = (0.65, 0.95)  # 넓이 / 상자 넓이 (원 0.785, 어둡게 인쇄된 작은 원 0.93. 꽉 찬 사각형·가는 글자 제외)
MIN_DISC_IOU = 0.8  # 상자에 내접한 타원과 겹치는 정도 (● 0.86~0.98, 랭크 숫자 ≤0.74, 꽉 찬 사각형 0.785)
MAX_HOLE = 0.05  # 구멍(속이 빈 부분) 비율 — ○·숫자 0·8 제외
DARKNESS = 0.75  # 덩어리 평균 밝기가 종이→잉크 사이 이 비율 이상 어두워야 함 (● 0.88~)
MIN_CONTRAST = 60.0  # 종이와 잉크 밝기 차가 이보다 작으면 판단하지 않음
MAX_CHROMA = 48.0  # 색이 있는 점(화면 표시 등)은 ●가 아님


def find_marker(img: np.ndarray, board: tuple[float, float, float],
                others: list[tuple[float, float, float]] = ()) -> dict | None:
    """판 오른쪽 8랭크 옆의 ●를 찾는다. 있으면 {"x","y","d"}(원본 픽셀), 없거나 애매하면 None.
    img: BGR, board: (x, y, size), others: 같은 이미지의 다른 판 (그 판 안의 점은 무시)."""
    x, y, s = board
    c = s / 8
    H, W = img.shape[:2]
    x0, x1 = int(np.floor(x + s - INSET * c)), int(np.floor(x + s + STRIP * c))
    y0, y1 = int(np.floor(y - 0.75 * c)), int(np.ceil(y + 1.5 * c))
    if x0 >= W or x1 - x0 < MIN_PX + 2:
        return None
    x1, y0, y1 = min(x1, W), max(y0, 0), min(y1, H)
    roi = img[y0:y1, x0:x1]
    gray = cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY).astype(np.float32)

    # 종이 밝기: 띠의 밝은 쪽. 잉크 밝기: 판 안 가장 어두운 쪽 (흑 기물·테두리)
    bx0, by0 = max(int(x), 0), max(int(y), 0)
    inside = cv2.cvtColor(img[by0:int(y + s), bx0:int(x + s)], cv2.COLOR_BGR2GRAY)
    if inside.size == 0:
        return None
    paper = float(np.percentile(gray, 90))
    ink = float(np.percentile(inside, 1))
    if paper - ink < MIN_CONTRAST:
        return None
    mask = (gray < (paper + ink) / 2).astype(np.uint8)

    n, lab, st, cen = cv2.connectedComponentsWithStats(mask, connectivity=8)
    found = []
    for k in range(1, n):
        bx, by, bw, bh, area = (int(v) for v in st[k])
        if bx == 0 or by == 0 or bx + bw >= gray.shape[1] or by + bh >= gray.shape[0]:
            continue  # 띠 경계에 걸림: 판 테두리·판 안 기물·잘린 그림 → 모양을 알 수 없음
        d = max(bw, bh)
        if d < MIN_PX or not SIZE[0] * c <= d <= SIZE[1] * c:
            continue
        cx, cy = x0 + cen[k][0], y0 + cen[k][1]
        if not CENTER_Y[0] * c <= cy - y <= CENTER_Y[1] * c or cx <= x + s:
            continue
        gap = (x0 + bx) - (x + s)
        if gap < -MAX_INSIDE * c:
            continue
        if any(ox - c <= cx <= ox + os + c and oy - c <= cy <= oy + os + c for ox, oy, os in others):
            continue  # 다른 판 안·바로 옆
        comp = lab[by:by + bh, bx:bx + bw] == k
        if not _is_disc(comp, bw, bh, area):
            continue
        if gray[lab == k].mean() > paper - DARKNESS * (paper - ink):
            continue
        bgr = roi[lab == k].astype(np.float32).mean(0)
        if float(bgr.max() - bgr.min()) > MAX_CHROMA:
            continue
        found.append({"x": round(float(cx), 1), "y": round(float(cy), 1), "d": d, "near": gap <= MAX_GAP * c})
    # 원이 둘 이상(멀리 있는 것 포함)이면 애매 → 없음. 하나라도 판에서 떨어져 있으면 없음
    if len(found) != 1 or not found[0].pop("near"):
        return None
    return found[0]


def _is_disc(comp: np.ndarray, bw: int, bh: int, area: int) -> bool:
    if min(bw, bh) / max(bw, bh) < MIN_ASPECT:
        return False
    if not FILL[0] <= area / (bw * bh) <= FILL[1]:
        return False
    # 구멍: 바깥에서 채워 넣었을 때 늘어나는 넓이
    pad = np.pad(comp.astype(np.uint8), 1)
    flood = pad.copy()
    cv2.floodFill(flood, None, (0, 0), 2)
    holes = int((flood == 0).sum())
    if holes > MAX_HOLE * (area + holes):
        return False
    yy, xx = np.mgrid[0:bh, 0:bw]
    ell = ((xx + 0.5 - bw / 2) / (bw / 2)) ** 2 + ((yy + 0.5 - bh / 2) / (bh / 2)) ** 2 <= 1.0
    iou = (comp & ell).sum() / max((comp | ell).sum(), 1)
    return iou >= MIN_DISC_IOU
