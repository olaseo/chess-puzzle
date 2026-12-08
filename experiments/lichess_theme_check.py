"""Lichess 실제 퍼즐(CC0)로 전술 감지(theme)를 검증한다. lichess_pin_check.py를 전술 일반화한 것.

두 단계:
1) 표본 추출 (서버 필요 없음)
   python3 experiments/lichess_theme_check.py extract <lichess_db_puzzle.csv.zst> <lichess 태그> <출력.json>
     [--rows 600000] [--seed 20261206] [--n 60]
   - DB 앞부분 --rows 행 중 Popularity ≥ 80, NbPlays ≥ 300인 퍼즐에서
     태그 있는 것 n개(그룹 "theme") + 태그 없는 대조군 n개(그룹 "control")를 seed 고정으로 무작위 추출
   - 받는 곳: https://database.lichess.org/lichess_db_puzzle.csv.zst (CC0). zstandard 모듈 필요(pip install zstandard)
2) 채점 (서버를 먼저 띄울 것: cd backend && ./gradlew bootRun 또는 java -jar build/libs/*.jar)
   python3 experiments/lichess_theme_check.py check <표본.json> <THEME> [결과.json]
   - THEME: SKEWER | DISCOVERED_ATTACK | HANGING_PIECE | PIN | FORK
   - FEN은 상대 첫 수(Moves[0]) 전 포지션. 내 수 = Moves[1], Moves[3], ... 각 수를 theme=THEME로 채점
   - 서버 themesFound와 아래 Python 독립 계산(같은 정의, 진단 전용)을 비교하고, 놓침 분류용 보조 정보를 남긴다
   - 표본 JSON은 {"theme"|"pin": [...], "control": [...]} (lichess_pin_sample.json도 그대로 읽음)
3) 놓침·오탐 목록 (분류용, Stockfish만 필요)
   python3 experiments/lichess_theme_check.py misses <결과.json> <표본.json>
   - 태그 그룹에서 첫 수에 감지 안 된 퍼즐과 대조군에서 감지된 퍼즐을 수별 진단과 함께 출력
   - SKEWER는 Lichess cook.py `skewer`의 기하 부분(상대가 줄에서 비킨 뒤 내가 뒤 기물을 잡는 수)도 함께 출력

Python 독립 계산은 TacticDetector.java를 옮긴 것이 아니라 docs/DECISIONS.md 정의를 따로 구현한 것.
python-chess(GPL)는 쓰지 않는다: 보드 상태는 Stockfish `d`로 FEN을 받아오고, 공격 칸만 여기서 계산.
"""
import os, subprocess, json, urllib.request, urllib.error, sys, time, csv, io, random

# ---------------------------------------------------------------- 추출

def extract(db, tag, out, rows=600000, seed=20261206, n=60):
    import zstandard
    tagged, control = [], []
    with open(db, "rb") as fh:
        reader = io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(fh), encoding="utf-8")
        for i, row in enumerate(csv.DictReader(reader)):
            if i >= rows: break
            if int(row["Popularity"]) < 80 or int(row["NbPlays"]) < 300: continue
            keep = {k: row[k] for k in ("PuzzleId", "FEN", "Moves", "Rating", "Themes", "GameUrl")}
            (tagged if tag in row["Themes"].split() else control).append(keep)
    rnd = random.Random(seed)
    sample = {"theme": rnd.sample(tagged, n), "control": rnd.sample(control, n),
              "_meta": {"tag": tag, "rows": rows, "seed": seed, "pool_theme": len(tagged),
                        "pool_control": len(control)}}
    json.dump(sample, open(out, "w"), indent=1)
    print(f"{tag}: 후보 {len(tagged)}, 대조군 후보 {len(control)} → {n}+{n} 저장 {out}")

# ---------------------------------------------------------------- 보드 (독립 계산)

