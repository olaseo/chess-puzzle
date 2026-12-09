"""테마 연습용 Lichess 퍼즐(CC0)을 골라 backend 리소스 JSON으로 만든다. 설계: docs/DECISIONS.md "퍼즐 DB 테마 연습".

python-chess(GPL)는 쓰지 않는다: 상대 첫 수 뒤 FEN은 Stockfish `d`로 얻는다.
채점은 실행 중인 서버(POST /api/grade)로 한다 — 화면과 같은 요청. 서버 먼저: cd backend && java -jar build/libs/*.jar

1) 후보 (서버 필요 없음, 1~2분)
   python3 experiments/build_theme_puzzles.py candidates <lichess_db_puzzle.csv.zst> <후보.json> [--rows 600000]
   - DB 앞 --rows 행 중 Popularity ≥ 80, NbPlays ≥ 300, equality 태그 없음,
     메이트면 mateIn1~4 태그이고 그 수가 정답 수순의 내 수 개수와 같음 → theme·레이팅 구간별 목록 (DB 순서)
   - 받는 곳: https://database.lichess.org/lichess_db_puzzle.csv.zst (앞부분만 받아도 됨). zstandard 모듈 필요
2) 목표 방식 비교 (구간마다 앞 --per-bin개, 메이트 아닌 퍼즐은 goal 생략·WIN_MATERIAL 두 번 채점)
   python3 experiments/build_theme_puzzles.py probe <후보.json> <THEME> <결과.json> [--per-bin 25]
3) 리소스 만들기: 구간마다 seed 고정으로 섞은 순서대로 첫 수를 채점해 CORRECT인 앞 --per-bin개
   python3 experiments/build_theme_puzzles.py build <후보.json> <THEME> <로그.json> [--per-bin 50] [--goal win|auto]
   → backend/src/main/resources/puzzles/<theme 소문자>.json (재실행하면 같은 파일)
   로그에는 채점한 후보 전부(통과·탈락 이유)를 남긴다 → stats로 요약
4) python3 experiments/build_theme_puzzles.py stats <로그.json>   (build·probe 로그 모두)
5) 걸러진 유형: python3 experiments/build_theme_puzzles.py rejects <build 로그.json> <결과.json> [--n 40]
   탈락 퍼즐 n개의 Lichess 수순 내 수마다 theme으로 채점 → 전술이 몇 번째 내 수에서 처음 감지되는지 (후보 파일: 환경 변수 CANDIDATES)

THEME: FORK | PIN | SKEWER | DISCOVERED_ATTACK | HANGING_PIECE
"""
import csv, io, json, os, random, subprocess, sys, time, urllib.error, urllib.request
from collections import Counter

TAGS = {"FORK": "fork", "PIN": "pin", "SKEWER": "skewer",
        "DISCOVERED_ATTACK": "discoveredAttack", "HANGING_PIECE": "hangingPiece"}
KINDS = list(TAGS) + ["MATE"]   # 연습 종류 (순서 = seed 오프셋, 기존 5개 그대로 두고 MATE를 뒤에)
BINS = [(0, 1199), (1200, 1599), (1600, 1999), (2000, 4000)]   # 화면 난이도 선택과 같음
SEED = 20261208
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "backend", "src", "main", "resources", "puzzles")
SERVER = os.environ.get("SERVER", "http://localhost:8080")
DB_NOTE = os.environ.get("DB_NOTE", "lichess_db_puzzle.csv.zst, 2026-12-08 다운로드")


def bin_of(rating):
    return next(i for i, (lo, hi) in enumerate(BINS) if lo <= rating <= hi)


def mate_in(row):
    """mate 태그면 정답 수순의 내 수 개수 (태그 mateInN과 같아야 함), 아니면 None. 범위 밖이면 -1."""
    th = row["Themes"].split()
    if "mate" not in th: return None
    mine = len(row["Moves"].split()) // 2
    tag = [int(t[6:]) for t in th if t.startswith("mateIn")]
    if not tag or tag[0] != mine or not 1 <= mine <= 4: return -1
    return mine


# ---------------------------------------------------------------- 1) 후보

