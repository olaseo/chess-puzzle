"""책 판 옆 ● → 흑 차례 판정을 turn_truth.json과 비교 (원본 + eval_perturb와 같은 변형 15종).

recognizer/ 에서 실행:
    python3 ../experiments/book_check/eval_turn.py [변형 이름 ...]      # 기본: 16가지 전부, 방향 auto(화면과 같음)
    ORIENT=white python3 ../experiments/book_check/eval_turn.py          # 방향을 흰 쪽 아래로 고정

출력 줄: 변형, 찾음(● 있는 판 중 turn="b"), 오탐(● 없는 판인데 turn="b"), 판 수 불일치 페이지, 뒤집힘으로 읽힌 판 수, 걸린 시간.
판 수가 정답과 다른 페이지는 판 대응을 알 수 없어 세지 않고 따로 표시한다.
"""
import json, os, sys, time
import cv2
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import truth  # noqa: E402
from eval_perturb import VARIANTS  # noqa: E402
import app.recognize as R  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
turn_truth = {k: v for k, v in json.load(open(os.path.join(HERE, 'turn_truth.json'))).items() if not k.startswith('_')}
orient = os.environ.get('ORIENT', 'auto')
names = sys.argv[1:] or list(VARIANTS)
imgs = {f: cv2.imread('local/' + f) for f in truth}
print(f'방향 {orient}')
print(f'{"변형":18} {"찾음":>7} {"오탐":>7} {"판 수 불일치":>10} {"뒤집힘":>6} {"초":>6}')
tot = [0, 0, 0, 0]
for name in names:
    t0 = time.time()
    hit = pos = fp = neg = flipped = 0; bad = []; misses = []
    for f, truths in turn_truth.items():
        try:
            rs = R.recognize_all(VARIANTS[name](imgs[f]), orient)
        except R.BoardNotFound:
            rs = []
        if len(rs) != len(truths):
            bad.append(f'{f[-8:-4]}({len(rs)}/{len(truths)})'); continue
        for i, (r, t) in enumerate(zip(rs, truths)):
            flipped += r.flipped
            if t == 'b':
                pos += 1; hit += r.turn == 'b'
                if r.turn != 'b': misses.append(f'{f[-8:-4]}#{i}' + ('(flipped)' if r.flipped else ''))
            else:
                neg += 1; fp += r.turn == 'b'
                if r.turn == 'b': misses.append(f'오탐 {f[-8:-4]}#{i}')
    tot[0] += hit; tot[1] += pos; tot[2] += fp; tot[3] += neg
    print(f'{name:18} {hit:>3}/{pos:<3} {fp:>3}/{neg:<3} {",".join(bad) or "-":>10} {flipped:>6} {time.time() - t0:6.1f}'
          + (f'   {" ".join(misses)}' if misses else ''), flush=True)
print(f'합계: 찾음 {tot[0]}/{tot[1]}, 오탐 {tot[2]}/{tot[3]}')