VALUE = {"p": 1, "n": 3, "b": 3, "r": 5, "q": 9, "k": 0}
ROOK = [(1, 0), (-1, 0), (0, 1), (0, -1)]
BISHOP = [(1, 1), (1, -1), (-1, 1), (-1, -1)]
KNIGHT = [(1, 2), (2, 1), (2, -1), (1, -2), (-1, -2), (-2, -1), (-2, 1), (-1, 2)]
SLIDE = {"b": BISHOP, "r": ROOK, "q": ROOK + BISHOP}

def placement(fen):
    sq = {}
    for i, row in enumerate(fen.split()[0].split("/")):
        f = 0
        for c in row:
            if c.isdigit(): f += int(c)
            else: sq[(f, 7 - i)] = c; f += 1
    return sq

def white(p): return p.isupper()

def attacks(sq, at):
    """at 칸 기물이 공격하는 칸 집합 (자기 편 칸 포함)."""
    p = sq[at]; t = p.lower(); f, r = at; out = set()
    if t == "p":
        d = 1 if white(p) else -1
        for df in (-1, 1):
            if 0 <= f + df < 8 and 0 <= r + d < 8: out.add((f + df, r + d))
    elif t in ("n", "k"):
        steps = KNIGHT if t == "n" else ROOK + BISHOP
        for df, dr in steps:
            if 0 <= f + df < 8 and 0 <= r + dr < 8: out.add((f + df, r + dr))
    else:
        for df, dr in SLIDE[t]:
            x, y = f + df, r + dr
            while 0 <= x < 8 and 0 <= y < 8:
                out.add((x, y))
                if (x, y) in sq: break
                x += df; y += dr
    return out

def attackers(sq, target, by_white):
    return [s for s, p in sq.items() if white(p) == by_white and target in attacks(sq, s)]

def beyond(sq, frm, through):
    """frm → through 방향으로 through 다음 첫 기물 칸 (없으면 None)."""
    df = (through[0] > frm[0]) - (through[0] < frm[0]); dr = (through[1] > frm[1]) - (through[1] < frm[1])
    x, y = through[0] + df, through[1] + dr
    while 0 <= x < 8 and 0 <= y < 8:
        if (x, y) in sq: return (x, y)
        x += df; y += dr
    return None

def skewers(sq, me_white, pawn_behind=False, need_worth=True):
    """me 편 B/R/Q가 거는 스큐어 {(앞 칸, 뒤 칸)}. 앞 = 킹 또는 뒤보다 비쌈, 뒤 = 폰·킹 아님 + 잡을 만함."""
    out = set()
    for s, p in sq.items():
        if white(p) != me_white or p.lower() not in SLIDE: continue
        for x in attacks(sq, s):
            a = sq.get(x)
            if a is None or white(a) == me_white: continue
            y = beyond(sq, s, x)
            if y is None: continue
            b = sq[y]
            if white(b) == me_white or b.lower() == "k": continue
            if b.lower() == "p" and not pawn_behind: continue
            if not (a.lower() == "k" or VALUE[a.lower()] > VALUE[b.lower()]): continue
            defended = any(d != x for d in attackers(sq, y, not me_white))
            if need_worth and not (VALUE[b.lower()] > VALUE[p.lower()] or not defended): continue
            out.add((x, y))
    return out

# ---------------------------------------------------------------- Stockfish (FEN 얻기)

SF = None
def send(s): SF.stdin.write(s + "\n"); SF.stdin.flush()

def fen_after(fen, moves):
    send(f"position fen {fen} moves {' '.join(moves)}"); send("d")
    f = None
    for l in SF.stdout:
        if l.startswith("Fen:"): f = l[5:].strip()
        if l.startswith("Checkers"): return f

def sqname(s): return "abcdefgh"[s[0]] + str(s[1] + 1)
def parse(u): return ("abcdefgh".index(u[0]), int(u[1]) - 1), ("abcdefgh".index(u[2]), int(u[3]) - 1)

# ---------------------------------------------------------------- 전술별 독립 계산·진단

