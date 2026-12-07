# 같은 페이지를 변형(축소·확대·압축·밝기)해 다시 측정 — 기준값 과적합 확인용
# recognizer/ 에서 실행: python3 ../experiments/book_check/eval_perturb.py [파일이름 일부 → 그 파일의 틀린 판 출력]
import sys, os, cv2, numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import truth, compare, A_TYPE  # noqa: E402
import app.recognize as R  # noqa: E402


def resize(img, fx):
    return cv2.resize(img, None, fx=fx, fy=fx, interpolation=cv2.INTER_AREA if fx < 1 else cv2.INTER_CUBIC)


def jpeg(img, q):
    return cv2.imdecode(cv2.imencode('.jpg', img, [cv2.IMWRITE_JPEG_QUALITY, q])[1], 1)


def gamma(img, g):  # g>1 어둡게(중간톤), g<1 밝게
    lut = (255 * (np.arange(256) / 255) ** g).astype(np.uint8)
    return cv2.LUT(img, lut)


def contrast(img, k):  # 회색 128 기준 대비 k배 (k<1 = 흐린 인쇄·스캔)
    return np.clip((img.astype(np.float32) - 128) * k + 128, 0, 255).astype(np.uint8)


VARIANTS = {
    'orig': lambda im: im,
    'x0.8': lambda im: resize(im, 0.8), 'x0.65': lambda im: resize(im, 0.65), 'x0.5': lambda im: resize(im, 0.5),
    'x1.2': lambda im: resize(im, 1.2), 'x1.3': lambda im: resize(im, 1.3), 'x1.5': lambda im: resize(im, 1.5),
    'x2.0': lambda im: resize(im, 2.0),
    'jpg70': lambda im: jpeg(im, 70), 'jpg60': lambda im: jpeg(im, 60), 'jpg45': lambda im: jpeg(im, 45),
    'x0.8+jpg70': lambda im: jpeg(resize(im, 0.8), 70),
    'dark(g1.6)': lambda im: gamma(im, 1.6), 'light(g0.6)': lambda im: gamma(im, 0.6),
    'lowcontrast(0.6)': lambda im: contrast(im, 0.6),
}

if __name__ == '__main__':
    only = sys.argv[1] if len(sys.argv) > 1 else None
    names = [a for a in sys.argv[2:]] or list(VARIANTS)
    imgs = {f: cv2.imread('local/' + f) for f in truth}
    print(f'{"변형":18} {"A형 일치":>8} {"B형 일치":>8} {"판 찾기":>8} {"기물 정확":>10}')
    for name in names:
        typ = {'A': [0, 0], 'B': [0, 0]}; found = total = pieces = pok = 0; wrongs = []
        for f, fens in truth.items():
            try:
                rs = R.recognize_all(VARIANTS[name](imgs[f]), 'white')
            except R.BoardNotFound:
                rs = []
            total += len(fens); k = 'A' if f in A_TYPE else 'B'
            typ[k][1] += len(fens)
            if len(rs) != len(fens):
                wrongs.append((f[-8:-4], 'boards', len(rs), len(fens))); continue
            found += len(rs)
            for i, r in enumerate(rs):
                w, o, p, pk, u, n, a, b = compare(f, i, r.placement, r.uncertain)
                typ[k][0] += not w; pieces += p; pok += pk
                if w: wrongs.append((f[-8:-4], i, [f'{s}:{b[s]}->{a[s]}' for s in w][:5]))
        print(f'{name:18} {typ["A"][0]:>4}/{typ["A"][1]:<3} {typ["B"][0]:>4}/{typ["B"][1]:<3} {found:>4}/{total:<3} {pok:>5}/{pieces}', flush=True)
        for w in wrongs:
            if only is None or (only != '-' and w[0] in only): print('    ', w)
