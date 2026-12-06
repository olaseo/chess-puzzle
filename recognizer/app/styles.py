"""책·PDF 다이어그램용 "스타일 보정": 정답 배치를 아는 판에서 칸 그림을 예시로 모아 두고,
새 칸을 가장 비슷한 예시로 분류한다 (docs/DECISIONS.md "책 다이어그램 인식").

cburnett 템플릿 합성(recognize.classify)과 다른 점
- 책마다 기물 글꼴·인쇄 상태(흑 킹이 흰색처럼 찍힘, 색 번짐)가 달라 미리 만든 템플릿이 맞지 않는다
  → 그 책의 판 하나(+ 사용자가 확인한 배치)로 예시를 만든다.
- 사진·스캔은 판마다 밝기가 달라 판마다 밝은 칸=1, 어두운 칸=0으로 맞춘 흑백으로 비교한다.
- 빗금·점무늬가 비교를 흔들지 않게 칸을 NE×NE로 줄여(무늬가 평균됨) 비교한다.
"""
from __future__ import annotations

from dataclasses import dataclass, field

import cv2
import numpy as np

NE = 32  # 비교 해상도 (칸 한 변)
SHIFT = 2  # 정렬 오차 허용 (px, NE 기준)
MASK_T = 0.25  # 예시에서 기물로 보는 밝기 차 (정규화 단위)


@dataclass
class Exemplar:
    label: str  # '' = 빈 칸, 그 밖에는 FEN 기물 문자
    dark: bool  # 어두운 칸인지 (화면 (행+열) 홀수)
    img: np.ndarray  # NE×NE 정규화 흑백
    mask: np.ndarray  # 기물 부분 (bool)


@dataclass
class Style:
    exemplars: list[Exemplar] = field(default_factory=list)

    def labels(self) -> set[str]:
        return {e.label for e in self.exemplars}


HATCH_SIGMA = 1.2  # 무늬를 지우는 흐림 (원본 픽셀 기준 sigma). 빗금·점무늬 간격이 보통 2~4px


def normalize_board(board: np.ndarray, cell_px: float) -> list[list[np.ndarray]]:
    """8NE×8NE BGR float 판 → 칸별 정규화 흑백 (밝은 칸 배경=1, 어두운 칸 배경=0).
    cell_px = 원본에서 칸 한 변 픽셀 수. 원본 기준 HATCH_SIGMA만큼 흐려 빗금·점무늬를 고른 회색으로."""
    raw = cv2.cvtColor(board.astype(np.float32), cv2.COLOR_BGR2GRAY)
    # 밝기 기준은 흐리기 전에 잰다 (흐리면 이웃 칸 색이 칸 테두리로 번져 배경을 잘못 잼)
    bgs = np.array([[_bg(raw[r * NE:(r + 1) * NE, c * NE:(c + 1) * NE]) for c in range(8)] for r in range(8)])
    gray = cv2.GaussianBlur(raw, (0, 0), HATCH_SIGMA * NE / cell_px)
    cells = [[gray[r * NE:(r + 1) * NE, c * NE:(c + 1) * NE] for c in range(8)] for r in range(8)]
    dark = (np.add.outer(np.arange(8), np.arange(8)) % 2).astype(bool)
    lo, hi = float(np.median(bgs[dark])), float(np.median(bgs[~dark]))
    span = max(hi - lo, 20.0)  # 판 색 차가 거의 없으면 나눗셈이 폭주하지 않게
    return [[np.clip((cells[r][c] - lo) / span, -0.5, 1.5) for c in range(8)] for r in range(8)]


def _bg(cell: np.ndarray) -> float:
    n = cell.shape[0]
    a, b = max(1, n // 32), max(2, n * 3 // 32)  # recognize.RING(2~6/64)과 같은 비율의 띠
    inner = cell[a:n - a, a:n - a]
    w = b - a
    ring = np.concatenate([inner[:w].ravel(), inner[-w:].ravel(), inner[:, :w].ravel(), inner[:, -w:].ravel()])
    return float(np.median(ring))


def learn(style: Style, cells: list[list[np.ndarray]], placement: str) -> int:
    """정규화된 칸(화면 기준, 흰 쪽 아래)과 그 배치로 예시를 추가. 추가한 개수를 돌려줌."""
    rows = ["".join(ch if not ch.isdigit() else "." * int(ch) for ch in r) for r in placement.split("/")]
    added = 0
    for r in range(8):
        for c in range(8):
            label = "" if rows[r][c] == "." else rows[r][c]
            img = cells[r][c]
            bg = 0.0 if (r + c) % 2 else 1.0  # 정규화 기준값 = 칸 색 배경
            mask = cv2.dilate((np.abs(img - bg) > MASK_T).astype(np.uint8), np.ones((3, 3), np.uint8)) > 0
            style.exemplars.append(Exemplar(label, (r + c) % 2 == 1, img, mask))
            added += 1
    return added


def _distance(cell: np.ndarray, cell_bg: float, ex: Exemplar) -> float:
    """기물 부분은 예시 그림과, 나머지는 이 칸의 배경과 비교 (작은 정렬 오차 허용).
    같은 색 칸 예시가 없어도(예: 어두운 칸 위 흰 비숍) 기물 모양으로 비교할 수 있게."""
    best = np.inf
    pad = SHIFT
    padded = cv2.copyMakeBorder(cell, pad, pad, pad, pad, cv2.BORDER_REPLICATE)
    for dy in range(-pad, pad + 1):
        for dx in range(-pad, pad + 1):
            c = padded[pad + dy:pad + dy + NE, pad + dx:pad + dx + NE]
            on = np.abs(c - ex.img)[ex.mask]
            off = np.abs(c - cell_bg)[~ex.mask]
            d = (on.sum() + off.sum()) / (NE * NE)
            best = min(best, d)
    return float(best)


def classify(style: Style, cell: np.ndarray, dark: bool) -> tuple[str, float]:
    """칸 하나 → (기물 문자 또는 '', 확신도). 같은 색 칸 예시가 있으면 그것만, 없으면 다른 색 칸 예시도 씀."""
    cell_bg = 0.0 if dark else 1.0  # 정규화 기준값 (칸마다 재면 흐림 때문에 테두리가 오염됨)
    per_label: dict[str, float] = {}
    same = [e for e in style.exemplars if e.dark == dark]
    labels_same = {e.label for e in same}
    for e in style.exemplars:
        if e.dark != dark and e.label in labels_same:
            continue
        d = _distance(cell, cell_bg, e)
        if d < per_label.get(e.label, np.inf):
            per_label[e.label] = d
    ranked = sorted(per_label.items(), key=lambda t: t[1])
    if len(ranked) == 1:
        return ranked[0][0], 1.0
    (p1, e1), (_, e2) = ranked[0], ranked[1]
    return p1, (e2 - e1) / e2 if e2 > 0 else 1.0
