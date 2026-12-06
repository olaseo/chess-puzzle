import json, sys, cv2, numpy as np
sys.path.insert(0, '.'); sys.path.insert(0, '../experiments')
import app.recognize as R
from recognizer_check import squares
truth = json.load(open('local/truth.json'))
for name, fx, q in [('x0.8', 0.8, 0), ('x0.65', 0.65, 0), ('x1.3', 1.3, 0), ('jpg60', 1.0, 60), ('x0.8+jpg70', 0.8, 70)]:
    tb = tw = 0; typ = {'A': [0, 0], 'B': [0, 0]}; wrongs = []
    for f, fens in truth.items():
        img = cv2.imread('local/' + f)
        if fx != 1: img = cv2.resize(img, None, fx=fx, fy=fx, interpolation=cv2.INTER_AREA if fx < 1 else cv2.INTER_CUBIC)
        if q: img = cv2.imdecode(cv2.imencode('.jpg', img, [cv2.IMWRITE_JPEG_QUALITY, q])[1], 1)
        rs = R.recognize_all(img, 'white')
        if len(rs) != len(fens): wrongs.append((f[-8:-4], 'boards', len(rs))); continue
        for i, (r, t) in enumerate(zip(rs, fens)):
            a, b = squares(r.placement), squares(t)
            w = [s for s in b if a[s] != b[s]]
            k = 'A' if f in ('20261207_064901.jpg', 'image.png') else 'B'
            typ[k][0] += 1; typ[k][1] += not w
            if w: wrongs.append((f[-8:-4], i, [f'{s}:{b[s]}->{a[s]}' for s in w][:4]))
    print(name, 'A', typ['A'], 'B', typ['B']); [print('   ', w) for w in wrongs if (len(sys.argv) < 2 or w[0] in sys.argv[1])]
