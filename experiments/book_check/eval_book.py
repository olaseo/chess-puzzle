# 책 다이어그램 기준 포지션(local/truth.json, 눈으로 읽음)과 비교
import json, sys, cv2
sys.path.insert(0, '.'); sys.path.insert(0, '../experiments')
import app.recognize as R
from recognizer_check import squares
truth = json.load(open('local/truth.json'))
tb = tw = occ = pieces = pok = unf = 0
for f, fens in truth.items():
    img = cv2.imread('local/' + f)
    rs = R.recognize_all(img, 'white')
    assert len(rs) == len(fens), (f, len(rs))
    for i, (r, t) in enumerate(zip(rs, fens)):
        a, b = squares(r.placement), squares(t)
        wrong = [s for s in b if a[s] != b[s]]
        tb += 1; tw += not wrong
        occ += sum((a[s] != '.') == (b[s] != '.') for s in b)
        pieces += sum(b[s] != '.' for s in b); pok += sum(b[s] != '.' and a[s] == b[s] for s in b)
        unf += sum(s not in r.uncertain for s in wrong)
        if wrong: print(f[-8:-4], i, len(wrong), [f'{s}:{b[s]}->{a[s]}' for s in wrong][:8])
print(f'판 {tb}: 완전 일치 {tw}, 빈칸/기물 구분 {occ}/{tb*64}, 기물 정확 {pok}/{pieces}, 틀린 칸 중 불확실 표시 안 됨 {unf}')
