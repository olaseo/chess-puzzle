"""서버를 거치지 않고 Stockfish에 같은 포지션을 여러 번 분석시켜, 무엇이 흔들리는지(nodes·depth·PV·득실·goal 추정) 본다.
서버(EnginePool·UciEngine)와 같은 설정으로 돌린다: Threads 1, Hash 16, MultiPV 5, 분석마다 ucinewgame + isready,
프로세스 하나를 계속 사용. 득실·goal 추정은 GradingService.materialGain·judge와 같은 규칙을 Python으로 다시 계산
(수순 최대 12반수, 홀수면 마지막 수 버림, 폰1·N3·B3·R5·Q9; 최선이 이기는 메이트 → MATE, 최선 득실 ≥ 2 → WIN_MATERIAL, 그 외 BEST).

측정 중에는 서버 채점 등 다른 무거운 작업을 돌리지 말 것 (CPU 경합이 movetime 탐색량을 바꿈).

사용:
  python3 experiments/engine_determinism_probe.py POS.json OUT.json --go "movetime 1000" --repeat 10
  python3 experiments/engine_determinism_probe.py POS.json OUT.json --go "nodes 400000 movetime 1000" --repeat 10
  POS.json: [{"label": "...", "fen": "...", "moves": ["e2e4", ...]}, ...]  (moves 생략 가능 = 루트 분석)
    또는 lichess_pin_check.py 결과 JSON + --from-pin [--keys "퍼즐ID#수번호,..."] → 그 결과의 (퍼즐, 수) 루트 포지션
    (--keys 없이 --from-pin이면 모든 서로 다른 루트 포지션; --limit K로 앞에서 K개만, --stride S로 S개마다 하나)
  --multipv 5 (기본, 서버 루트 분석과 같음)

서버 요청 순서 재현 (docs/VERIFICATION.md "서버 응수 결정성"):
  python3 experiments/engine_determinism_probe.py HIST.json - --make-history FORK:300   (이력 파일 만들기: 연습 리소스 앞 300퍼즐 첫 수)
  python3 experiments/engine_determinism_probe.py REQ.json OUT.json --server-order --go "nodes 500000 movetime 1000" \
      --history HIST.json --ks 0,1,10,100 --repeat 3 [--vary-history] [--reuse-passes 2]
  REQ.json: [{"label", "fen", "move"}, ...] (채점 요청의 fen·move). 회차마다 새 프로세스(UciEngine 생성자와 같은 초기화) →
  이력 요청 k개 → 대상 요청들. 요청마다 서버와 같은 명령 순서(ucinewgame+isready → perft → MultiPV 5 루트 → perft → MultiPV 1 둔 뒤).
  기록: 루트·둔 뒤 분석의 bestmove, 마지막 info nodes·depth·seldepth·time, 점수·PV (time < 1000이고 nodes ≥ N이면 노드 한도에 먼저 닿음)

출력: 포지션마다 회차별 {nodes, depth, seldepth, time, bestmove, pv, 점수, bestGain, goal, 후보 첫 수들},
  요약 줄: nodes 최소/중앙/최대, depth 범위, goal·bestGain·bestmove·후보 집합의 서로 다른 값 수,
  "nodes 한도에 먼저 닿은 비율"(--go에 nodes가 있을 때: 최종 nodes ≥ N 이면 nodes, 아니면 movetime이 먼저).
"""
import argparse
import json
import os
import statistics
import subprocess
import sys
import time
from collections import Counter

VALUE = {"p": 1, "n": 3, "b": 3, "r": 5, "q": 9, "k": 0}
MAX_PV_PLIES = 12
MIN_MATERIAL_GAIN = 2


