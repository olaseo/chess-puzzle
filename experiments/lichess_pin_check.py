"""Lichess 실제 퍼즐(CC0)로 PIN 감지를 검증한다. 서버를 먼저 띄울 것 (cd backend && ./gradlew bootRun).

입력: {"pin": [CSV 행...], "control": [CSV 행...]} — experiments/data/lichess_pin_sample.json
  - FEN은 상대 첫 수(Moves[0]) 전 포지션. 내 수 = Moves[1], Moves[3], ...
  - 각 내 수를 서버에 theme=PIN으로 채점해 themesFound·verdict를 기록 (goal은 서버 추정)

Lichess pin 태그(lichess-puzzler tagger/cook.py)와 우리 PIN은 정의가 다르다:
  - Lichess: 내 수 뒤 포지션에 "킹에 묶인" 상대 기물이 있고 그 핀이 공격·탈출을 막음. 이미 있던 핀도 포함
  - 우리: 둔 수가 새로 만든 핀. 뒤가 킹(절대) 또는 더 비싼 기물(상대)
그래서 불일치를 유형으로 나눈다. 유형 분류용으로 아래 pins()가 같은 줄 계산을 Python으로 따로 한다
(서버 감지와 독립 구현 → 서버 결과와 교차 확인도 겸함. 진단 전용, 채점에는 안 씀).

사용: python3 experiments/lichess_pin_check.py experiments/data/lichess_pin_sample.json [결과.json]
"""
import os, subprocess, json, urllib.request, urllib.error, sys, time

SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                      stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
def send(s): SF.stdin.write(s + "\n"); SF.stdin.flush()
send("uci")

def fen_after(fen, moves):
    send(f"position fen {fen} moves {' '.join(moves)}"); send("d")
    f = None
    for l in SF.stdout:
        if l.startswith("Fen:"): f = l[5:].strip()
        if l.startswith("Checkers"): return f

VALUE = {"p": 1, "n": 3, "b": 3, "r": 5, "q": 9, "k": 0}
DIRS = {"b": [(1, 1), (1, -1), (-1, 1), (-1, -1)], "r": [(1, 0), (-1, 0), (0, 1), (0, -1)]}
DIRS["q"] = DIRS["b"] + DIRS["r"]

def placement(fen):
    sq = {}
    for i, row in enumerate(fen.split()[0].split("/")):
        f = 0
        for c in row:
            if c.isdigit(): f += int(c)
            else: sq[(f, 7 - i)] = c; f += 1
    return sq

def pins(fen, white):
    """white 편 B/R/Q가 거는 핀 {(묶인 칸, 뒤 칸, 'abs'|'rel')} — TacticDetector와 같은 정의."""
    sq, out = placement(fen), set()
    mine = str.isupper if white else str.islower
    for (f, r), p in sq.items():
        if not mine(p) or p.lower() not in DIRS: continue
        for df, dr in DIRS[p.lower()]:
            x, y, seen = f + df, r + dr, []
            while 0 <= x < 8 and 0 <= y < 8 and len(seen) < 2:
                if (x, y) in sq: seen.append((x, y))
                x += df; y += dr
            if len(seen) < 2: continue
            a, b = sq[seen[0]], sq[seen[1]]
            if mine(a) or mine(b) or a.lower() == "k": continue
            if b.lower() == "k": out.add((seen[0], seen[1], "abs"))
            elif VALUE[b.lower()] > VALUE[a.lower()]: out.add((seen[0], seen[1], "rel"))
    return out

def grade(fen, move):
    body = {"fen": fen, "move": move, "theme": "PIN"}
    req = urllib.request.Request("http://localhost:8080/api/grade", json.dumps(body).encode(),
                                 {"Content-Type": "application/json"})
    t = time.time()
    try:
        r = json.load(urllib.request.urlopen(req, timeout=30))
    except urllib.error.HTTPError as e:
        r = {"error": e.code, "body": e.read().decode()}
    r["_ms"] = round((time.time() - t) * 1000)
    return r

def check(p):
    moves = p["Moves"].split()
    white = fen_after(p["FEN"], moves[:1]).split()[1] == "w"
    steps = []
    for k in range(1, len(moves), 2):
        fen = fen_after(p["FEN"], moves[:k])
        after = fen_after(p["FEN"], moves[:k + 1])
        before_pins, after_pins = pins(fen, white), pins(after, white)
        new = after_pins - {(a, b, t) for a, b, t in before_pins}
        r = grade(fen, moves[k])
        steps.append({
            "fen": fen, "move": moves[k],
            "verdict": r.get("verdict"), "goal": r.get("goal"), "themesFound": r.get("themesFound"),
            "error": r.get("error"),
            # 흔들림 비교용 (experiments/grading_stability_check.py)
            "acceptedMoves": r.get("acceptedMoves"), "bestMove": r.get("bestMove"),
            "materialGain": r.get("materialGain"), "bestMaterialGain": r.get("bestMaterialGain"),
            "playedEval": r.get("playedEval"), "bestEval": r.get("bestEval"), "ms": r["_ms"],
            "py_new_pin": sorted(t for _, _, t in new),           # 이 수가 새로 만든 핀 종류
            "py_abs_after": any(t == "abs" for _, _, t in after_pins),  # 둔 뒤 절대 핀 존재(이미 있던 것 포함)
        })
    return {"PuzzleId": p["PuzzleId"], "Themes": p["Themes"], "Rating": p["Rating"], "steps": steps}

def main():
    sample = json.load(open(sys.argv[1]))
    out = {}
    t0 = time.time()
    for group in ("pin", "control"):
        out[group] = []
        for i, p in enumerate(sample[group]):
            out[group].append(check(p))
            print(f"{group} {i + 1}/{len(sample[group])} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    if len(sys.argv) > 2: json.dump(out, open(sys.argv[2], "w"), indent=1)
    summarize(out)

def summarize(out):
    for group, res in out.items():
        n = len(res)
        first = sum("PIN" in (r["steps"][0]["themesFound"] or []) for r in res)
        anym = sum(any("PIN" in (s["themesFound"] or []) for s in r["steps"]) for r in res)
        errs = sum(s["error"] is not None for r in res for s in r["steps"])
        mismatch = [(r["PuzzleId"], s["move"]) for r in res for s in r["steps"]
                    if ("PIN" in (s["themesFound"] or [])) != bool(s["py_new_pin"])]
        v = {}
        for r in res: v[r["steps"][0]["verdict"]] = v.get(r["steps"][0]["verdict"], 0) + 1
        print(f"[{group}] n={n} 첫 수 PIN {first}, 어느 내 수든 PIN {anym}, 서버 오류 {errs}, "
              f"서버≠Python {len(mismatch)} {mismatch[:5]}, 첫 수 verdict {v}")

if __name__ == "__main__":
    main()
