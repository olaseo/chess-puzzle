"""테마 연습 퍼즐을 화면 흐름과 같은 방식으로 끝까지 풀어 본다 (docs/VERIFICATION.md "퍼즐 DB 테마 연습" ⑥).

서버 먼저: cd backend && java -jar build/libs/*.jar  (Stockfish `d`·`go`도 로컬에서 씀, python-chess 안 씀)

python3 experiments/theme_puzzle_flow.py run <THEME> <결과.json>
  THEME = 연습 종류: FORK | PIN | SKEWER | DISCOVERED_ATTACK | HANGING_PIECE | MATE
  (MATE = 메이트 연습 puzzles/mate.json: 응답 theme이 null이라 채점 요청에 theme 없이 goal=MATE·mateIn — 화면과 같음)
  - backend 리소스 puzzles/<theme>.json의 퍼즐 전부를 GET /api/puzzles/{id}?theme=로 받아
    1) Lichess FEN에 opponentFirstMove를 둔 포지션에서 Lichess 정답 첫 수를 goal·mateIn·theme 그대로 채점 (화면과 같음)
    2) puzzleFinished가 아니면 상대 응수를 두고 다음 내 수를 채점 (화면과 같음, DECISIONS "정답 수순 끝까지"):
       - MATE 아닌 퍼즐은 첫 요청에 movesLeft = 정답 수순의 내 수 개수, 이후 1씩 줄임. goal은 매 수 퍼즐 goal. MATE는 응답 goal + mateIn - 1
       - 상대 응수: 지금까지 Lichess 수순대로 뒀으면 Lichess 응수, 벗어났으면 서버 응수(opponentReply)
       - 내 수: Lichess 수순 위면 Lichess 다음 수, 벗어났으면(서버 응수를 둔 뒤) 로컬 Stockfish 최선수 (go nodes 500000, ucinewgame)
       (FLOW=old 환경 변수: 이전 흐름 — movesLeft 없이 MATE 아닌 퍼즐은 첫 수로 끝, 응수는 항상 서버)
  - 기록: 수별 verdict·goal·mateIn·내 수 출처(lichess/engine), 끝난 이유(체크메이트/MATE 아닌 목표 첫 수/WRONG/오류)
python3 experiments/theme_puzzle_flow.py run-alt <THEME> <결과.json>   (다른 수 경로)
  - 첫 수를 Lichess 정답이 아닌 다른 정답 인정 수(acceptedMoves 중 첫 번째)로 두고 끝까지: 응수는 서버, 이후 내 수는 로컬 Stockfish 최선수.
    다른 수를 둔 사용자가 엔진처럼 계속 잘 두면 WRONG 없이 끝나는지(수순 끝까지·체크메이트) 확인. 첫 수 ACCEPTED(theme 미사용)는 정상
  - python3 experiments/theme_puzzle_flow.py summary-alt <결과.json> [<비교할 결과.json>]
python3 experiments/theme_puzzle_flow.py alt-evals <THEME> <결과.json>   (판정 규칙 점검)
  - 첫 수의 정답 인정 수 전부를 채점해 평가값 비교. summary-alt-evals <결과.json...>로 여러 theme 합계
python3 experiments/theme_puzzle_flow.py summary <결과.json> [<비교할 결과.json>]
  - theme 표 한 줄 + 두 결과의 수별 차이 (반복 흔들림 확인)
python3 experiments/theme_puzzle_flow.py replies <결과.json> [--rounds 10] [--warm THEME:K] [--concurrent] [--label 이름] THEME:ID ...
  (서버 응수 재현, docs/VERIFICATION.md "서버 응수 결정성")
  - THEME:ID 퍼즐마다 run과 같은 흐름으로 한 번 풀어 요청 본문(fen·move·goal·mateIn·theme·movesLeft)을 모은 뒤,
    같은 본문을 --rounds번 다시 보내 수별 opponentReply·bestEval·verdict를 센다 (Lichess 수순 위라 본문은 서버 응수와 무관)
  - --warm THEME:K: 처음에 그 연습 리소스의 앞 K퍼즐 첫 수를 채점해 "다른 요청 뒤" 상태를 만든다 (본문 모으기보다 먼저)
  - --concurrent: 매 요청을 두 개씩 동시에 보냄 (풀의 엔진 2개가 같이 분석) — 두 응답 모두 기록
  - 결과 파일이 있으면 rounds를 이어 붙인다(같은 파일에 서버 재시작 회차를 모음). summary-replies <결과.json...>로 수별 서로 다른 응수 집계
"""
import json, os, subprocess, sys, time, urllib.error, urllib.request
from collections import Counter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SERVER = os.environ.get("SERVER", "http://localhost:8080")
NODES = int(os.environ.get("NODES", "500000"))