class Engine:
    def __init__(self, path, server_init=False):
        self.p = subprocess.Popen([path], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, bufsize=1)
        self.send("uci"); self.until("uciok")
        self.send("setoption name Threads value 1")
        self.send("setoption name Hash value 16")
        self.multipv = None
        self.fresh = False
        if server_init:   # UciEngine 생성자와 같은 순서: MultiPV 1 → ucinewgame + isready
            self.send("setoption name MultiPV value 1"); self.multipv = 1
            self.newgame(); self.fresh = True

    def grade_request(self, fen, move, go, multipv=5):
        """GradingService.grade + EnginePool.withEngine과 같은 명령 순서 (서버 한 요청):
        (재사용 프로세스면 ucinewgame+isready) → perft 루트 → MultiPV 5 루트 분석 → perft 둔 뒤 → MultiPV 1 둔 뒤 분석 → (최선수 SAN용 perft).
        새 프로세스(server_init 직후)의 첫 요청은 생성자에서 이미 newGame을 했으므로 다시 하지 않는다 — 서버와 같음."""
        if not self.fresh:
            self.newgame()
        self.fresh = False
        self.perft(fen, [])
        root = self.analyse(fen, [], multipv, go, newgame=False)
        no_reply = not self.perft(fen, [move])
        after = None if no_reply else self.analyse(fen, [move], 1, go, newgame=False)
        if root["bestmove"] != move:
            self.perft(fen, [root["bestmove"]])
        return root, after

    def send(self, s):
        self.p.stdin.write(s + "\n"); self.p.stdin.flush()

    def until(self, prefix):
        for line in self.p.stdout:
            if line.startswith(prefix):
                return line

    def newgame(self):
        self.send("ucinewgame"); self.send("isready"); self.until("readyok")

    def perft(self, fen, moves):
        """UciEngine.legalMoves와 같은 명령 (go perft 1) → 합법수 목록"""
        self.send(f"position fen {fen}" + (" moves " + " ".join(moves) if moves else "")); self.send("go perft 1")
        out = []
        for line in self.p.stdout:
            if line.startswith("Nodes searched"):
                return out
            if ":" in line and line.split(":")[1].strip().isdigit():
                out.append(line.split(":")[0].strip())

    def analyse(self, fen, moves, multipv, go, newgame=True):
        if multipv != self.multipv:
            self.send(f"setoption name MultiPV value {multipv}"); self.multipv = multipv
        if newgame:
            self.newgame()
        self.send(f"position fen {fen}" + (" moves " + " ".join(moves) if moves else ""))
        t0 = time.time()
        self.send("go " + go)
        lines, last = {}, {}
        for line in self.p.stdout:
            if line.startswith("bestmove"):
                wall = (time.time() - t0) * 1000
                return {"lines": [lines[k] for k in sorted(lines)], "bestmove": line.split()[1],
                        "nodes": last.get("nodes"), "depth": last.get("depth"), "seldepth": last.get("seldepth"),
                        "time": last.get("time"), "wall_ms": round(wall)}
            if not line.startswith("info ") or line.startswith("info string"):
                continue
            t = line.split()
            for f in ("nodes", "depth", "seldepth", "time"):
                if f in t:
                    last[f] = int(t[t.index(f) + 1])
            pv = parse_info(t)
            if pv:
                lines[pv["rank"]] = pv


def parse_info(t):
    """UciEngine.parseInfo와 같은 규칙: 경계값(lowerbound/upperbound) 줄은 무시."""
    if "score" not in t:
        return None
    i = t.index("score")
    kind, v = t[i + 1], int(t[i + 2])
    if i + 3 < len(t) and t[i + 3] in ("lowerbound", "upperbound"):
        return None
    rank = int(t[t.index("multipv") + 1]) if "multipv" in t else 1
    pv = t[t.index("pv") + 1:] if "pv" in t else []
    return {"rank": rank, "kind": kind, "v": v, "pv": pv, "depth": int(t[t.index("depth") + 1])}


