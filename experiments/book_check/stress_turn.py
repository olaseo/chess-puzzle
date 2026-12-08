"""● 판정 스트레스 시험: 책 페이지의 진짜 ●를 지우고, 모든 판(23개) 옆에 조건을 바꾼 ●를 그려 read_turn 결과를 센다.

목적: "● 없음 = 백"을 쓰므로 **●가 있는데 "w"가 나오는 조건**(틀린 차례)이 어디부터인지 본다. null(비움)은 안전.
한 번에 한 조건만 바꾼다 (기준: 지름 0.45칸, 틈 0.18칸, 중심 높이 0.45칸, 잉크 진하기 1.0, 흐림 없음).
마지막 줄 "그리지 않음"은 ●를 지운 판(모두 ● 없음 = "w"가 정답). "← ●가 있는데 백" 뒤는 페이지별 개수
(4901·image = A형·컬러, 숫자 없음 / 4919·4926 = B형, ● 자리에 랭크 숫자 — 그린 ●가 숫자와 겹칠 수 있음).

recognizer/ 에서 실행: python3 ../experiments/book_check/stress_turn.py   (책 이미지 recognizer/local/ 필요, 약 1분)
판 위치는 recognize.find_boards로 찾고, 책 경로·방향 판단은 거치지 않는다(read_turn만 직접 부름).
"""
import json, os, sys
from collections import Counter
import cv2
import numpy as np
sys.path.insert(0, '.')
import app.recognize as R  # noqa: E402
from app import turn as T  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
tt = {k: v for k, v in json.load(open(os.path.join(HERE, 'turn_truth.json'))).items() if not k.startswith('_')}
BASE = dict(d=0.45, gap=0.18, row=0.45, alpha=1.0, blur=0.0)
GRID = {
    'd': [0.15, 0.2, 0.25, 0.3, 0.35, 0.6, 0.75, 0.9, 1.1],
    'gap': [-0.1, -0.05, 0.0, 0.05, 0.1, 0.3, 0.5, 0.6, 0.7, 0.9, 1.2, 1.6, 2.2],
    'row': [-0.6, -0.3, 0.0, 0.9, 1.1, 1.5, 2.5, 3.5, 6.5, 7.5],
    'alpha': [0.8, 0.6, 0.5, 0.4, 0.3, 0.2],
    'blur': [0.7, 1.2, 2.0, 3.0],
}


def erase_markers(img, boards, truths):
    """진짜 ●를 종이색으로 지운다 (turn_truth "b"인 판의 오른쪽 8랭크 옆)."""
    out = img.copy()
    for (x, y, s), t in zip(boards, truths):
        if t != 'b':
            continue
        c = s / 8
        x0, x1, y0, y1 = int(x + s + 2), int(x + s + 0.9 * c), int(y - 0.3 * c), int(y + 1.2 * c)
        paper = np.percentile(out[y0:y1, x0:x1].reshape(-1, 3), 90, axis=0)
        out[y0:y1, x0:x1] = paper
    return out


def paint(img, board, d, gap, row, alpha, blur, ink):
    x, y, s = board
    c = s / 8
    cx, cy, r = x + s + gap * c + d * c / 2, y + row * c, d * c / 2
    layer = np.zeros(img.shape[:2], np.float32)
    cv2.circle(layer, (round(cx * 8), round(cy * 8)), max(1, round(r * 8)), 1.0, -1, cv2.LINE_AA, 3)
    if blur:
        layer = cv2.GaussianBlur(layer, (0, 0), blur * c / 24.5)  # 원본 A형 칸 24.5px 기준 흐림
    a = (alpha * layer)[..., None]
    return (img * (1 - a) + ink * a).astype(np.uint8)


pages = {}
for f, truths in tt.items():
    img = cv2.imread('local/' + f)
    boards = R.find_boards(img)
    assert len(boards) == len(truths), f
    clean = erase_markers(img, boards, truths)
    pages[f] = (clean, boards)

rows_out = []


def run(label, params):
    cnt = Counter(); wpages = Counter()
    for f, (clean, boards) in pages.items():
        for i, b in enumerate(boards):
            others = [o for j, o in enumerate(boards) if j != i]
            g = cv2.cvtColor(clean, cv2.COLOR_BGR2GRAY)
            x, y, s = b
            ink = float(np.percentile(g[int(y):int(y + s), int(x):int(x + s)], 1))
            img = clean if params is None else paint(clean, b, ink=ink, **params)
            got = T.read_turn(img, b, others)[0] or 'null'
            cnt[got] += 1
            if got == 'w' and params is not None:
                wpages[f[-8:-4]] += 1
    n = sum(cnt.values())
    line = f'{label:22} b {cnt["b"]:>2}/{n}  w {cnt["w"]:>2}  null {cnt["null"]:>2}'
    if params is not None and cnt['w']:
        line += '   ← ●가 있는데 백 ' + ' '.join(f'{k}:{v}' for k, v in sorted(wpages.items()))
    print(line, flush=True)


run('기준 (●)', BASE)
for k, vals in GRID.items():
    for v in vals:
        run(f'{k}={v}', {**BASE, k: v})
# 작은 ●를 랭크 숫자 옆(겹치지 않게, 틈 0.55칸)에 — B형에서 실제로 찍힐 만한 자리
for d in (0.15, 0.2, 0.25, 0.3):
    run(f'd={d},gap=0.55', {**BASE, 'd': d, 'gap': 0.55})
run('그리지 않음 (●없음)', None)
