"""인식 서버(recognizer/app/recognize.py) 정확도 검증: 실제 퍼즐 포지션을 여러 모양의 화면 캡쳐로 렌더해 맞히는지 본다.

- 포지션: experiments/data/lichess_*_sample.json 의 FEN 배치 (Lichess 퍼즐 DB, CC0)
- 렌더: recognizer/tools/render.html (cm-chessboard + cburnett 기물 — Lichess 기본 기물과 같은 그림)
- 변형: 판 크기, 방향(흑 시점), 판 색 7종, 좌표 표시, 테두리(none/thin/frame), 마지막 수 하이라이트,
        JPEG 압축, 축소(고해상도 캡쳐를 줄여 올림), 큰 화면 안에 판이 들어 있는 캡쳐(주변에 UI 흉내)
- 지표: 판 전체 정확(배치 일치), 칸 정확도, 방향 자동 판단, 틀린 칸이 모두 "불확실"로 표시됐는지,
        차례 채움(책 ● 표시 오탐 — 화면 캡쳐에서는 항상 0이어야 함)

사용 (저장소 루트에서, 정적 서버 필요):
  python3 -m http.server 8765 --bind 127.0.0.1 &
  python3 experiments/recognizer_check.py [개수=200] [작업폴더=/tmp/reccheck] [seed=20261206]
node·playwright 필요 (NODE_PATH에 전역 node_modules).
"""
import json, os, random, subprocess, sys, time
from pathlib import Path

import cv2
import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "recognizer"))
from app.recognize import recognize, BoardNotFound  # noqa: E402

CSS = ["default", "green", "blue", "chess-club", "black-and-white", "default-contrast", "chessboard-js"]
SIZES = [200, 256, 333, 400, 480, 517, 640, 800]


def placements():
    out = []
    for f in ("lichess_pin_sample.json", "lichess_mate_sample.json"):
        for group in json.load(open(ROOT / "experiments/data" / f)).values():
            out += [p["FEN"].split()[0] for p in group]
    return sorted(set(out))


def squares(pl):
    rows = ["".join(c if not c.isdigit() else "." * int(c) for c in r) for r in pl.split("/")]
    return {"abcdefgh"[f] + str(8 - r): rows[r][f] for r in range(8) for f in range(8)}


def post(img, v, rng):
    if v["embed"]:  # 큰 화면 캡쳐: 배경 + 사각형·글자 몇 개 + 판
        H, W = rng.randint(img.shape[0] + 60, img.shape[0] + 400), rng.randint(img.shape[1] + 200, img.shape[1] + 900)
        canvas = np.full((H, W, 3), rng.choice([(245, 245, 245), (40, 40, 40), (230, 235, 240)]), np.uint8)
        for _ in range(6):
            x, y = rng.randint(0, W - 50), rng.randint(0, H - 20)
            cv2.rectangle(canvas, (x, y), (x + rng.randint(30, 200), y + rng.randint(15, 60)),
                          tuple(rng.randint(0, 255) for _ in range(3)), -1)
            cv2.putText(canvas, "Move 23. Nf3", (rng.randint(0, W - 150), rng.randint(20, H)),
                        cv2.FONT_HERSHEY_SIMPLEX, 0.6, (90, 90, 90), 1)
        ox, oy = rng.randint(0, W - img.shape[1]), rng.randint(0, H - img.shape[0])
        canvas[oy:oy + img.shape[0], ox:ox + img.shape[1]] = img
        img = canvas
    if v["scale"] != 1:
        img = cv2.resize(img, None, fx=v["scale"], fy=v["scale"], interpolation=cv2.INTER_AREA)
    if v["jpeg"]:
        ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, v["jpeg"]])
        img = cv2.imdecode(buf, cv2.IMREAD_COLOR)
    return img