def placement(fen):
    sq = {}
    for i, row in enumerate(fen.split()[0].split("/")):
        f = 0
        for c in row:
            if c.isdigit():
                f += int(c)
            else:
                sq[(f, 7 - i)] = c; f += 1
    return sq


def apply(sq, mv):
    """기물 득실 계산용 수 적용 (캐슬링 룩 이동·앙파상·프로모션 처리). 합법성은 보지 않음."""
    sq = dict(sq)
    a = (ord(mv[0]) - 97, int(mv[1]) - 1); b = (ord(mv[2]) - 97, int(mv[3]) - 1)
    p = sq.pop(a)
    if p.lower() == "p" and a[0] != b[0] and b not in sq:
        sq.pop((b[0], a[1]), None)  # 앙파상
    if p.lower() == "k" and abs(a[0] - b[0]) == 2:
        rf, rt = (7, 5) if b[0] > a[0] else (0, 3)
        sq[(rt, a[1])] = sq.pop((rf, a[1]))
    if len(mv) == 5:
        p = mv[4].upper() if p.isupper() else mv[4]
    sq[b] = p
    return sq


def balance(sq, white):
    s = 0
    for p in sq.values():
        s += VALUE[p.lower()] * (1 if p.isupper() == white else -1)
    return s


def material_gain(fen, moves, line):
    """GradingService.materialGain과 같은 규칙. fen+moves 포지션에서 line을 따라감."""
    sq = placement(fen)
    white = fen.split()[1] == "w"
    for m in moves:
        sq = apply(sq, m); white = not white
    root = balance(sq, white)
    plies = min(len(line), MAX_PV_PLIES)
    if plies > 1 and plies % 2 == 1:
        plies -= 1
    for m in line[:plies]:
        sq = apply(sq, m)
    return balance(sq, white) - root


def goal_of(fen, moves, best):
    if best["kind"] == "mate" and best["v"] > 0:
        return "MATE"
    return "WIN_MATERIAL" if material_gain(fen, moves, best["pv"]) >= MIN_MATERIAL_GAIN else "BEST"


def positions_from_pin(path, keys, limit, stride):
    data = json.load(open(path))
    out, seen = [], set()
    for group, res in data.items():
        for r in res:
            for i, s in enumerate(r["steps"]):
                key = f"{r['PuzzleId']}#{i + 1}"
                if keys and key not in keys:
                    continue
                if s["fen"] in seen:
                    continue
                seen.add(s["fen"])
                out.append({"label": key, "fen": s["fen"], "moves": []})
    out = out[::stride]
    return out[:limit] if limit else out


def brief(r):
    """분석 결과 요약: bestmove, 마지막 info의 nodes·depth·seldepth·time, 1순위 점수·PV"""
    if r is None:
        return None
    b = r["lines"][0] if r["lines"] else {"kind": None, "v": None, "pv": []}
    return {"bestmove": r["bestmove"], "nodes": r["nodes"], "depth": r["depth"], "seldepth": r["seldepth"], "time": r["time"],
            "wall_ms": r["wall_ms"], "score": f"{b['kind']} {b['v']}", "pv": " ".join(b["pv"]),
            "cands": [f"{l['pv'][0] if l['pv'] else '-'}:{l['kind']} {l['v']}" for l in r["lines"]]}


