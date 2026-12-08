"""책 다이어그램 판 옆 ● 표시 → 차례 (docs/DECISIONS.md "책 판 옆 ● → 흑 차례", "● 없음 → 백 차례").

책은 흑 차례인 문제의 판 오른쪽, 8랭크(맨 위 줄) 옆에 작은 검은 원(●)을 찍고, 백 차례면 아무것도 찍지 않는다
(사용자 확인 2026-12-08: ● = 흑 차례, ● 없음 = 백 차례).

틀린 차례는 채점 전체를 틀리게 하므로 **애매하면 None**(사용자가 고름). ●를 놓치면 백이 되므로 "없음"도 확실할 때만:
- 판 오른쪽 변 바로 옆 띠(폭 1.5칸, 판 안쪽 0.25칸 포함, 높이 8랭크 줄 근처)만 본다.
- "b": 위치(8랭크 옆)·크기(칸의 0.3~0.75)·모양(원)·진하기(판의 검은 잉크 쪽)를 모두 만족하는 덩어리가 띠 안에
  정확히 하나이고 판에서 0.6칸 안에 있으며, 아래의 "애매함"이 없을 때.
- "w": 그런 원이 하나도 없고, 애매함도 없을 때. 애매함 =
  · ●가 조금이라도 보일 자리(판 변~0.6칸, 8랭크 옆)가 이미지 밖 / 종이·잉크 대비 부족 / 칸이 너무 작아 ●(약 0.45칸)를 볼 수 없음
  · ●와 비슷한 덩어리 (8랭크 옆, 지름 0.2~1.0칸, 모양 검사 5개 중 3개 이상 통과) — 흐리거나 찌그러진 ●일 수 있음
  · 판 테두리·판 안 기물에 붙은 혹 (8랭크 옆에서 판 밖으로 0.2칸 넘게 튀어나옴) — 테두리에 붙어 찍힌 ●일 수 있음
  · 판 둘레 2칸 안 다른 자리(다른 랭크 옆·왼쪽·위·아래)에 ●와 같은 원 — 다른 표기법일 수 있음
  · 띠 오른쪽 끝·잘린 이미지 끝에 걸린 덩어리가 8랭크 옆에 있음 (띠 밖으로 이어지는 그림, 잘린 ●)
- 기준값은 칸 크기에 비례 (해상도와 무관). 근거: 책 4장의 ● 4개 — 지름 0.45~0.49칸, 판과의 틈 0.16~0.20칸,
  중심 높이 0.35~0.52칸(판 위 변 기준), 채움 0.72~0.80. 같은 자리의 랭크 숫자 "8"은 가로세로 비 약 0.6.
  변형 15종 포함 ● 60개는 모양 검사 5개(가로세로·채움·구멍·원 겹침·진하기)를 모두 통과, 위치·크기 창에 든
  다른 덩어리 170개(랭크 숫자 등)는 모두 3개 이상 탈락 = 2개 이하 통과 (docs/VERIFICATION.md).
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
# "● 없음 = 백"을 말하기 위한 추가 조건
MIN_CELL_WHITE = 11.0  # 칸이 이보다 작으면(px) ●(0.45칸)가 5px 미만이라 "없음"을 믿을 수 없다
SIMILAR = (0.2, 1.0)  # 애매함을 볼 덩어리 지름 범위(칸) — ● 크기 범위보다 넓게
SIMILAR_PASS = 3  # 모양 검사 5개 중 이만큼 이상 통과하면 ●와 비슷 → 애매
ELSEWHERE = 2.0  # 판 둘레 이만큼(칸) 안의 다른 자리 원도 본다 (있으면 백으로 단정하지 않음). ● 띠(1.5칸)보다 넓게
BUMP = 0.2  # 테두리·기물에 붙은 덩어리가 8랭크 옆에서 판 밖으로 이만큼(칸) 넘게 튀어나오면 애매


def read_turn(img: np.ndarray, board: tuple[float, float, float],
              others: list[tuple[float, float, float]] = ()) -> tuple[str | None, str]:
    """→ ("b" | "w" | None, 이유). img: BGR, board: (x, y, size), others: 같은 이미지의 다른 판."""
    x, y, s = board
    c = s / 8
    H, W = img.shape[:2]
    x0, x1 = int(np.floor(x + s - INSET * c)), int(np.floor(x + s + STRIP * c))
    y0, y1 = int(np.floor(y - 0.75 * c)), int(np.ceil(y + 1.5 * c))
    # ●가 조금이라도 보일 자리(중심 높이 범위 × 판 변~MAX_GAP)가 이미지 안에 없으면 "없음"을 말할 수 없다
    unseen = x + s + MAX_GAP * c > W - 1 or y + CENTER_Y[0] * c < 0 or y + CENTER_Y[1] * c > H - 1
    cut_t, cut_b = y0 < 0, y1 > H  # 띠가 위·아래로 잘림 (그쪽 경계에 걸린 덩어리는 잘린 ●일 수 있음)
    if x0 >= W or min(x1, W) - x0 < MIN_PX + 2:
        return None, "띠가 이미지 밖"
    x0, x1, y0, y1 = max(x0, 0), min(x1, W), max(y0, 0), min(y1, H)
    roi = img[y0:y1, x0:x1]
    gray = cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY).astype(np.float32)

    # 종이 밝기: 띠의 밝은 쪽. 잉크 밝기: 판 안 가장 어두운 쪽 (흑 기물·테두리)
    bx0, by0 = max(int(x), 0), max(int(y), 0)
    inside = cv2.cvtColor(img[by0:int(y + s), bx0:int(x + s)], cv2.COLOR_BGR2GRAY)
    if inside.size == 0:
        return None, "판 영역 없음"
    paper = float(np.percentile(gray, 90))
    ink = float(np.percentile(inside, 1))
    if paper - ink < MIN_CONTRAST:
        return None, "대비 부족"
    mask = (gray < (paper + ink) / 2).astype(np.uint8)
    wy0, wy1 = y + CENTER_Y[0] * c, y + CENTER_Y[1] * c  # 8랭크 옆 높이 (원본 좌표)
    rows = np.arange(y0, y1)
    in_rows = (rows >= wy0) & (rows <= wy1)

    n, lab, st, cen = cv2.connectedComponentsWithStats(mask, connectivity=8)
    found, doubts = [], []
    for k in range(1, n):
        bx, by, bw, bh, area = (int(v) for v in st[k])
        comp_full = lab == k
        if bx == 0 or by == 0 or bx + bw >= gray.shape[1] or by + bh >= gray.shape[0]:
            # 띠 경계에 걸림: 판 테두리·판 안 기물·잘린 그림 → 모양은 모름. 8랭크 옆에서 튀어나온 혹·띠 밖으로 이어짐만 본다
            if not comp_full[in_rows].any():
                continue
            if bx + bw >= gray.shape[1] or (cut_t and by == 0) or (cut_b and by + bh >= gray.shape[0]):
                doubts.append("띠·이미지 끝에 걸린 덩어리")
                continue
            if _bump(comp_full, in_rows, x0, x + s) > BUMP * c:
                doubts.append("테두리·기물에 붙은 혹")
            continue
        d = max(bw, bh)
        cx, cy = x0 + cen[k][0], y0 + cen[k][1]
        if not CENTER_Y[0] * c <= cy - y <= CENTER_Y[1] * c or cx <= x + s:
            continue
        gap = (x0 + bx) - (x + s)
        if gap < -MAX_INSIDE * c:
            continue
        if any(ox - c <= cx <= ox + os + c and oy - c <= cy <= oy + os + c for ox, oy, os in others):
            continue  # 다른 판 안·바로 옆
        comp = comp_full[by:by + bh, bx:bx + bw]
        checks = _disc_checks(comp, bw, bh, area)
        checks.append(bool(gray[comp_full].mean() <= paper - DARKNESS * (paper - ink)))
        bgr = roi[comp_full].astype(np.float32).mean(0)
        colourless = float(bgr.max() - bgr.min()) <= MAX_CHROMA
        if all(checks) and colourless and d >= MIN_PX and SIZE[0] * c <= d <= SIZE[1] * c:
            found.append(gap <= MAX_GAP * c)
        elif SIMILAR[0] * c <= d <= SIMILAR[1] * c and sum(checks) >= SIMILAR_PASS:
            doubts.append("●와 비슷한 덩어리")
    if not found and not doubts and _disc_elsewhere(img, board, others, paper, ink):
        doubts.append("판 둘레 다른 자리의 원")  # 다른 표기법(○/● 위치가 다른 책)일 수 있음 → 백으로 단정하지 않음
    if doubts:
        return None, doubts[0]
    if len(found) == 1:
        return ("b", "●") if found[0] else (None, "판에서 떨어진 원")
    if len(found) > 1:
        return None, "원이 둘 이상"
    if unseen:
        return None, "● 자리가 이미지 밖"
    if c < MIN_CELL_WHITE:
        return None, "칸이 작아 ● 없음을 확신할 수 없음"
    return "w", "● 없음"


def _disc_elsewhere(img: np.ndarray, board: tuple[float, float, float], others, paper: float, ink: float) -> bool:
    """판 둘레(바깥 ELSEWHERE칸)에 ●와 같은 원(크기·모양·진하기 모두 통과)이 8랭크 오른쪽 옆 말고 다른 자리에 있는가."""
    x, y, s = board
    c = s / 8
    H, W = img.shape[:2]
    x0, y0 = max(int(x - ELSEWHERE * c), 0), max(int(y - ELSEWHERE * c), 0)
    x1, y1 = min(int(x + s + ELSEWHERE * c), W), min(int(y + s + ELSEWHERE * c), H)
    roi = img[y0:y1, x0:x1]
    gray = cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY).astype(np.float32)
    mask = (gray < (paper + ink) / 2).astype(np.uint8)
    n, lab, st, cen = cv2.connectedComponentsWithStats(mask, connectivity=8)
    for k in range(1, n):
        bx, by, bw, bh, area = (int(v) for v in st[k])
        d = max(bw, bh)
        if d < MIN_PX or not SIZE[0] * c <= d <= SIZE[1] * c:
            continue
        cx, cy = x0 + cen[k][0], y0 + cen[k][1]
        if x < cx < x + s and y < cy < y + s:
            continue  # 판 안 (기물)
        if x + s < cx <= x + s + STRIP * c and CENTER_Y[0] * c <= cy - y <= CENTER_Y[1] * c:
            continue  # ● 띠 안 — read_turn이 따로 본다
        if any(ox - c <= cx <= ox + os + c and oy - c <= cy <= oy + os + c for ox, oy, os in others):
            continue
        comp_full = lab == k
        comp = comp_full[by:by + bh, bx:bx + bw]
        if all(_disc_checks(comp, bw, bh, area)) and gray[comp_full].mean() <= paper - DARKNESS * (paper - ink):
            return True
    return False


def find_marker(img: np.ndarray, board: tuple[float, float, float],
                others: list[tuple[float, float, float]] = ()) -> bool:
    """판 오른쪽 8랭크 옆에 ●(흑 차례)가 있다고 확신하는가."""
    return read_turn(img, board, others)[0] == "b"


def _bump(comp: np.ndarray, in_rows: np.ndarray, x0: int, edge: float) -> float:
    """경계에 걸린 덩어리(테두리·기물)가 8랭크 옆 줄에서 보통 줄보다 판 밖(edge 오른쪽)으로 더 나온 정도(px)."""
    has = comp.any(1)
    right = np.where(has, comp.shape[1] - 1 - np.argmax(comp[:, ::-1], 1), -1) + x0
    base = float(np.median(right[has]))
    win = right[in_rows & has]
    if win.size == 0:
        return 0.0
    top = float(win.max())
    return top - max(base, edge) if top > edge else 0.0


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
