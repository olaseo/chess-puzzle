# 책 판 칸 크기(px)와 인식 오류의 관계 — "작은 책 판 안내" 기준값용 (docs/DECISIONS.md "작은 책 판 안내")
# recognizer/ 에서 실행: python3 ../experiments/book_check/eval_cellsize.py [결과.json]
#   책 이미지 4장(local/, tmp-images 브랜치)을 배율 0.4~2.0으로 줄이고 늘려(INTER_AREA/CUBIC) 판마다 칸 크기·틀린 칸 수를 잰다.
#   칸 크기 구간별로 판 수·완전 일치 판·틀린 칸 합·틀렸는데 불확실 표시 안 된 칸을 출력. 판 수가 기준과 다른 페이지는 뺀다(판 찾기 실패는 eval_perturb).
import json, sys, os, cv2
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import truth, compare, A_TYPE  # noqa: E402
import app.recognize as R  # noqa: E402

SCALES = [0.4, 0.45, 0.5, 0.55, 0.6, 0.65, 0.7, 0.75, 0.8, 0.9, 1.0, 1.2, 1.5, 2.0]
BUCKETS = [(0, 10), (10, 12), (12, 14), (14, 16), (16, 18), (18, 20), (20, 24), (24, 30), (30, 40), (40, 1000)]

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else None
    imgs = {f: cv2.imread('local/' + f) for f in truth}
    rows, skipped = [], []
    for sc in SCALES:
        for f, fens in truth.items():
            im = imgs[f] if sc == 1.0 else cv2.resize(imgs[f], None, fx=sc, fy=sc,
                                                       interpolation=cv2.INTER_AREA if sc < 1 else cv2.INTER_CUBIC)
            try:
                rs = R.recognize_all(im, 'white')
            except R.BoardNotFound:
                rs = []
            if len(rs) != len(fens):
                skipped.append((sc, f, len(rs), len(fens))); continue
            for i, r in enumerate(rs):
                w, o, p, pk, u, n, a, b = compare(f, i, r.placement, r.uncertain)
                rows.append({"scale": sc, "file": f, "i": i, "type": "A" if f in A_TYPE else "B", "book": r.book,
                             "cell": r.board[2] / 8, "wrong": len(w), "unflagged": u, "wrongs": [f"{s}:{b[s]}->{a[s]}" for s in w]})
        print(f"배율 {sc} 끝", file=sys.stderr, flush=True)
    print(f"판 {len(rows)} (책 경로 {sum(r['book'] for r in rows)}), 판 수 불일치로 뺀 페이지 {len(skipped)}: {skipped}")
    print(f"{'칸 px':>9} {'판':>4} {'완전 일치':>9} {'틀린 칸':>7} {'판당':>5} {'불확실 표시 없이 틀림':>12}  A형/B형 판")
    for lo, hi in BUCKETS:
        bs = [r for r in rows if lo <= r["cell"] < hi]
        if not bs: continue
        wr = sum(r["wrong"] for r in bs)
        print(f"{lo:>4}~{hi:<4} {len(bs):>4} {sum(r['wrong'] == 0 for r in bs):>9} {wr:>7} {wr / len(bs):>5.2f} {sum(r['unflagged'] for r in bs):>12}"
              f"  {sum(r['type'] == 'A' for r in bs)}/{sum(r['type'] == 'B' for r in bs)}")
    print("원본 칸 크기:", sorted({(r['file'][-8:-4], round(r['cell'], 1)) for r in rows if r['scale'] == 1.0}))
    if out: json.dump({"rows": rows, "skipped": skipped}, open(out, "w"), indent=1)