def server_order(a):
    """--server-order: 서버 요청과 같은 명령 순서로 대상 요청을 분석하되, 앞서 이력 요청 k개를 먼저 처리한다 (H1·H2 가리기).
    대상·이력 파일: [{"label", "fen", "move"}, ...]. 회차마다 새 프로세스(서버 생성자와 같은 초기화)에서 시작:
      이력 k개 → 대상 전부 (--vary-history면 회차마다 이력 구간을 바꿔 서로 다른 이력, 아니면 같은 이력 앞 k개)
    --reuse: 같은 프로세스로 대상 전부를 --repeat번 되풀이 (새 프로세스 첫 요청과 재사용 비교)"""
    targets = json.load(open(a.positions))
    hist = json.load(open(a.history)) if a.history else []
    path = os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")
    out = {"go": a.go, "mode": "server-order", "rows": []}
    t = a.go.split()
    limit = int(t[t.index("nodes") + 1]) if "nodes" in t else None
    for k in [int(x) for x in a.ks.split(",")]:
        for rep in range(a.repeat):
            h = hist[rep * k:(rep + 1) * k] if a.vary_history else hist[:k]
            if len(h) < k:
                print(f"# 이력 부족: k={k} rep={rep} 이력 {len(h)}", flush=True)
            eng = Engine(path, server_init=True)
            for x in h:
                eng.grade_request(x["fen"], x["move"], a.go)
            passes = a.reuse_passes
            for ps in range(passes):
                for x in targets:
                    root, after = eng.grade_request(x["fen"], x["move"], a.go)
                    row = {"k": k, "rep": rep, "pass": ps, "label": x["label"], "root": brief(root), "after": brief(after)}
                    out["rows"].append(row)
                    hit = lambda r: (r["nodes"] >= limit) if (r and limit) else None
                    print(f"k={k} rep={rep} pass={ps} {x['label']}: root {root['bestmove']} n={root['nodes']} d={root['depth']} t={root['time']} "
                          f"| after {after and after['bestmove']} n={after and after['nodes']} d={after and after['depth']} "
                          f"sd={after and after['seldepth']} t={after and after['time']} {row['after'] and row['after']['score']} "
                          f"nodes먼저 {hit(root)}/{hit(after)}", flush=True)
            eng.send("quit")
            json.dump(out, open(a.out, "w"), indent=1)
    # 요약: 대상별 after bestmove 서로 다른 값
    agg = {}
    for r in out["rows"]:
        agg.setdefault(r["label"], Counter())[(r["after"] or {}).get("bestmove")] += 1
    for lab, c in agg.items():
        print(f"# {lab}: 둔 뒤 bestmove {dict(c)}", flush=True)


