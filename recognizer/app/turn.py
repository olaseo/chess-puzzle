"""책 다이어그램 판 옆 ● 표시 → 차례 (docs/DECISIONS.md "책 판 옆 ● → 흑 차례", "● 없음 → 백 차례").

책은 흑 차례인 문제의 판 오른쪽, 8랭크(맨 위 줄) 옆에 작은 검은 원(●)을 찍고, 백 차례면 아무것도 찍지 않는다
(사용자 확인 2026-12-08: ● = 흑 차례, ● 없음 = 백 차례).

틀린 차례는 채점 전체를 틀리게 하므로 **애매하면 None**(사용자가 고름). ●를 놓치면 백이 되므로 "없음"도 확실할 때만:
- "b": 판 오른쪽 변 옆 띠(폭 1.5칸, 판 안쪽 0.25칸 포함), 8랭크 옆 높이에서 위치·크기(칸의 0.3~0.75)·모양(원)·
  진하기(판의 검은 잉크 쪽)를 모두 만족하는 덩어리가 정확히 하나, 판에서 0.6칸 안, 그리고 아래 "애매함"이 없을 때.
- "w": 그런 원이 없고 애매함도 없을 때. 애매함 =
  · ●가 조금이라도 보일 자리(판 변~0.6칸, 8랭크 옆)가 이미지 밖 / 종이·잉크 대비 부족 / 칸이 작아(11px 미만) ●를 믿고 볼 수 없음
  · ●와 비슷한 덩어리 (8랭크 옆, 지름 0.2~1.5칸, 모양 검사 5개 중 3개 이상 통과) — 찌그러진 ●일 수 있음
  · **판 오른쪽 옆(띠 폭, 판 높이 전체)에 찾은 ● 말고 "속이 찬 잉크"가 있음**: 옅은 기준(종이에서 잉크 쪽 15%)으로 잉크를 잡고
    0.1칸만큼 깎아도 남는 덩어리. 숫자·테두리 같은 가는 선은 사라지고, ●는 옅거나 작거나 숫자·테두리에 붙어도 남는다.
    → 숫자에 붙은 ●, 옅은 ●, 다른 랭크 옆 ●를 백으로 단정하지 않음
  · 판 둘레 2칸 안 다른 자리(왼쪽·위·아래)에 ●와 같은 원 — 다른 표기법일 수 있음 (판 아래 해설 글씨는 굵은 획이 남아 속이 찬 잉크 검사는 안 함)
- 기준값은 칸 크기에 비례 (해상도와 무관). 근거: 책 4장의 ● 4개 — 지름 0.45~0.49칸, 판과의 틈 0.16~0.20칸,
  중심 높이 0.35~0.52칸(판 위 변 기준), 채움 0.72~0.80. 같은 자리의 랭크 숫자 "8"은 가로세로 비 약 0.6.
  변형 15종 포함 ● 60개는 모양 검사 5개(가로세로·채움·구멍·원 겹침·진하기)를 모두 통과, 위치·크기 창에 든
  다른 덩어리 170개(랭크 숫자 등)는 모두 2개 이하 통과. "백" 쪽 한계는 experiments/book_check/stress_turn.py로 잰다.
호출하는 쪽(recognize._read_board)이 책 경로이고 판이 뒤집히지 않았을 때만 부른다.
"""
from __future__ import annotations

import cv2
import numpy as np

STRIP = 1.5  # 판 오른쪽 변에서 이만큼(칸) 바깥까지 ●를 찾는다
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
# "● 없음 = 백"을 말하기 위한 추가 조건
MIN_CELL_WHITE = 11.0  # 칸이 이보다 작으면(px) ●(0.45칸)가 5px 미만이라 "없음"을 믿을 수 없다
SIMILAR = (0.2, 1.5)  # ●와 비슷한지 볼 덩어리 지름 범위(칸)
SIMILAR_PASS = 3  # 모양 검사 5개 중 이만큼 이상 통과하면 ●와 비슷 → 애매
RING = 2.5  # 다른 자리 원을 볼 판 둘레 폭(칸)
TINY = (0.1, 3)  # 8랭크 옆 작은 점: 지름 0.1칸 이상이고 3px 이상이며 모양 검사 3개 이상 통과하면 애매 (작게 찍힌 ●)
LIGHT_INK = 0.15  # 속이 찬 잉크: 종이에서 잉크 쪽으로 이 비율만 어두워도 잉크로 본다 (옅은 ●)
CORE = 0.1  # 이만큼(칸) 깎아도 남으면 속이 찬 잉크 (가는 선은 사라짐)


