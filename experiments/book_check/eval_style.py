# 책 스타일 보정 평가: 같은 책에서 판 k개로 배우고 나머지 판을 읽는다 (배울 판을 돌아가며)
import json, sys, time, itertools, random
import cv2, numpy as np
sys.path.insert(0, '.'); sys.path.insert(0, '../experiments')
import app.recognize as R, app.styles as S
truth = json.load(open('local/truth.json'))
BOOKS = {'A(점무늬)': ['20261207_064901.jpg', 'image.png'], 'B(빗금)': ['20261207_064919.jpg', '20261207_064926.jpg']}
k = sys.argv[1] if len(sys.argv) > 1 else '1'
def rows(p): return ["".join(ch if not ch.isdigit() else "." * int(ch) for ch in r) for r in p.split("/")]
for book, files in BOOKS.items():
    boards = []
    for f in files:
        img = cv2.imread('local/' + f)
        for b, t in zip(R.find_boards(img), truth[f]):
            boards.append((S.normalize_board(R._warp_board(img, *b, S.NE), b[2] / 8), t, f'{f[-8:-4]}#{len(boards)}'))
    if k == 'loo':
        combos = [tuple(i for i in range(len(boards)) if i != j) for j in range(len(boards))]
    else:
        combos = list(itertools.combinations(range(len(boards)), int(k)))
        random.Random(0).shuffle(combos); combos = combos[:8]
    tot = ok = sq = sqok = pc = pcok = unf = 0; t0 = time.time(); worst = []
    for cal in combos:
        st = S.Style()
        for i in cal: S.learn(st, boards[i][0], boards[i][1])
        for j, (cells, t, name) in enumerate(boards):
            if j in cal: continue
            tr = rows(t); wrong = 0
            for r in range(8):
                for c in range(8):
                    p, conf = S.classify(st, cells[r][c], (r + c) % 2 == 1)
                    want = '' if tr[r][c] == '.' else tr[r][c]
                    sq += 1; sqok += p == want; pc += want != ''; pcok += want != '' and p == want
                    if p != want:
                        wrong += 1; unf += conf >= R.UNCERTAIN_MARGIN
            tot += 1; ok += wrong == 0
            worst.append((wrong, name, cal))
    print(f'{book} 판 {k}개로 배움 ×{len(combos)}: 판 완전 일치 {ok}/{tot}, 칸 {sqok}/{sq}, 기물 {pcok}/{pc}, '
          f'틀린 칸 중 불확실 표시 안 됨 {unf}, {time.time()-t0:.0f}s  최악 {sorted(worst)[-3:]}')
