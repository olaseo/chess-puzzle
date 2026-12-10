"""WIN_MATERIAL 평가 붕괴 검사(둔 뒤 평가 ≥ 최선 − 150cp, docs/DECISIONS.md "WIN_MATERIAL 평가 붕괴")가 퍼즐 밖 포지션에서
좋은 수를 오답으로 만드는지 측정한다 (docs/VERIFICATION.md "WIN_MATERIAL 검사: 퍼즐 밖 포지션").

python-chess(GPL) 안 씀: FEN·후보는 로컬 Stockfish(서버와 같은 설정 Threads 1, Hash 16, MultiPV 5, go nodes 500000 movetime 1000).
서버 먼저: cd backend && java -jar build/libs/chess-puzzle-backend-0.1.0.jar

python3 experiments/win_material_guard_check.py run <후보.json> <결과.json> [--n 400] [--goals WIN_MATERIAL,auto]
  - 후보.json(build_theme_puzzles.py candidates)의 전술 5개 목록에서 연습 리소스(puzzles/*.json)에 없는 퍼즐을 모아 seed 고정으로 n개
  - 포지션: 퍼즐 루트(Lichess FEN + 상대 첫 수)는 정답이 하나뿐이라(2순위가 수 폰 나쁨) 쓰지 않고, Lichess 정답 첫 수 뒤 **상대 응수 1~3순위**를 둔
    내 차례 포지션(퍼즐당 최대 3개)을 쓴다 — 이미 기물을 얻는 중이라 비슷하게 좋은 수가 여럿인 경우가 많음(자유 풀이 포지션에 가까움)
  - 로컬 분석 MultiPV 5에서 메이트 아닌 2~5순위 수를 "다른 수"로, 최선과의 차이(루트 평가)로 나눔:
      좋은 수(≤ 50cp, BEST 허용 범위 안) / 중간(50~150cp)
  - 다른 수마다 서버 POST /api/grade (goal WIN_MATERIAL, goal 생략=자유 풀이 기본) → verdict, 적용 goal, 피드백에 "형세가 크게 나빠집니다"(새 검사로 WRONG)
  --offset k: 섞은 목록의 k번째부터 (30분 제한 때문에 나눠 돌릴 때)
python3 experiments/win_material_guard_check.py summary <결과.json...>   (여러 결과 합침)
python3 experiments/win_material_guard_check.py simulate <결과.json...> --bad <alt-evals 결과,...>
  - 기존 규칙으로 WRONG인 수에 평가만 보는 추가 인정 조건(RULES)을 붙이면 좋은 수를 얼마나 구하고 나쁜 수를 얼마나 받아들이는지 (판정 코드는 안 바꿈)
"""
import json, os, random, subprocess, sys, time, urllib.error, urllib.request
from collections import Counter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SERVER = os.environ.get("SERVER", "http://localhost:8080")
SEED = 20261210
GUARD_TEXT = "형세가 크게 나빠집니다"

SF = None


def send(c):
    SF.stdin.write(c + "\n"); SF.stdin.flush()


def sf_start():
    global SF
    SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    for c in ("uci", "setoption name Threads value 1", "setoption name Hash value 16", "setoption name MultiPV value 5", "isready"):
        send(c)
    for line in SF.stdout:
        if line.startswith("readyok"): break


def fen_after(fen, moves):
    send(f"position fen {fen} moves {' '.join(moves)}"); send("d")
    f = None
    for line in SF.stdout:
        if line.startswith("Fen:"): f = line[5:].strip()
        if line.startswith("Checkers"): return f


def multipv(fen):
    """→ {순위: (첫 수, ("cp"|"mate", 값))} 마지막 info 기준 (둔 쪽 관점)"""
    send("ucinewgame"); send(f"position fen {fen}"); send("go nodes 500000 movetime 1000")
    lines = {}
    for line in SF.stdout:
        t = line.split()
        if t and t[0] == "info" and "multipv" in t and " pv " in line and "score" in t:
            k = int(t[t.index("multipv") + 1]); i = t.index("score")
            lines[k] = (t[t.index("pv") + 1], (t[i + 1], int(t[i + 2])))
        if line.startswith("bestmove"): return lines