def read_turn(img: np.ndarray, board: tuple[float, float, float],
              others: list[tuple[float, float, float]] = ()) -> tuple[str | None, str]:
    """→ ("b" | "w" | None, 이유). img: BGR, board: (x, y, size), others: 같은 이미지의 다른 판."""
    x, y, s = board
    c = s / 8
    H, W = img.shape[:2]
    if x + s >= W - 2:
        return None, "● 자리가 이미지 밖"
    # ●가 놓일 수 있는 자리 전체(틈 MAX_GAP + 가장 큰 지름, 중심 높이 범위)가 이미지 안에 없으면 "없음"을 말할 수 없다
    unseen = x + s + (MAX_GAP + SIZE[1]) * c > W - 1 or y + CENTER_Y[0] * c < 0 or y + CENTER_Y[1] * c > H - 1
    x0, x1 = max(int(np.floor(x - RING * c)), 0), min(int(np.ceil(x + s + RING * c)), W)
    y0, y1 = max(int(np.floor(y - RING * c)), 0), min(int(np.ceil(y + s + RING * c)), H)
    roi = img[y0:y1, x0:x1]
    gray = cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY).astype(np.float32)

    # 판 안(테두리 근처 INSET칸 제외)은 보지 않는다: 기물. 종이 = 둘레의 밝은 쪽, 잉크 = 판 안 가장 어두운 쪽
    inner = np.zeros(gray.shape, bool)
    ix0, iy0 = int(np.ceil(x + INSET * c)) - x0, int(np.ceil(y + INSET * c)) - y0
    ix1, iy1 = int(np.floor(x + s - INSET * c)) - x0, int(np.floor(y + s - INSET * c)) - y0
    inner[max(iy0, 0):max(iy1, 0), max(ix0, 0):max(ix1, 0)] = True
    board_px = gray[max(int(y) - y0, 0):int(y + s) - y0, max(int(x) - x0, 0):int(x + s) - x0]
    if board_px.size == 0:
        return None, "판 영역 없음"
    paper = float(np.percentile(gray[~inner], 90))
    ink = float(np.percentile(board_px, 1))
    if paper - ink < MIN_CONTRAST:
        return None, "대비 부족"

    def mine(cx: float, cy: float) -> bool:  # 다른 판보다 이 판에 가까운 점인가 (이웃 판의 ●는 무시 — 둘레 원 검사용)
        d0 = _dist(cx, cy, board)
        return all(d0 <= _dist(cx, cy, o) for o in others)

    def in_other(cx: float, cy: float) -> bool:  # 다른 판 안 (오른쪽 옆 검사는 판 사이 점도 애매로 본다)
        return any(_dist(cx, cy, o) == 0.0 for o in others)

    # 1) ● 후보: 띠(판 오른쪽 변 - INSET ~ + STRIP) 안, 8랭크 옆
    sx0 = int(np.floor(x + s - INSET * c)) - x0
    sx1 = min(int(np.floor(x + s + STRIP * c)) - x0, gray.shape[1])
    sy0 = max(int(np.floor(y - 0.75 * c)) - y0, 0)
    sy1 = min(int(np.ceil(y + 1.5 * c)) - y0, gray.shape[0])
    strip, sroi = gray[sy0:sy1, sx0:sx1], roi[sy0:sy1, sx0:sx1]
    mask = (strip < (paper + ink) / 2).astype(np.uint8)
    n, lab, st, cen = cv2.connectedComponentsWithStats(mask, connectivity=8)
    found, doubts = [], []
    for k in range(1, n):
        bx, by, bw, bh, area = (int(v) for v in st[k])
        if bx == 0 or by == 0 or bx + bw >= strip.shape[1] or by + bh >= strip.shape[0]:
            continue  # 띠 경계에 걸림: 판 테두리·판 안 기물·띠 밖으로 이어짐 → 2)의 속이 찬 잉크로 본다
        d = max(bw, bh)
        cx, cy = x0 + sx0 + cen[k][0], y0 + sy0 + cen[k][1]
        if not CENTER_Y[0] * c <= cy - y <= CENTER_Y[1] * c or cx <= x + s or in_other(cx, cy):
            continue
        gap = (x0 + sx0 + bx) - (x + s)
        if gap < -MAX_INSIDE * c:
            continue
        comp_full = lab == k
        comp = comp_full[by:by + bh, bx:bx + bw]
        checks = _disc_checks(comp, bw, bh, area)
        checks.append(bool(strip[comp_full].mean() <= paper - DARKNESS * (paper - ink)))
        bgr = sroi[comp_full].astype(np.float32).mean(0)
        colourless = float(bgr.max() - bgr.min()) <= MAX_CHROMA
        if all(checks) and colourless and d >= MIN_PX and SIZE[0] * c <= d <= SIZE[1] * c:
            found.append((gap <= MAX_GAP * c, (x0 + sx0 + bx, y0 + sy0 + by, bw, bh)))
        elif SIMILAR[0] * c <= d <= SIMILAR[1] * c and sum(checks) >= SIMILAR_PASS:
            doubts.append("●와 비슷한 덩어리")
        elif TINY[0] * c <= d < SIMILAR[0] * c and area >= 3 and sum(checks) >= SIMILAR_PASS:
            doubts.append("작은 점")  # 작게 찍힌 ●일 수 있음

    # 2) 속이 찬 잉크: 판 오른쪽 옆(띠 폭, 판 높이 전체)에서 옅은 기준으로 잡고 CORE칸 깎아도 남는 덩어리 중 찾은 ● 아닌 것.
    #    판 아래 해설 글자처럼 굵은 글씨가 남을 수 있어 오른쪽 옆만 본다 (나머지 둘레는 3)의 원 검사)
    light = ((gray < paper - LIGHT_INK * (paper - ink)) & ~inner).astype(np.uint8)
    r = max(1, int(round(CORE * c)))
    core = cv2.erode(light, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * r + 1, 2 * r + 1)))
    n2, _, st2, cen2 = cv2.connectedComponentsWithStats(core, connectivity=8)
    for k in range(1, n2):
        bx, by, bw, bh, _ = (int(v) for v in st2[k])
        cx, cy = x0 + cen2[k][0], y0 + cen2[k][1]
        if not (x + s < cx <= x + s + STRIP * c and y - 0.75 * c <= cy <= y + s + 0.75 * c) or in_other(cx, cy):
            continue  # 오른쪽 옆 띠 밖 (판 안 기물 조각 포함)
        gx, gy = x0 + bx, y0 + by
        if any(fx - 2 <= gx and gx + bw <= fx + fw + 2 and fy - 2 <= gy and gy + bh <= fy + fh + 2
               for _, (fx, fy, fw, fh) in found):
            continue  # 찾은 ● 자신
        doubts.append("판 오른쪽 옆의 속이 찬 잉크")
        break

    # 3) 나머지 둘레(왼쪽·위·아래, 오른쪽 띠 밖): ●와 같은 원(크기·모양·진하기 모두 통과)이 있으면 다른 표기법일 수 있음
    if not doubts:
        mid = ((gray < (paper + ink) / 2) & ~inner).astype(np.uint8)
        n3, lab3, st3, cen3 = cv2.connectedComponentsWithStats(mid, connectivity=8)
        for k in range(1, n3):
            bx, by, bw, bh, area = (int(v) for v in st3[k])
            d = max(bw, bh)
            if d < MIN_PX or not SIZE[0] * c <= d <= SIZE[1] * c:
                continue
            cx, cy = x0 + cen3[k][0], y0 + cen3[k][1]
            if (x < cx < x + s and y < cy < y + s) or not mine(cx, cy):
                continue
            if x + s < cx <= x + s + STRIP * c and y - 0.75 * c <= cy <= y + s + 0.75 * c:
                continue  # 오른쪽 옆 — 1)·2)에서 봄
            comp_full = lab3 == k
            if all(_disc_checks(comp_full[by:by + bh, bx:bx + bw], bw, bh, area)) \
                    and gray[comp_full].mean() <= paper - DARKNESS * (paper - ink):
                doubts.append("판 둘레 다른 자리의 원")
                break

    if doubts:
        return None, doubts[0]
    if len(found) == 1:
        return ("b", "●") if found[0][0] else (None, "판에서 떨어진 원")
    if len(found) > 1:
        return None, "원이 둘 이상"
    if unseen:
        return None, "● 자리가 이미지 밖"
    if c < MIN_CELL_WHITE:
        return None, "칸이 작아 ● 없음을 확신할 수 없음"
    return "w", "● 없음"


