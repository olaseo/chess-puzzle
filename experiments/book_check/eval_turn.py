"""책 판 옆 ● → 차례 판정(● = 흑 "b", ● 없음 = 백 "w", 애매 = null)을 turn_truth.json과 비교 (원본 + eval_perturb와 같은 변형 15종).

recognizer/ 에서 실행:
    python3 ../experiments/book_check/eval_turn.py [변형 이름 ...]      # 기본: 16가지 전부, 방향 auto(화면과 같음)
    ORIENT=white python3 ../experiments/book_check/eval_turn.py          # 방향을 흰 쪽 아래로 고정

정답: turn_truth.json의 "b" = 흑, null = ● 없음 = 백 (사용자 결정 2026-12-08).
출력 줄: 변형, 흑 판(b→b / b→w / b→null), 백 판(w→w / w→b / w→null), 판 수 불일치 페이지, 걸린 시간, 그리고 틀림·null 판의 이유.
**b→w·w→b가 틀린 차례(채점 전체가 틀어짐) — 0이어야 함.** null은 사용자가 고르는 것(놓침, 안전).
판 수가 정답과 다른 페이지는 판 대응을 알 수 없어 세지 않고 따로 표시한다.
"""
import json, os, sys, time
from collections import Counter
import cv2
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import truth  # noqa: E402
from eval_perturb import VARIANTS  # noqa: E402
import app.recognize as R  # noqa: E402
from app import turn as T  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
turn_truth = {k: [t or 'w' for t in v] for k, v in json.load(open(os.path.join(HERE, 'turn_truth.json'))).items()
              if not k.startswith('_')}
orient = os.environ.get('ORIENT', 'auto')
names = sys.argv[1:] or list(VARIANTS)
imgs = {f: cv2.imread('local/' + f) for f in truth}
print(f'방향 {orient}')
print(f'{"변형":18} {"흑: b/w/null":>13} {"백: w/b/null":>13} {"판 수 불일치":>10} {"초":>6}')
total = Counter()
for name in names:
    t0 = time.time()
    cnt = Counter(); bad = []; notes = []
    for f, truths in turn_truth.items():
        img = VARIANTS[name](imgs[f])
        try:
            rs = R.recognize_all(img, orient)
        except R.BoardNotFound:
            rs = []
        if len(rs) != len(truths):
            bad.append(f'{f[-8:-4]}({len(rs)}/{len(truths)})'); continue
        boards = [tuple(map(float, r.board)) for r in rs]
        for i, (r, t) in enumerate(zip(rs, truths)):
            got = r.turn or 'null'
            cnt[(t, got)] += 1
            if got != t:
                if r.flipped:
                    why = '뒤집힘'
                else:
                    why = T.read_turn(img, boards[i], [b for j, b in enumerate(boards) if j != i])[1]
                    if got == 'null' and why in ('●', '● 없음'):
                        why = '책 경로 아님'
                notes.append(f'{f[-8:-4]}#{i} {t}→{got}({why})')
    total.update(cnt)
    print(f'{name:18} {cnt["b", "b"]:>3}/{cnt["b", "w"]}/{cnt["b", "null"]:<5} {cnt["w", "w"]:>5}/{cnt["w", "b"]}/{cnt["w", "null"]:<5}'
          f' {",".join(bad) or "-":>10} {time.time() - t0:6.1f}' + (f'   {"; ".join(notes)}' if notes else ''), flush=True)
pos = sum(v for (t, _), v in total.items() if t == 'b'); neg = sum(v for (t, _), v in total.items() if t == 'w')
print(f'합계: 흑 {total["b", "b"]}/{pos} (→백 {total["b", "w"]}, null {total["b", "null"]}), '
      f'백 {total["w", "w"]}/{neg} (→흑 {total["w", "b"]}, null {total["w", "null"]}). 틀린 차례 {total["b", "w"] + total["w", "b"]}')