def diag_skewer(before, after, me_white, move):
    b, a = placement(before), placement(after)
    new = skewers(a, me_white) - skewers(b, me_white)
    new_pawn = skewers(a, me_white, pawn_behind=True) - skewers(b, me_white, pawn_behind=True)
    new_any = skewers(a, me_white, pawn_behind=True, need_worth=False) - \
        skewers(b, me_white, pawn_behind=True, need_worth=False)
    return {"py": bool(new),
            "new": sorted(f"{sqname(x)}>{sqname(y)}" for x, y in new),
            "new_with_pawn": bool(new_pawn), "new_unworthy": bool(new_any),
            "exists_before": sorted(f"{sqname(x)}>{sqname(y)}" for x, y in skewers(b, me_white, True, False))}

def discovered(b, a, me_white, pawns=False, need_value=True):
    """둔 수로 길이 열려 제자리 내 B/R/Q가 새로 공격하는 상대 기물 [(장거리 칸, 목표 칸)] — 가치 있는 목표만(기본)."""
    out = []
    for s, p in a.items():
        if white(p) != me_white or p.lower() not in SLIDE or b.get(s) != p: continue
        old = attacks(b, s)
        for t in attacks(a, s) - old:
            q = a.get(t)
            if q is None or white(q) == me_white: continue
            if q.lower() == "p" and not pawns: continue
            valuable = q.lower() == "k" or VALUE[q.lower()] > VALUE[p.lower()] or not attackers(a, t, not me_white)
            if valuable or not need_value: out.append((s, t))
    return out

def diag_discovered(before, after, me_white, move):
    b, a = placement(before), placement(after)
    hits = discovered(b, a, me_white)
    return {"py": bool(hits), "targets": [f"{sqname(s)}>{sqname(t)}:{a[t]}" for s, t in hits],
            "check": any(a[t].lower() == "k" for _, t in hits),
            "with_pawn": bool(discovered(b, a, me_white, pawns=True)),
            "any_target": bool(discovered(b, a, me_white, pawns=True, need_value=False))}

def hanging(b, a, me_white, move, pawns=False, cheaper=False, king_rule=True):
    """잡은 상대 기물이 보호받지 않음(잡은 뒤 상대가 그 칸을 공격하지 않음)."""
    f, t = parse(move)
    c, m = b.get(t), b[f]
    if c is None or white(c) == me_white or c.lower() == "k": return False
    if c.lower() == "p" and not pawns: return False
    if cheaper and VALUE[c.lower()] > VALUE[m.lower()] and m.lower() != "k": return True
    rec = attackers(a, t, not me_white)
    if not rec: return True
    return king_rule and len(rec) == 1 and a[rec[0]].lower() == "k" and bool(attackers(a, t, me_white))

def diag_hanging(before, after, me_white, move):
    b, a = placement(before), placement(after)
    return {"py": hanging(b, a, me_white, move),
            "capture": (b.get(parse(move)[1]) or "").lower(),
            "cheaper": hanging(b, a, me_white, move, cheaper=True),
            "with_pawn": hanging(b, a, me_white, move, pawns=True),
            "no_king_rule": hanging(b, a, me_white, move, king_rule=False)}

DIAG = {"SKEWER": diag_skewer, "DISCOVERED_ATTACK": diag_discovered, "HANGING_PIECE": diag_hanging}

# ---------------------------------------------------------------- 채점

def grade(fen, move, theme):
    body = {"fen": fen, "move": move, "theme": theme}
    req = urllib.request.Request("http://localhost:8080/api/grade", json.dumps(body).encode(),
                                 {"Content-Type": "application/json"})
    t = time.time()
    try:
        r = json.load(urllib.request.urlopen(req, timeout=30))
    except urllib.error.HTTPError as e:
        r = {"error": e.code, "body": e.read().decode()}
    r["_ms"] = round((time.time() - t) * 1000)
    return r