def make_history(a):
    """--make-history THEME K: backend 연습 리소스 앞 K퍼즐의 (상대 첫 수 뒤 FEN, Lichess 첫 수) → positions 파일 자리에 이력 JSON 저장.
    FEN은 별도 Stockfish 프로세스의 `d`로 계산 (측정 프로세스와 무관)."""
    theme, k = a.make_history.split(":")
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    res = json.load(open(os.path.join(root, "backend/src/main/resources/puzzles", theme.lower() + ".json")))
    eng = Engine(os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish"))
    out = []
    for p in res["puzzles"][:int(k)]:
        eng.send(f"position fen {p['fen']} moves {p['moves'][0] if 'moves' in p else p['opponentFirstMove']}"); eng.send("d")
        fen = None
        for line in eng.p.stdout:
            if line.startswith("Fen:"):
                fen = line[5:].strip()
            if line.startswith("Checkers"):
                break
        sol = p["moves"][1:] if "moves" in p else p["solution"]
        out.append({"label": p["id"], "fen": fen, "move": sol[0]})
    eng.send("quit")
    json.dump(out, open(a.positions, "w"), indent=1)
    print(f"이력 {len(out)}개 → {a.positions}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("positions"); ap.add_argument("out")
    ap.add_argument("--go", default="movetime 1000"); ap.add_argument("--repeat", type=int, default=10)
    ap.add_argument("--multipv", type=int, default=5)
    ap.add_argument("--from-pin", action="store_true"); ap.add_argument("--keys", default="")
    ap.add_argument("--limit", type=int, default=0); ap.add_argument("--stride", type=int, default=1)
    ap.add_argument("--server-order", action="store_true"); ap.add_argument("--history", default="")
    ap.add_argument("--ks", default="0"); ap.add_argument("--vary-history", action="store_true")
    ap.add_argument("--reuse-passes", type=int, default=1); ap.add_argument("--make-history", default="")
    a = ap.parse_args()
    if a.make_history:
        return make_history(a)
    if a.server_order:
        return server_order(a)
    if a.from_pin:
        pos = positions_from_pin(a.positions, set(filter(None, a.keys.split(","))), a.limit, a.stride)
    else:
        pos = json.load(open(a.positions))
    t = a.go.split()
    node_limit = int(t[t.index("nodes") + 1]) if "nodes" in t else None
    eng = Engine(os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish"))
    results = []
    print(f"# go {a.go}, repeat {a.repeat}, multipv {a.multipv}, {len(pos)} 포지션", flush=True)
    for p in pos:
        moves = p.get("moves") or []
        runs = []
        for _ in range(a.repeat):
            r = eng.analyse(p["fen"], moves, a.multipv, a.go)
            best = r["lines"][0]
            r["bestGain"] = material_gain(p["fen"], moves, best["pv"])
            r["goal"] = goal_of(p["fen"], moves, best)
            r["cands"] = [l["pv"][0] for l in r["lines"] if l["pv"]]
            r["score"] = f"{best['kind']} {best['v']}"
            r["pvlen"] = len(best["pv"])
            runs.append(r)
        nodes = [r["nodes"] for r in runs]
        hit = sum(r["nodes"] >= node_limit for r in runs) if node_limit else None
        summ = {
            "nodes_min": min(nodes), "nodes_med": statistics.median(nodes), "nodes_max": max(nodes),
            "depth": sorted({r["depth"] for r in runs}), "wall_max": max(r["wall_ms"] for r in runs),
            "goals": dict(sorted({g: sum(r["goal"] == g for r in runs) for g in {r["goal"] for r in runs}}.items())),
            "bestGains": sorted({r["bestGain"] for r in runs}), "bestmoves": sorted({r["bestmove"] for r in runs}),
            "candsets": len({tuple(sorted(r["cands"])) for r in runs}), "scores": sorted({r["score"] for r in runs}),
            "pvlens": sorted({r["pvlen"] for r in runs}), "pvs": len({tuple(r["lines"][0]["pv"]) for r in runs}),
            "node_limit_hit": hit,
        }
        results.append({"label": p["label"], "fen": p["fen"], "moves": moves, "summary": summ, "runs": runs})
        print(f"{p['label']}: nodes {summ['nodes_min']}/{summ['nodes_med']:.0f}/{summ['nodes_max']} depth {summ['depth']} "
              f"wall≤{summ['wall_max']}ms goal {summ['goals']} gain {summ['bestGains']} best {summ['bestmoves']} "
              f"후보집합 {summ['candsets']}종 PV {summ['pvs']}종 길이 {summ['pvlens']} 점수 {summ['scores']}"
              + (f" nodes먼저 {hit}/{a.repeat}" if node_limit else ""), flush=True)
        json.dump({"go": a.go, "repeat": a.repeat, "multipv": a.multipv, "results": results}, open(a.out, "w"))
    eng.send("quit")
    allnodes = [r["nodes"] for x in results for r in x["runs"]]
    print(f"# 전체 nodes 최소 {min(allnodes)} 중앙 {statistics.median(allnodes):.0f} 최대 {max(allnodes)}; "
          f"goal 흔들린 포지션 {sum(len(x['summary']['goals']) > 1 for x in results)}/{len(results)}, "
          f"bestGain 흔들림 {sum(len(x['summary']['bestGains']) > 1 for x in results)}, "
          f"bestmove 흔들림 {sum(len(x['summary']['bestmoves']) > 1 for x in results)}, "
          f"후보집합 흔들림 {sum(x['summary']['candsets'] > 1 for x in results)}"
          + (f", nodes 한도 먼저 {sum(x['summary']['node_limit_hit'] for x in results)}/{len(allnodes)}" if node_limit else ""),
          flush=True)


if __name__ == "__main__":
    sys.exit(main())