def grade(body):
    req = urllib.request.Request(SERVER + "/api/grade", json.dumps(body).encode(), {"Content-Type": "application/json"})
    for _ in range(3):
        try:
            return json.load(urllib.request.urlopen(req, timeout=30))
        except urllib.error.HTTPError as e:
            r = {"error": e.code, "body": e.read().decode()}
            if e.code != 503: return r
            time.sleep(2)
    return r


def positions(p):
    """Lichess 정답 첫 수 뒤 상대 응수 1~3순위(메이트 당하는 수 제외)를 둔 내 차례 포지션"""
    mv = p["Moves"].split()
    after = fen_after(p["FEN"], mv[:2])
    out = []
    for k, (m, sc) in sorted(multipv(after).items())[:3]:
        out.append((k, m, fen_after(after, [m])))
    return out


def run(cand_path, out, n=400, goals=("WIN_MATERIAL", "auto"), offset=0):
    sf_start()
    used = set()
    res_dir = os.path.join(ROOT, "backend/src/main/resources/puzzles")
    for f in os.listdir(res_dir):
        used |= {p["id"] for p in json.load(open(os.path.join(res_dir, f)))["puzzles"]}
    pools = json.load(open(cand_path))["pools"]
    seen, pick = set(), []
    for t in ("FORK", "PIN", "SKEWER", "DISCOVERED_ATTACK", "HANGING_PIECE"):
        for b in pools[t]:
            for p in b:
                if p["PuzzleId"] not in used and p["PuzzleId"] not in seen and "mate" not in p["Themes"].split():
                    seen.add(p["PuzzleId"]); pick.append(p)
    pick.sort(key=lambda p: p["PuzzleId"])
    random.Random(SEED).shuffle(pick)
    rows, t0 = [], time.time()
    for i, p in enumerate(pick[offset:offset + n]):
      for reply_rank, reply, fen in positions(p):
        lines = multipv(fen)
        if not lines: continue
        best = lines.get(1)
        row = {"id": p["PuzzleId"], "rating": int(p["Rating"]), "reply": reply, "replyRank": reply_rank, "fen": fen, "best": best, "alts": []}
        if best and best[1][0] == "cp":
            for k in sorted(lines):
                if k == 1: continue
                m, (kind, v) = lines[k]
                if kind != "cp": continue
                gap = best[1][1] - v
                if gap > 150: continue
                a = {"move": m, "rank": k, "rootGap": gap}
                for g in goals:
                    body = {"fen": fen, "move": m}
                    if g != "auto": body["goal"] = g
                    r = grade(body)
                    a[g] = {"verdict": r.get("verdict"), "goal": r.get("goal"), "playedEval": r.get("playedEval"),
                            "bestEval": r.get("bestEval"), "bestMove": r.get("bestMove"), "materialGain": r.get("materialGain"),
                            "bestMaterialGain": r.get("bestMaterialGain"), "guard": GUARD_TEXT in (r.get("feedback") or ""),
                            "error": r.get("error")}
                row["alts"].append(a)
        rows.append(row)
      print(f"{i + 1}/{n} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    json.dump({"goals": list(goals), "rows": rows}, open(out, "w"), indent=1)
    summary(out)


def summary(*paths):
    ds = [json.load(open(p)) for p in paths]
    d = {"goals": ds[0]["goals"], "rows": [r for x in ds for r in x["rows"]]}
    rows = d["rows"]
    alts = [a for r in rows for a in r["alts"]]
    print(f"포지션 {len(rows)} (최선이 메이트라 뺀 것 {sum(1 for r in rows if not r['best'] or r['best'][1][0] != 'cp')}), "
          f"다른 수 {len(alts)} (좋은 수 ≤50cp {sum(a['rootGap'] <= 50 for a in alts)}, 중간 50~150cp {sum(a['rootGap'] > 50 for a in alts)})")
    for g in d["goals"]:
        for name, sel in (("좋은 수 ≤50cp", lambda a: a["rootGap"] <= 50), ("중간 50~150cp", lambda a: a["rootGap"] > 50)):
            xs = [a for a in alts if sel(a)]
            v = Counter(a[g]["verdict"] for a in xs)
            ag = Counter(a[g]["goal"] for a in xs)
            gw = [a for a in xs if a[g]["guard"]]
            print(f"  goal={g} {name} {len(xs)}: verdict {dict(v)}, 적용 goal {dict(ag)}, **새 검사로 WRONG {len(gw)}**")
            for a in gw[:15]:
                r = next(r for r in rows if a in r["alts"])
                print(f"     {r['id']} {a['move']}(순위 {a['rank']}, 루트 차이 {a['rootGap']}cp) 평가 {a[g]['playedEval']} / 최선 {a[g]['bestEval']} "
                      f"득실 {a[g]['materialGain']}/{a[g]['bestMaterialGain']}")


def pawns(ev, white_to_move):
    """평가 문자열(백 기준) → 둔 쪽 기준 폰 단위, 메이트는 ±100"""
    if ev is None: return None
    v = (100.0 if not ev[1:].startswith("-") else -100.0) if ev.startswith("M") else float(ev)
    return v if white_to_move else -v


RULES = {
    # 이름: (둔 뒤 평가 p, 최선 평가 b) → 결과 OK로 볼지 (평가만 보는 추가 인정 조건 — 기존 규칙에 OR로 붙임)
    "A1 BEST 허용 = max(0.5, 최선의 10%)": lambda p, b: b > 0 and p >= b - max(0.5, 0.1 * b),
    "A2 둘 다 +3 이상(결정적 우세 유지)": lambda p, b: b >= 3 and p >= 3,
    "B WIN_MATERIAL도 평가 0.5 이내면 OK": lambda p, b: p >= b - 0.5,
}


def simulate(bad_paths, *paths):
    """기존 규칙으로 WRONG인 수 중 아래 추가 조건이면 OK가 되는 수: 좋은 수(루트 차이 ≤50cp)에서 얼마나 구하고,
    나쁜 수(theme_puzzle_flow alt-evals 수정 전 결과 = 전부 2.6폰 이상 나쁜 인정 수)를 얼마나 잘못 받아들이는지"""
    rows = [r for x in paths for r in json.load(open(x))["rows"]]
    wrong = []
    for r in rows:
        w = r["fen"].split()[1] == "w"
        for a in r["alts"]:
            g = a["WIN_MATERIAL"]
            if g["verdict"] == "WRONG":
                wrong.append((a["rootGap"], g["goal"], pawns(g["playedEval"], w), pawns(g["bestEval"], w), g["guard"]))
    bad = []
    side = {}
    res_dir = os.path.join(ROOT, "backend/src/main/resources/puzzles")
    for f in os.listdir(res_dir):
        for p in json.load(open(os.path.join(res_dir, f)))["puzzles"]: side[p["id"]] = p["fen"].split()[1] == "b"  # 내 차례 = 백?
    for path in bad_paths.split(","):
        for r in json.load(open(path))["puzzles"]:
            for a in r["alts"]:
                bad.append((pawns(a["playedEval"], side[r["id"]]), pawns(a["bestEval"], side[r["id"]])))
    good = [x for x in wrong if x[0] <= 50]
    mid = [x for x in wrong if x[0] > 50]
    print(f"기존 규칙 WRONG: 좋은 수 {len(good)} (goal {dict(Counter(x[1] for x in good))}), 중간 수 {len(mid)}, 나쁜 수 표본 {len(bad)}")
    for name, f in RULES.items():
        for goal in ("BEST", "WIN_MATERIAL"):
            fg = [x for x in good if x[1] == goal and not x[4]]
            fm = [x for x in mid if x[1] == goal and not x[4]]
            print(f"  {name} → {goal}에 적용: 좋은 수 구함 {sum(f(x[2], x[3]) for x in fg)}/{len(fg)}, "
                  f"중간 수 받아들임 {sum(f(x[2], x[3]) for x in fm)}/{len(fm)}, 나쁜 수 받아들임 {sum(f(p, b) for p, b in bad)}/{len(bad)}")


if __name__ == "__main__":
    a = sys.argv[1:]
    opt = {a[i][2:]: a[i + 1] for i in range(len(a)) if a[i].startswith("--")}
    pos = [x for i, x in enumerate(a) if not x.startswith("--") and (i == 0 or not a[i - 1].startswith("--"))]
    if pos[0] == "run":
        run(pos[1], pos[2], n=int(opt.get("n", 400)), goals=tuple(opt.get("goals", "WIN_MATERIAL,auto").split(",")),
            offset=int(opt.get("offset", 0)))
    elif pos[0] == "simulate":
        simulate(opt["bad"], *pos[1:])
    elif pos[0] == "summary":
        summary(*pos[1:])