def main():
    n = int(sys.argv[1]) if len(sys.argv) > 1 else 200
    work = Path(sys.argv[2] if len(sys.argv) > 2 else "/tmp/reccheck"); work.mkdir(parents=True, exist_ok=True)
    rng = random.Random(int(sys.argv[3]) if len(sys.argv) > 3 else 20261206)
    allp = placements()
    pls = rng.sample(allp, min(n, len(allp))) + rng.choices(allp, k=max(0, n - len(allp)))  # 모자라면 다른 모양으로 재사용
    cases, jobs = [], []
    for i, pl in enumerate(pls):
        sq = [f + r for f in "abcdefgh" for r in "12345678"]
        v = {"placement": pl, "size": rng.choice(SIZES), "orient": rng.choice(["white", "black"]),
             "css": rng.choice(CSS), "coords": rng.random() < 0.7, "border": rng.choice(["none", "none", "thin", "frame"]),
             "markers": rng.sample(sq, 2) if rng.random() < 0.6 else [],
             "embed": rng.random() < 0.4, "scale": rng.choice([1, 1, 0.75, 0.6]),
             "jpeg": rng.choice([0, 0, 85, 70])}
        v["out"] = str(work / f"{i:03d}.png")
        cases.append(v)
        jobs.append({"out": v["out"], "query": f"fen={pl}&size={v['size']}&orient={v['orient']}&css={v['css']}"
                     f"&coords={int(v['coords'])}&border={v['border']}&markers={','.join(v['markers'])}"})
    json.dump(jobs, open(work / "jobs.json", "w"))
    env = dict(os.environ, NODE_PATH=subprocess.check_output(["npm", "root", "-g"], text=True).strip())
    subprocess.run(["node", str(ROOT / "recognizer/tools/render.cjs"), str(work / "jobs.json")], check=True, env=env)

    res, t0 = [], time.time()
    for v in cases:
        img = post(cv2.imread(v["out"]), v, rng)
        cv2.imwrite(v["out"].replace(".png", "_in.png"), img)
        r = {"case": Path(v["out"]).name, **{k: v[k] for k in ("size", "orient", "css", "border", "coords", "embed", "scale", "jpeg")}}
        t = time.time()
        try:
            auto = recognize(img)
            fixed = recognize(img, v["orient"])  # 방향을 사용자가 알려준 경우 (칸 정확도만 보기)
        except BoardNotFound as e:
            r.update(found=False, error=str(e)); res.append(r); continue
        r["ms"] = round((time.time() - t) * 500)  # 두 번 돌렸으므로 반
        truth = squares(v["placement"])
        got = squares(fixed.placement)
        wrong = sorted(s for s in truth if truth[s] != got[s])
        r.update(found=True, exact=not wrong, wrong=wrong, wrongDetail=[f"{s}:{truth[s]}->{got[s]}" for s in wrong],
                 unflagged=[s for s in wrong if s not in fixed.uncertain], uncertain=len(fixed.uncertain),
                 orientOk=auto.flipped == (v["orient"] == "black"),
                 turnFilled=auto.turn is not None or fixed.turn is not None)  # 화면 캡쳐는 차례 표시를 읽으면 안 됨 (오탐)
        res.append(r)
    json.dump(res, open(work / "results.json", "w"), indent=1)
    summarize(res)


def summarize(res):
    n = len(res); found = [r for r in res if r["found"]]
    exact = sum(r["exact"] for r in found)
    sq_wrong = sum(len(r["wrong"]) for r in found)
    print(f"이미지 {n}: 판 찾음 {len(found)}, 배치 완전 일치 {exact} ({exact / n:.1%}), "
          f"칸 오류 {sq_wrong}/{len(found) * 64} ({1 - sq_wrong / max(1, len(found) * 64):.2%} 정확), "
          f"방향 자동 판단 {sum(r['orientOk'] for r in found)}/{len(found)}, "
          f"틀린 칸 중 불확실 표시 안 된 것 {sum(len(r['unflagged']) for r in found)}, "
          f"불확실 표시 평균 {sum(r['uncertain'] for r in found) / max(1, len(found)):.2f}칸, "
          f"평균 {sum(r['ms'] for r in found) / max(1, len(found)):.0f}ms, "
          f"차례 채움(오탐) {sum(r.get('turnFilled', False) for r in found)}")
    for key in ("css", "size", "border", "embed", "scale", "jpeg"):
        groups = {}
        for r in res:
            g = groups.setdefault(r[key], [0, 0]); g[0] += 1; g[1] += bool(r.get("exact"))
        print(f"  {key}: " + ", ".join(f"{k}={v[1]}/{v[0]}" for k, v in sorted(groups.items(), key=lambda t: str(t[0]))))
    for r in res:
        if not r.get("exact"):
            print("  실패", r["case"], {k: r[k] for k in ("size", "css", "border", "embed", "scale", "jpeg")},
                  r.get("error") or r["wrongDetail"][:6])


if __name__ == "__main__":
    main()
