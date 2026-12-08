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

VALUE = {"p": 1, "n": 3, "b": 3, "r": 5, "q": 9, "k": 0}
MAX_PV_PLIES = 12
MIN_MATERIAL_GAIN = 2


class Engine:
    def __init__(self, path):
        self.p = subprocess.Popen([path], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, bufsize=1)
        self.send("uci"); self.until("uciok")
        self.send("setoption name Threads value 1")
        self.send("setoption name Hash value 16")
        self.multipv = None

    def send(self, s):
        self.p.stdin.write(s + "\n"); self.p.stdin.flush()

    def until(self, prefix):
        for line in self.p.stdout:
            if line.startswith(prefix):
                return line

    def analyse(self, fen, moves, multipv, go):
        if multipv != self.multipv:
            self.send(f"setoption name MultiPV value {multipv}"); self.multipv = multipv
        self.send("ucinewgame"); self.send("isready"); self.until("readyok")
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


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("positions"); ap.add_argument("out")
    ap.add_argument("--go", default="movetime 1000"); ap.add_argument("--repeat", type=int, default=10)
    ap.add_argument("--multipv", type=int, default=5)
    ap.add_argument("--from-pin", action="store_true"); ap.add_argument("--keys", default="")
    ap.add_argument("--limit", type=int, default=0); ap.add_argument("--stride", type=int, default=1)
    a = ap.parse_args()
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