def candidates(db, out, rows=600000):
    import zstandard
    pools = {t: [[] for _ in BINS] for t in KINDS}
    skipped = Counter()
    with open(db, "rb") as fh:
        reader = io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(fh), encoding="utf-8")
        for i, row in enumerate(csv.DictReader(reader)):
            if i >= rows: break
            if int(row["Popularity"]) < 80 or int(row["NbPlays"]) < 300: continue
            th = row["Themes"].split()
            themes = [t for t, tag in TAGS.items() if tag in th]
            if "mate" in th: themes.append("MATE")    # 메이트 연습: 전술 태그와 무관하게 mate 태그 전부
            if not themes: continue
            if "equality" in th: skipped["equality"] += 1; continue
            m = mate_in(row)
            if m == -1: skipped["mate 범위 밖·태그 불일치"] += 1; continue
            keep = {k: row[k] for k in ("PuzzleId", "FEN", "Moves", "Rating", "Themes", "GameUrl")}
            for t in themes: pools[t][bin_of(int(row["Rating"]))].append(keep)
    meta = {"rows": rows, "filter": "Popularity>=80, NbPlays>=300, equality 제외, mate는 mateIn1~4(내 수 개수 일치)",
            "bins": BINS, "skipped": dict(skipped)}
    json.dump({"_meta": meta, "pools": pools}, open(out, "w"))
    for t in KINDS: print(t, [len(b) for b in pools[t]])
    print("MATE mateIn별", {n: [sum(mate_in(p) == n for p in b) for b in pools["MATE"]] for n in range(1, 5)})
    print("제외", dict(skipped))


# ---------------------------------------------------------------- Stockfish (FEN 얻기)

SF = None


def sf():
    global SF
    if SF is None:
        SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                              stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
        SF.stdin.write("uci\n"); SF.stdin.flush()
    return SF


def fen_after(fen, moves):
    p = sf()
    p.stdin.write(f"position fen {fen} moves {' '.join(moves)}\nd\n"); p.stdin.flush()
    f = None
    for line in p.stdout:
        if line.startswith("Fen:"): f = line[5:].strip()
        if line.startswith("Checkers"): return f


# ---------------------------------------------------------------- 채점

def grade(fen, move, goal=None, mate=None, theme=None):
    body = {"fen": fen, "move": move}
    if goal: body["goal"] = goal
    if mate: body["mateIn"] = mate
    if theme: body["theme"] = theme
    req = urllib.request.Request(SERVER + "/api/grade", json.dumps(body).encode(), {"Content-Type": "application/json"})
    for attempt in range(3):
        try:
            return json.load(urllib.request.urlopen(req, timeout=30))
        except urllib.error.HTTPError as e:
            r = {"error": e.code, "body": e.read().decode()}
            if e.code != 503: return r
            time.sleep(2)
    return r


def puzzle_goal(p, goal_mode):
    m = mate_in(p)
    if m: return "MATE", m
    return ("WIN_MATERIAL" if goal_mode == "win" else None), None


def first_move(p, theme, goal, mate):
    mv = p["Moves"].split()
    root = fen_after(p["FEN"], mv[:1])
    r = grade(root, mv[1], goal, mate, theme)
    return {"verdict": r.get("verdict"), "goal": r.get("goal"), "mateIn": r.get("mateIn"),
            "themesFound": r.get("themesFound"), "materialGain": r.get("materialGain"),
            "bestMaterialGain": r.get("bestMaterialGain"), "bestMove": r.get("bestMove"),
            "playedEval": r.get("playedEval"), "bestEval": r.get("bestEval"),
            "acceptedMoves": r.get("acceptedMoves"), "error": r.get("error"), "feedback": r.get("feedback")}


def ordered(pool, theme_idx):
    """구간별 후보를 seed 고정으로 섞는다 (theme마다 다른 seed: 여러 theme에 걸친 퍼즐이 같은 자리에 몰리지 않게)."""
    out = list(pool)
    random.Random(SEED + theme_idx).shuffle(out)
    return out


# ---------------------------------------------------------------- 2) probe