SF = None


def sf_send(cmd):
    SF.stdin.write(cmd + "\n"); SF.stdin.flush()


def sf_start():
    global SF
    SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    sf_send("uci")
    for line in SF.stdout:
        if line.startswith("uciok"): break


def fen_after(fen, moves):
    sf_send(f"position fen {fen} moves {' '.join(moves)}"); sf_send("d")
    f = None
    for line in SF.stdout:
        if line.startswith("Fen:"): f = line[5:].strip()
        if line.startswith("Checkers"): return f


def legal_count(fen):
    sf_send(f"position fen {fen}"); sf_send("go perft 1")
    for line in SF.stdout:
        if line.startswith("Nodes searched"): return int(line.split(":")[1])


def engine_best(fen):
    sf_send("ucinewgame"); sf_send(f"position fen {fen}"); sf_send(f"go nodes {NODES}")
    for line in SF.stdout:
        if line.startswith("bestmove"): return line.split()[1]


def http(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(SERVER + path, data, {"Content-Type": "application/json"}, method=method)
    for attempt in range(3):
        try:
            return json.load(urllib.request.urlopen(req, timeout=30))
        except urllib.error.HTTPError as e:
            r = {"error": e.code, "body": e.read().decode()}
            if e.code != 503: return r
            time.sleep(2)
    return r


def play(theme, pid, first=None, p=None):
    """first를 주면 첫 수를 Lichess 정답 대신 그 수로 둔다 → 처음부터 수순 밖: 응수는 서버, 이후 내 수는 엔진 최선수 (run-alt)"""
    p = p or http("GET", f"/api/puzzles/{pid}?theme={theme}")
    sol = p["solution"]
    fen = fen_after(p["fen"], [p["opponentFirstMove"]])
    old = os.environ.get("FLOW") == "old"
    left = None if old or p["goal"] == "MATE" else (len(sol) + 1) // 2
    step = {"goal": p["goal"], "mateIn": p["mateIn"], "theme": p["theme"], "movesLeft": left}
    move, src, li = (sol[0], "lichess", 0) if first is None else (first, "alt", 0)
    steps, end = [], None
    while True:
        body = {"fen": fen, "move": move, **{k: v for k, v in step.items() if v is not None}}
        r = http("POST", "/api/grade", body)
        s = {"body": body, "fen": fen, "move": move, "src": src, "verdict": r.get("verdict"), "goal": r.get("goal"),
             "mateIn": r.get("mateIn"), "themesFound": r.get("themesFound"), "reply": r.get("opponentReply"),
             "playedEval": r.get("playedEval"), "bestEval": r.get("bestEval"),
             "finished": r.get("puzzleFinished"), "error": r.get("error"), "replySrc": None}
        steps.append(s)
        if s["error"]: end = "오류"; break
        if s["verdict"] == "WRONG": end = "WRONG"; break
        after = fen_after(fen, [move])
        if s["finished"] or not s["reply"]:
            if legal_count(after) == 0: end = "체크메이트"
            elif len(steps) == 1: end = "목표 " + str(s["goal"]) + " 첫 수로 끝"
            elif p["goal"] != "MATE" and len(steps) == (len(sol) + 1) // 2: end = "수순 끝까지"
            else: end = "끝(메이트 아님)"
            break
        if len(steps) > 12: end = "너무 김"; break
        reply = s["reply"]
        if old:
            on_line = src == "lichess" and li + 2 < len(sol) and sol[li + 1] == reply
        else:
            on_line = src == "lichess" and li + 2 < len(sol)
            if on_line: reply = sol[li + 1]
        s["replySrc"] = "lichess" if on_line and not old else "server"
        s["playedReply"] = reply
        fen = fen_after(after, [reply])
        if on_line:
            li += 2; move = sol[li]
        else:
            src = "engine"; move = engine_best(fen)
        step = {"goal": p["goal"], "mateIn": None, "theme": None, "movesLeft": step["movesLeft"] - 1} if step["movesLeft"] else \
            {"goal": r["goal"], "mateIn": r["mateIn"] - 1 if r.get("mateIn") else None, "theme": None, "movesLeft": None}
    return {"id": pid, "rating": p["rating"], "goal": p["goal"], "mateIn": p["mateIn"], "solutionLen": len(sol),
            "end": end, "steps": steps, "first": first}


def run_alt(theme, out):
    """다른 수 경로 (HANDOFF "다음 할 일"): Lichess 정답 첫 수를 화면과 같은 요청으로 채점해 acceptedMoves 중 Lichess 수가 아닌 첫 수를 고르고,
    그 수로 처음부터 다시 풀어 끝까지 간다 (응수 = 서버 opponentReply, 이후 내 수 = 로컬 Stockfish 최선수).
    다른 정답 인정 수가 없는 퍼즐은 "다른 수 없음"으로 기록만 한다."""
    sf_start()
    res = json.load(open(os.path.join(ROOT, "backend/src/main/resources/puzzles", theme.lower() + ".json")))
    t0, rows = time.time(), []
    for i, e in enumerate(res["puzzles"]):
        p = http("GET", f"/api/puzzles/{e['id']}?theme={theme}")
        sol = p["solution"]
        fen = fen_after(p["fen"], [p["opponentFirstMove"]])
        body = {"fen": fen, "move": sol[0], "goal": p["goal"]}
        if p["mateIn"]: body["mateIn"] = p["mateIn"]
        if p["theme"]: body["theme"] = p["theme"]
        if p["goal"] != "MATE": body["movesLeft"] = (len(sol) + 1) // 2
        r = http("POST", "/api/grade", body)
        alts = [m for m in (r.get("acceptedMoves") or []) if m != sol[0]]
        if not alts:
            rows.append({"id": e["id"], "rating": p["rating"], "goal": p["goal"], "mateIn": p["mateIn"], "end": "다른 수 없음", "steps": [], "first": None})
        else:
            rows.append(play(theme, e["id"], first=alts[0], p=p))
        print(f"{theme} alt {i + 1}/{len(res['puzzles'])} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    json.dump({"theme": theme, "mode": "alt", "puzzles": rows}, open(out, "w"), indent=1)
    summary_alt(out)


def summary_alt(path, other=None):
    d = json.load(open(path))
    rows = d["puzzles"]
    tried = [r for r in rows if r["first"]]
    first = Counter(r["steps"][0]["verdict"] for r in tried)
    later = [s for r in tried for s in r["steps"][1:]]
    clean = [r for r in tried if all(s["verdict"] in ("CORRECT", "ACCEPTED") for s in r["steps"])
             and r["end"] in ("체크메이트", "수순 끝까지", "목표 WIN_MATERIAL 첫 수로 끝", "목표 BEST 첫 수로 끝")]
    print(f"{d['theme']} 다른 수: 퍼즐 {len(rows)}, 다른 정답 인정 수 있음 {len(tried)}, 첫 수 {dict(first)}, "
          f"이후 수 {len(later)} {dict(Counter(s['verdict'] for s in later))}, 끝 {dict(Counter(r['end'] for r in tried))}, "
          f"WRONG·오류 없이 끝까지 {len(clean)}/{len(tried)}")
    mate = [r for r in tried if r["goal"] == "MATE"]
    if mate:
        print(f"  메이트 퍼즐 {len(mate)}: 체크메이트로 끝 {sum(r['end'] == '체크메이트' for r in mate)}, "
              f"Lichess보다 길어진 것 {sum(len(r['steps']) > r['mateIn'] for r in mate)}")
    for r in tried:
        if r not in clean:
            print("   ", r["id"], r["rating"], r["goal"], r["mateIn"], r["end"],
                  [(s["move"], s["src"], s["verdict"], s["goal"], s["mateIn"]) for s in r["steps"]])
    if other:
        o = {r["id"]: r for r in json.load(open(other))["puzzles"]}
        key = lambda r: [(s["move"], s["verdict"], s["goal"], s["mateIn"], s["reply"]) for s in r["steps"]]
        diff = [r["id"] for r in rows if key(r) != key(o[r["id"]])]
        print(f"  비교 {other}: 수별 차이 퍼즐 {len(diff)} {diff[:10]}")


def run(theme, out):
    sf_start()
    res = json.load(open(os.path.join(ROOT, "backend/src/main/resources/puzzles", theme.lower() + ".json")))
    ids = [p["id"] for p in res["puzzles"]]
    t0, rows = time.time(), []
    for i, pid in enumerate(ids):
        rows.append(play(theme, pid))
        print(f"{theme} {i + 1}/{len(ids)} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    json.dump({"theme": theme, "puzzles": rows}, open(out, "w"), indent=1)
    summary(out)


def summary(path, other=None):
    d = json.load(open(path))
    rows = d["puzzles"]
    first = Counter(r["steps"][0]["verdict"] for r in rows)
    later = [s for r in rows for s in r["steps"][1:]]
    lich = [s for s in later if s["src"] == "lichess"]
    full = sum(all(s["verdict"] == "CORRECT" for s in r["steps"]) and r["end"] in ("체크메이트", "수순 끝까지", "목표 WIN_MATERIAL 첫 수로 끝", "목표 BEST 첫 수로 끝") for r in rows)
    mate = [r for r in rows if r["goal"] == "MATE"]
    if mate:
        by_n = Counter(r["mateIn"] for r in mate)
        ok_n = Counter(r["mateIn"] for r in mate if r["end"] == "체크메이트" and all(s["verdict"] == "CORRECT" for s in r["steps"]))
        print(f"  mateIn별 모든 수 CORRECT + 체크메이트: " + ", ".join(f"{n}수 {ok_n[n]}/{by_n[n]}" for n in sorted(by_n)))
    print(f"{d['theme']}: 퍼즐 {len(rows)} (메이트 {len(mate)}), 첫 수 {dict(first)}, "
          f"이후 수 {len(later)} {dict(Counter(s['verdict'] for s in later))}, "
          f"엔진으로 이어 둔 수 {sum(s['src'] == 'engine' for s in later)}, 끝 {dict(Counter(r['end'] for r in rows))}, "
          f"메이트 퍼즐 체크메이트까지 {sum(r['end'] == '체크메이트' for r in mate)}/{len(mate)}")
    print(f"  이후 수 중 Lichess 수 {len(lich)} {dict(Counter(s['verdict'] for s in lich))}, 적용 goal {dict(Counter(s['goal'] for s in later))}, "
          f"응수 출처 {dict(Counter(s.get('replySrc') for r in rows for s in r['steps'] if s.get('replySrc')))}, "
          f"모든 수 CORRECT로 끝까지 {full}/{len(rows)}")
    for r in rows:
        if any(s["verdict"] != "CORRECT" for s in r["steps"]) or r["end"] in ("WRONG", "오류", "너무 김", "끝(메이트 아님)"):
            print("   ", r["id"], r["rating"], r["goal"], r["mateIn"], r["end"],
                  [(s["move"], s["src"], s["verdict"]) for s in r["steps"]])
    if other:
        o = {r["id"]: r for r in json.load(open(other))["puzzles"]}
        key = lambda r: [(s["move"], s["verdict"], s["goal"], s["mateIn"], s["reply"], tuple(s["themesFound"] or [])) for s in r["steps"]]
        diff = [r["id"] for r in rows if key(r) != key(o[r["id"]])]
        print(f"  비교 {other}: 수별 차이 퍼즐 {len(diff)} {diff[:10]}")


def pawns(ev):
    """평가 문자열(+1.23, -0.50, M3, M-2) → 폰 단위 (메이트는 ±100)"""
    if ev is None: return None
    if ev.startswith("M"): return 100.0 if not ev[1:].startswith("-") else -100.0
    return float(ev)


def alt_evals(theme, out):
    """첫 수의 정답 인정 수(acceptedMoves) 전부를 화면과 같은 요청으로 채점해 평가값을 본다 (판정 규칙 점검, VERIFICATION "다른 수 경로").
    WIN_MATERIAL은 득실만 보고 평가값을 보지 않으므로, 인정됐지만 평가가 크게 떨어지는 수가 얼마나 있는지 센다."""
    sf_start()
    res = json.load(open(os.path.join(ROOT, "backend/src/main/resources/puzzles", theme.lower() + ".json")))
    t0, rows = time.time(), []
    for i, e in enumerate(res["puzzles"]):
        p = http("GET", f"/api/puzzles/{e['id']}?theme={theme}")
        sol = p["solution"]
        fen = fen_after(p["fen"], [p["opponentFirstMove"]])
        base = {"fen": fen, "goal": p["goal"]}
        if p["mateIn"]: base["mateIn"] = p["mateIn"]
        if p["theme"]: base["theme"] = p["theme"]
        if p["goal"] != "MATE": base["movesLeft"] = (len(sol) + 1) // 2
        r0 = http("POST", "/api/grade", {**base, "move": sol[0]})
        alts = []
        for m in [m for m in (r0.get("acceptedMoves") or []) if m != sol[0]]:
            r = http("POST", "/api/grade", {**base, "move": m})
            alts.append({"move": m, "verdict": r.get("verdict"), "goal": r.get("goal"), "playedEval": r.get("playedEval"),
                         "bestEval": r.get("bestEval"), "materialGain": r.get("materialGain"), "bestMaterialGain": r.get("bestMaterialGain")})
        rows.append({"id": e["id"], "rating": p["rating"], "goal": p["goal"], "lichess": {"move": sol[0], "goal": r0.get("goal"),
                     "playedEval": r0.get("playedEval"), "bestEval": r0.get("bestEval")}, "alts": alts})
        print(f"{theme} alt-evals {i + 1}/{len(res['puzzles'])} {time.time() - t0:.0f}s", file=sys.stderr, flush=True)
    json.dump({"theme": theme, "puzzles": rows}, open(out, "w"), indent=1)
    summary_alt_evals(out)


def summary_alt_evals(*paths):
    """여러 결과를 합쳐: 인정된 다른 수의 (최선 평가 − 둔 수 평가) 분포, 둔 수 평가가 0 이하(이득 사라짐)인 비율"""
    alts = [(d["theme"], r, a) for path in paths for d in [json.load(open(path))] for r in d["puzzles"] for a in r["alts"]]
    puzzles = sum(len(json.load(open(path))["puzzles"]) for path in paths)
    drop = lambda a: pawns(a["bestEval"]) - pawns(a["playedEval"])
    print(f"퍼즐 {puzzles}, 다른 인정 수 있는 퍼즐 {len({(t, r['id']) for t, r, a in alts})}, 다른 인정 수 {len(alts)} "
          f"(적용 goal {dict(Counter(a['goal'] for t, r, a in alts))})")
    for lo, hi in ((0, 0.5), (0.5, 1), (1, 2), (2, 4), (4, 1000)):
        n = sum(lo <= drop(a) < hi for t, r, a in alts)
        print(f"  최선보다 {lo}~{hi} 폰 낮음: {n}")
    bad = [(t, r, a) for t, r, a in alts if pawns(a["playedEval"]) <= 0 < pawns(a["bestEval"])]
    print(f"  최선은 이기는데(>0) 둔 수 평가 ≤ 0: {len(bad)}")
    for t, r, a in sorted(bad, key=lambda x: -drop(x[2])):
        print(f"    {t} {r['id']} {r['rating']} {a['move']} {a['goal']} 평가 {a['playedEval']} / 최선 {a['bestEval']} 득실 {a['materialGain']} / {a['bestMaterialGain']}")


def replies(args):
    """서버 응수 재현 (VERIFICATION "서버 응수 결정성"). 사용법은 파일 맨 위."""
    import argparse, threading
    ap = argparse.ArgumentParser(prog="replies")
    ap.add_argument("out"); ap.add_argument("specs", nargs="+")
    ap.add_argument("--rounds", type=int, default=10); ap.add_argument("--warm", default="")
    ap.add_argument("--concurrent", action="store_true"); ap.add_argument("--label", default="")
    a = ap.parse_args(args)
    sf_start()
    warmed = 0
    if a.warm:
        wt, wk = a.warm.split(":")
        res = json.load(open(os.path.join(ROOT, "backend/src/main/resources/puzzles", wt.lower() + ".json")))
        for e in res["puzzles"][:int(wk)]:
            p = http("GET", f"/api/puzzles/{e['id']}?theme={wt}")
            body = {"fen": fen_after(p["fen"], [p["opponentFirstMove"]]), "move": p["solution"][0], "goal": p["goal"]}
            if p["mateIn"]: body["mateIn"] = p["mateIn"]
            if p["theme"]: body["theme"] = p["theme"]
            http("POST", "/api/grade", body); warmed += 1
    bodies, rnd0 = [], {}   # (key, body), 본문 모으기 풀이 자체의 결과 = 0회차 (새 서버면 첫 요청들)
    for spec in a.specs:
        theme, pid = spec.split(":")
        r = play(theme, pid)
        for i, s in enumerate(r["steps"]):
            bodies.append((f"{pid}#{i + 1}", s["body"]))
            rnd0[f"{pid}#{i + 1}"] = [{"reply": s["reply"], "verdict": s["verdict"], "goal": s["goal"],
                                       "playedEval": s["playedEval"], "bestEval": s["bestEval"], "ms": None}]
    rounds = [rnd0]
    for k in range(a.rounds):
        rnd = {}
        for key, body in bodies:
            outs = [None, None] if a.concurrent else [None]
            def send(j, body=body, outs=outs):
                t = time.time(); r = http("POST", "/api/grade", body)
                outs[j] = {"reply": r.get("opponentReply"), "verdict": r.get("verdict"), "goal": r.get("goal"),
                           "playedEval": r.get("playedEval"), "bestEval": r.get("bestEval"), "ms": round((time.time() - t) * 1000)}
            ths = [threading.Thread(target=send, args=(j,)) for j in range(len(outs))]
            for t in ths: t.start()
            for t in ths: t.join()
            rnd[key] = outs
        rounds.append(rnd)
        print(f"round {k + 1}: " + " ".join(f"{key}={'/'.join(str(o['reply']) for o in v)}" for key, v in rnd.items()), flush=True)
    prev = json.load(open(a.out)) if os.path.exists(a.out) else {"runs": []}
    prev["runs"].append({"label": a.label, "warm": a.warm, "warmed": warmed, "concurrent": a.concurrent,
                         "bodies": dict(bodies), "rounds": rounds})
    json.dump(prev, open(a.out, "w"), indent=1)
    summary_replies(a.out)


def summary_replies(*paths):
    """수별 서로 다른 응수(와 평가값) 개수 — run(서버 실행)·조건(label)별"""
    tot = Counter()
    for path in paths:
        for run in json.load(open(path))["runs"]:
            per = {}
            for rnd in run["rounds"]:
                for key, outs in rnd.items():
                    for o in outs:
                        per.setdefault(key, Counter())[(o["reply"], o["bestEval"], o["playedEval"])] += 1
            print(f"{path} [{run['label']}] warm={run['warm'] or '-'} concurrent={run['concurrent']} rounds={len(run['rounds'])}: "
                  + "; ".join(f"{k} {dict(v)}" for k, v in per.items() if len(v) > 1 or k.endswith("#1")))
            for k, v in per.items():
                for (rep, be, pe), n in v.items(): tot[(k, rep)] += n
    print("전체 (수, 응수) 횟수:", dict(sorted(tot.items())))


if __name__ == "__main__":
    if sys.argv[1] == "run": run(sys.argv[2], sys.argv[3])
    elif sys.argv[1] == "run-alt": run_alt(sys.argv[2], sys.argv[3])
    elif sys.argv[1] == "alt-evals": alt_evals(sys.argv[2], sys.argv[3])
    elif sys.argv[1] == "summary-alt-evals": summary_alt_evals(*sys.argv[2:])
    elif sys.argv[1] == "summary-alt": summary_alt(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
    elif sys.argv[1] == "replies": replies(sys.argv[2:])
    elif sys.argv[1] == "summary-replies": summary_replies(*sys.argv[2:])
    elif sys.argv[1] == "summary": summary(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