def check_puzzle(p, theme):
    moves = p["Moves"].split()
    me_white = fen_after(p["FEN"], moves[:1]).split()[1] == "w"
    steps = []
    for k in range(1, len(moves), 2):
        fen = fen_after(p["FEN"], moves[:k])
        after = fen_after(p["FEN"], moves[:k + 1])
        r = grade(fen, moves[k], theme)
        s = {"fen": fen, "move": moves[k], "verdict": r.get("verdict"), "goal": r.get("goal"),
             "themesFound": r.get("themesFound"), "error": r.get("error"), "ms": r["_ms"]}
        if theme in DIAG: s.update(DIAG[theme](fen, after, me_white, moves[k]))
        steps.append(s)
    return {"PuzzleId": p["PuzzleId"], "Themes": p["Themes"], "Rating": p["Rating"], "steps": steps}

def check(sample_path, theme, out_path=None):
    global SF
    SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    send("uci")
    sample = json.load(open(sample_path))
    out = {"_theme": theme}
    t0 = time.time()
    for group in [g for g in sample if not g.startswith("_")]:
        out[group] = []
        for i, p in enumerate(sample[group]):
            out[group].append(check_puzzle(p, theme))
            print(f"{group} {i + 1}/{len(sample[group])} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    if out_path: json.dump(out, open(out_path, "w"), indent=1)
    summarize(out)

def summarize(out):
    theme = out["_theme"]
    for group, res in out.items():
        if group.startswith("_"): continue
        has = lambda s: theme in (s["themesFound"] or [])
        first = sum(has(r["steps"][0]) for r in res)
        later = sum(not has(r["steps"][0]) and any(has(s) for s in r["steps"][1:]) for r in res)
        errs = sum(s["error"] is not None for r in res for s in r["steps"])
        nsteps = sum(len(r["steps"]) for r in res)
        mism = [(r["PuzzleId"], s["move"]) for r in res for s in r["steps"] if "py" in s and has(s) != s["py"]]
        v = {}
        for r in res: v[r["steps"][0]["verdict"]] = v.get(r["steps"][0]["verdict"], 0) + 1
        print(f"[{group}] n={len(res)} 수 {nsteps} 첫 수 {theme} {first}, 이후 수에서 처음 {later}, 서버 오류 {errs}, "
              f"서버≠Python {len(mism)} {mism[:5]}, 첫 수 verdict {v}")

# ---------------------------------------------------------------- 놓침 분류

KV = {"p": 1, "n": 3, "b": 3, "r": 5, "q": 9, "k": 99}

def between(a, b):
    if not (a[0] == b[0] or a[1] == b[1] or abs(a[0] - b[0]) == abs(a[1] - b[1])): return set()
    df = (b[0] > a[0]) - (b[0] < a[0]); dr = (b[1] > a[1]) - (b[1] < a[1])
    out, x, y = set(), a[0] + df, a[1] + dr
    while (x, y) != b: out.add((x, y)); x += df; y += dr
    return out

def lichess_skewer_events(p):
    """cook.py skewer의 기하 조건(나쁜 자리·메이트 검사 제외): [(내 몇 번째 수, 비킨 앞 칸, 잡힌 뒤 칸)]."""
    mv, out = p["Moves"].split(), []
    for k in range(3, len(mv), 2):
        sq = placement(fen_after(p["FEN"], mv[:k]))
        f, t = parse(mv[k]); cap = sq.get(t)
        if not cap or sq[f].lower() not in "brq": continue
        of, ot = parse(mv[k - 1])
        if ot == t or of not in between(f, t): continue
        if KV[sq[ot].lower()] > KV[cap.lower()]: out.append(((k + 1) // 2, sqname(of), sqname(t)))
    return out

def lichess_discovered_events(p):
    """cook.py discovered_attack의 조건: 내 수 중 디스커버드 체크(움직인 기물이 아닌 기물이 체크) [("check", 몇 번째 수)],
    또는 내 두 번째 이후 수가 잡는 수이고 그 길 사이에 내 직전 수의 출발 칸이 있음 [("capture", 몇 번째 수)]."""
    mv, out = p["Moves"].split(), []
    for k in range(1, len(mv), 2):
        after = fen_after(p["FEN"], mv[:k + 1]); a = placement(after)
        me_white = after.split()[1] == "b"
        f, t = parse(mv[k])
        king = next(s for s, q in a.items() if q == ("k" if me_white else "K"))
        if any(s != t for s in attackers(a, king, me_white)): out.append(("check", (k + 1) // 2))
        if k >= 3:
            sq = placement(fen_after(p["FEN"], mv[:k]))
            if t not in sq: continue
            if parse(mv[k - 1])[1] == t: break  # cook.py: 상대가 같은 칸에서 잡은 뒤의 되잡기면 False로 끝
            pf, pt = parse(mv[k - 2])
            if pf in between(f, t) and t != pt and f != pt: out.append(("capture", (k + 1) // 2))
    return out

def lichess_hanging_event(p):
    """cook.py hanging_piece의 조건(첫 수만, 마지막 득실 검사 제외) 중 어디서 걸리는지 문자열로."""
    mv = p["Moves"].split()
    fen = fen_after(p["FEN"], mv[:1]); sq = placement(fen)
    f, t = parse(mv[1]); c = sq.get(t)
    if not c: return "첫 수가 잡는 수 아님"
    if c.lower() == "p": return "폰 잡기"
    me_white = fen.split()[1] == "w"
    defended = bool(attackers(sq, t, not me_white))
    if not defended:  # ray defense: 내 장거리 공격자를 치우면 상대 보호가 보임
        for s_ in attackers(sq, t, me_white):
            if sq[s_].lower() in SLIDE:
                bc = dict(sq); del bc[s_]
                if attackers(bc, t, not me_white): defended = True
    if defended: return "보호받음(두기 전 포지션, 킹 포함)"
    of, ot = parse(mv[0]); g = placement(p["FEN"])
    if ot == t and g.get(ot) and KV[g[ot].lower()] >= KV[c.lower()]: return "상대가 방금 같은 칸에서 잡은 것 되잡기"
    return "Lichess 조건 통과"

def misses(res_path, sample_path):
    global SF
    SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    send("uci")
    res, sample = json.load(open(res_path)), json.load(open(sample_path))
    theme = res["_theme"]
    tag_group = "theme" if "theme" in res else "pin"
    byid = {p["PuzzleId"]: p for g in sample if not g.startswith("_") for p in sample[g]}
    skip = {"fen", "verdict", "goal", "error", "ms", "move", "themesFound"}
    for group, want in ((tag_group, False), ("control", True)):
        print(f"== {group}: " + ("대조군 감지" if want else "첫 수 놓침"))
        for r in res[group]:
            hit = [theme in (s["themesFound"] or []) for s in r["steps"]]
            if (hit[0] if not want else not any(hit)): continue
            p = byid[r["PuzzleId"]]
            ev = lichess_skewer_events(p) if theme == "SKEWER" else \
                lichess_discovered_events(p) if theme == "DISCOVERED_ATTACK" else \
                lichess_hanging_event(p) if theme == "HANGING_PIECE" else ""
            print(r["PuzzleId"], r["Rating"], p["Themes"], ev)
            for s, h in zip(r["steps"], hit):
                print("   ", s["fen"], s["move"], s["themesFound"], s["verdict"],
                      {k: v for k, v in s.items() if k not in skip})

if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "extract":
        a = sys.argv[2:]
        opts = {k[2:]: int(v) for k, v in zip(a[3::2], a[4::2])}
        extract(a[0], a[1], a[2], **opts)
    elif cmd == "check":
        check(sys.argv[2], sys.argv[3], sys.argv[4] if len(sys.argv) > 4 else None)
    elif cmd == "misses":
        misses(sys.argv[2], sys.argv[3])
    elif cmd == "summary":
        summarize(json.load(open(sys.argv[2])))