def probe(cand_path, theme, out, per_bin=25):
    pools = json.load(open(cand_path))["pools"][theme]
    ti = list(TAGS).index(theme)
    log, t0 = [], time.time()
    for b, pool in enumerate(pools):
        for k, p in enumerate(ordered(pool, ti)[:per_bin]):
            e = {"PuzzleId": p["PuzzleId"], "Rating": int(p["Rating"]), "Themes": p["Themes"], "bin": b}
            m = mate_in(p)
            if m:
                e["mate"] = first_move(p, theme, "MATE", m)
            else:
                e["auto"] = first_move(p, theme, None, None)
                e["win"] = first_move(p, theme, "WIN_MATERIAL", None)
            log.append(e)
            print(f"{theme} bin{b} {k + 1}/{per_bin} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    json.dump({"_mode": "probe", "_theme": theme, "entries": log}, open(out, "w"), indent=1)
    stats_probe(log, theme)


def stats_probe(log, theme):
    print(f"== {theme} probe: n={len(log)}")
    mate = [e for e in log if "mate" in e]
    if mate:
        print(f"  메이트 {len(mate)}: first CORRECT {sum(e['mate']['verdict'] == 'CORRECT' for e in mate)} "
              f"{Counter(e['mate']['verdict'] for e in mate)}")
    nm = [e for e in log if "auto" in e]
    for key in ("auto", "win"):
        v = Counter(e[key]["verdict"] for e in nm)
        g = Counter(e[key]["goal"] for e in nm)
        print(f"  메이트 아님 {len(nm)} goal={key}: verdict {dict(v)}, 적용 goal {dict(g)}")
    both = Counter((e["auto"]["verdict"], e["win"]["verdict"]) for e in nm)
    print("  (auto, win) 쌍:", dict(both))
    diff = [e for e in nm if e["auto"]["verdict"] != e["win"]["verdict"]]
    for e in diff:
        print("   ", e["PuzzleId"], e["Rating"], e["Themes"], "| auto", e["auto"]["verdict"], e["auto"]["goal"],
              e["auto"]["mateIn"], "| win", e["win"]["verdict"], e["win"]["goal"], e["win"]["materialGain"],
              e["win"]["bestMaterialGain"])


# ---------------------------------------------------------------- 3) build

def build(cand_path, theme, log_path, per_bin=50, goal_mode="win"):
    cand = json.load(open(cand_path))
    pools = cand["pools"][theme]
    ti = list(TAGS).index(theme)
    log, chosen, t0 = [], [], time.time()
    for b, pool in enumerate(pools):
        got = 0
        for p in ordered(pool, ti):
            if got >= per_bin: break
            goal, m = puzzle_goal(p, goal_mode)
            r = first_move(p, theme, goal, m)
            ok = r["verdict"] == "CORRECT"
            log.append({"PuzzleId": p["PuzzleId"], "Rating": int(p["Rating"]), "Themes": p["Themes"], "bin": b,
                        "goal": goal, "mateIn": m, "pass": ok, **r})
            if ok:
                got += 1
                chosen.append({"id": p["PuzzleId"], "fen": p["FEN"], "moves": p["Moves"], "rating": int(p["Rating"]),
                               "themes": p["Themes"], "gameUrl": p["GameUrl"], "goal": goal, "mateIn": m})
            print(f"{theme} bin{b} {got}/{per_bin} (채점 {len(log)}) {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
        if got < per_bin: print(f"경고: {theme} 구간 {BINS[b]} {got}/{per_bin}개뿐", file=sys.stderr)
    doc = {
        "theme": theme,
        "lichessTag": TAGS[theme],
        "source": "Lichess puzzle database (CC0) https://database.lichess.org/#puzzles — " + DB_NOTE,
        "selection": (f"DB 앞 {cand['_meta']['rows']}행, {cand['_meta']['filter']}; 레이팅 구간 {BINS}마다 seed {SEED + ti}로 섞은 순서에서 "
                      f"Lichess 정답 첫 수가 theme={theme}로 CORRECT인 앞 {per_bin}개 (goal: mate 태그 → MATE, 그 밖 "
                      f"{'WIN_MATERIAL' if goal_mode == 'win' else '생략(서버 추정)'}) — experiments/build_theme_puzzles.py"),
        "puzzles": chosen,
    }
    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, theme.lower() + ".json")
    with open(path, "w") as f:
        f.write(json.dumps(doc, ensure_ascii=False, separators=(",", ":")).replace('},{"id"', '},\n{"id"'))
        f.write("\n")
    json.dump({"_mode": "build", "_theme": theme, "entries": log}, open(log_path, "w"), indent=1)
    print(f"{path}: {len(chosen)}개, {os.path.getsize(path)} bytes")
    stats_build(log, theme)


def stats_build(log, theme):
    n, ok = len(log), sum(e["pass"] for e in log)
    print(f"== {theme} build: 채점 {n}, 통과 {ok} ({100 * ok / max(n, 1):.0f}%)")
    for b in range(len(BINS)):
        es = [e for e in log if e["bin"] == b]
        print(f"  구간 {BINS[b]}: 채점 {len(es)}, 통과 {sum(e['pass'] for e in es)}, verdict {dict(Counter(e['verdict'] for e in es))}")
    for kind, es in (("메이트", [e for e in log if e["goal"] == "MATE"]), ("메이트 아님", [e for e in log if e["goal"] != "MATE"])):
        print(f"  {kind}: 채점 {len(es)}, 통과 {sum(e['pass'] for e in es)}")
    fail = [e for e in log if not e["pass"]]
    why = Counter("오류" if e["error"] else "WRONG" if e["verdict"] == "WRONG"
                  else "theme 미감지" if theme not in (e["themesFound"] or []) else "ACCEPTED(theme 감지됨)" for e in fail)
    print("  탈락 이유:", dict(why))


# ---------------------------------------------------------------- 5) 걸러진 퍼즐 유형

def rejects(log_path, out, n=40):
    """build 로그에서 탈락(첫 수 CORRECT 아님) 퍼즐 n개(seed 고정)를 골라, Lichess 수순의 내 수마다 theme으로 채점해
    그 전술이 몇 번째 내 수에서 처음 감지되는지 센다 (첫 수에 없는 이유 분류용)."""
    d = json.load(open(log_path))
    theme = d["_theme"]
    rej = [e for e in d["entries"] if not e["pass"]]
    pick = random.Random(SEED).sample(rej, min(n, len(rej)))
    byid = {}
    for p in json.load(open(os.environ.get("CANDIDATES", "/home/user/lichess/cand.json")))["pools"][theme]:
        for q in p: byid[q["PuzzleId"]] = q
    rows = []
    for e in pick:
        p = byid[e["PuzzleId"]]
        mv = p["Moves"].split()
        found = []
        for k in range(1, len(mv), 2):
            r = grade(fen_after(p["FEN"], mv[:k]), mv[k], None, None, theme)
            found.append(r.get("themesFound") or [])
        first = next((i + 1 for i, f in enumerate(found) if theme in f), None)
        rows.append({"PuzzleId": e["PuzzleId"], "Rating": e["Rating"], "Themes": e["Themes"], "firstMoveVerdict": e["verdict"],
                     "found": found, "firstDetectedAt": first})
    json.dump({"_theme": theme, "rows": rows}, open(out, "w"), indent=1)
    print(f"== {theme} 탈락 {len(rej)} 중 {len(rows)}개: 처음 감지된 내 수 번호",
          dict(Counter(r["firstDetectedAt"] for r in rows)),
          "| 첫 수에 감지된 다른 전술", dict(Counter(t for r in rows for t in r["found"][0])))


def stats(path):
    d = json.load(open(path))
    (stats_probe if d["_mode"] == "probe" else stats_build)(d["entries"], d["_theme"])


if __name__ == "__main__":
    cmd, a = sys.argv[1], sys.argv[2:]
    pos = [x for i, x in enumerate(a) if not x.startswith("--") and (i == 0 or not a[i - 1].startswith("--"))]
    opt = {a[i][2:].replace("-", "_"): a[i + 1] for i in range(len(a)) if a[i].startswith("--")}
    if cmd == "candidates":
        candidates(pos[0], pos[1], rows=int(opt.get("rows", 600000)))
    elif cmd == "probe":
        probe(pos[0], pos[1], pos[2], per_bin=int(opt.get("per_bin", 25)))
    elif cmd == "build":
        build(pos[0], pos[1], pos[2], per_bin=int(opt.get("per_bin", 50)), goal_mode=opt.get("goal", "win"))
    elif cmd == "stats":
        stats(pos[0])
    elif cmd == "rejects":
        rejects(pos[0], pos[1], n=int(opt.get("n", 40)))
