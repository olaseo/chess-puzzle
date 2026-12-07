# 책 다이어그램 기준 포지션과 비교 (recognizer/ 에서 실행: python3 ../experiments/book_check/eval_book.py)
import sys, os, cv2
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import truth, compare  # noqa: E402
import app.recognize as R  # noqa: E402
tb = tw = occ = cells = pieces = pok = unf = 0
for f, fens in truth.items():
    rs = R.recognize_all(cv2.imread('local/' + f), 'white')
    assert len(rs) == len(fens), (f, len(rs))
    for i, r in enumerate(rs):
        wrong, o, p, pk, u, n, a, b = compare(f, i, r.placement, r.uncertain)
        tb += 1; tw += not wrong; occ += o; cells += n; pieces += p; pok += pk; unf += u
        if wrong: print(f[-8:-4], i, len(wrong), [f'{s}:{b[s]}->{a[s]}' for s in wrong][:8])
print(f'판 {tb}: 완전 일치 {tw}, 빈칸/기물 구분 {occ}/{cells}, 기물 정확 {pok}/{pieces}, 틀린 칸 중 불확실 표시 안 됨 {unf}')