def find_marker(img: np.ndarray, board: tuple[float, float, float],
                others: list[tuple[float, float, float]] = ()) -> bool:
    """판 오른쪽 8랭크 옆에 ●(흑 차례)가 있다고 확신하는가."""
    return read_turn(img, board, others)[0] == "b"


def _dist(px: float, py: float, b: tuple[float, float, float]) -> float:
    """점과 판 사각형 사이 거리 (안이면 0)."""
    bx, by, bs = b
    dx = max(bx - px, 0.0, px - (bx + bs))
    dy = max(by - py, 0.0, py - (by + bs))
    return float(np.hypot(dx, dy))


def _disc_checks(comp: np.ndarray, bw: int, bh: int, area: int) -> list[bool]:
    """[가로세로, 채움, 구멍 없음, 원 겹침] 통과 여부."""
    pad = np.pad(comp.astype(np.uint8), 1)
    flood = pad.copy()
    cv2.floodFill(flood, None, (0, 0), 2)
    holes = int((flood == 0).sum())  # 바깥에서 채워 넣었을 때 남는 속 빈 부분
    yy, xx = np.mgrid[0:bh, 0:bw]
    ell = ((xx + 0.5 - bw / 2) / (bw / 2)) ** 2 + ((yy + 0.5 - bh / 2) / (bh / 2)) ** 2 <= 1.0
    iou = (comp & ell).sum() / max((comp | ell).sum(), 1)
    return [min(bw, bh) / max(bw, bh) >= MIN_ASPECT,
            FILL[0] <= area / (bw * bh) <= FILL[1],
            holes <= MAX_HOLE * (area + holes),
            iou >= MIN_DISC_IOU]
