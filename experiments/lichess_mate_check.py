"""Lichess 실제 메이트 퍼즐(CC0)로 여러 수 채점 흐름을 검증한다. 서버를 먼저 띄울 것 (cd backend && ./gradlew bootRun).

입력: Lichess 퍼즐 CSV 행을 담은 JSON ({"mateIn2": [{PuzzleId, FEN, Moves, ...}], ...})
  - FEN은 상대가 첫 수(Moves[0])를 두기 전 포지션 → 퍼즐 시작 = FEN + Moves[0], 정답 수순 = Moves[1:]
  - 제한 수 N = 정답 수순에서 내 수의 개수

검사 1 (정답 흐름): Lichess 정답 수를 둔다. 서버 응수(opponentReply)가 Lichess 수순과 갈라지면 그 뒤로는
  Stockfish 깊은 분석(5초) 최선수로 이어 둔다. 기대: 모든 수 CORRECT/ACCEPTED, 메이트로 종료.
  갈라진 뒤 WRONG이면 내 수를 10초 분석으로 다시 재서 "풀이 스크립트 실수"인지 "서버 오판"인지 구분한다.
검사 2 (다른 첫 수): Stockfish 후보 중 정답이 아닌 첫 수를 두고, 10초 분석으로 잰 실제 메이트 길이로 기대 판정을 정한다
  (N수 이내 메이트면 CORRECT, 아니면 WRONG) → 서버 판정과 비교.

사용: python3 experiments/lichess_mate_check.py sample.json [결과.json]
"""
import os, subprocess, json, urllib.request, time, sys

SF = subprocess.Popen([os.environ.get("STOCKFISH_PATH", "/usr/games/stockfish")],
                      stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
def send(s): SF.stdin.write(s + "\n"); SF.stdin.flush()
send("uci")

def analyse(fen, moves=(), ms=5000, multipv=1):
    """[(첫 수, ('mate'|'cp', 값))...], 둔 쪽(차례인 쪽) 기준"""
    send(f"setoption name MultiPV value {multipv}"); send("ucinewgame")
    send(f"position fen {fen} moves {' '.join(moves)}"); send(f"go movetime {ms}")
    lines = {}
    for l in SF.stdout:
        if l.startswith("info") and " score " in l and " pv " in l:
            t = l.split(); s = t.index("score")
            mp = t[t.index("multipv") + 1] if "multipv" in t else "1"
            lines[mp] = (t[t.index("pv") + 1], (t[s + 1], int(t[s + 2])))
        if l.startswith("bestmove"):
            return [lines[k] for k in sorted(lines, key=int)], l.split()[1]

def fen_after(fen, moves):
    send(f"position fen {fen} moves {' '.join(moves)}"); send("d")
    for l in SF.stdout:
        if l.startswith("Fen:"): f = l[5:].strip()
        if l.startswith("Checkers"): return f

def mate_length_after(fen, move, ms=10000):
    """move를 둔 뒤 둔 쪽이 메이트하기까지 걸리는 총 수(방금 수 포함). 메이트 아니면 None."""
    lines, bm = analyse(fen, [move], ms)
    if bm == "(none)":
        f = fen_after(fen, [move]); send(f"position fen {f}"); send("d")
        checkers = None
        for l in SF.stdout:
            if l.startswith("Checkers:"): checkers = l.split(":", 1)[1].strip(); break
        return 1 if checkers else None
    kind, v = lines[0][1]
    return (-v + 1) if kind == "mate" and v < 0 else None

def grade(fen, move, mate_in):
    body = {"fen": fen, "move": move, "goal": "MATE"}
    if mate_in: body["mateIn"] = mate_in
    req = urllib.request.Request("http://localhost:8080/api/grade", json.dumps(body).encode(),
                                 {"Content-Type": "application/json"})
    t = time.time()
    try:
        r = json.load(urllib.request.urlopen(req, timeout=30))
    except urllib.error.HTTPError as e:
        r = {"verdict": "HTTP_%d" % e.code, "error": e.read().decode()[:200], "puzzleFinished": True}
    return r, time.time() - t

def solve_flow(start, sol, n):
    fen, mate_in, k, diverged, steps, maxt = start, n, 0, None, [], 0
    while True:
        mv = sol[k] if diverged is None else analyse(fen, ms=5000)[1]
        r, dt = grade(fen, mv, mate_in); maxt = max(maxt, dt)
        steps.append(f"{mv}:{r['verdict']}")
        if r["verdict"] not in ("CORRECT", "ACCEPTED"):
            real = mate_length_after(fen, mv)
            cause = "solver" if diverged is not None and (real is None or real > mate_in) else "SERVER"
            return {"ok": False, "steps": steps, "diverged": diverged, "fail_cause": cause,
                    "fail": {"fen": fen, "move": mv, "mateIn": mate_in, "deep_total": real,
                             "played": r.get("playedEval"), "best": r.get("bestEval"), "err": r.get("error")},
                    "maxt": maxt}
        if r["puzzleFinished"]:
            mated = "체크메이트" in (r.get("feedback") or "")
            return {"ok": mated, "steps": steps, "diverged": diverged, "mated": mated, "maxt": maxt,
                    "fail_cause": None if mated else "SERVER"}
        reply = r["opponentReply"]; steps.append(reply.upper())
        if diverged is None and k + 1 < len(sol) and reply != sol[k + 1]:
            diverged = {"step": k // 2 + 1, "lichess": sol[k + 1], "engine": reply}
        fen = fen_after(fen, [mv, reply]); mate_in = r["mateIn"] - 1; k += 2

def alt_first_move(start, sol, n):
    lines, _ = analyse(start, ms=3000, multipv=4)
    cands = [m for m, _ in lines if m != sol[0]]
    if not cands: return None
    mv = cands[0]
    real = mate_length_after(start, mv)
    expect = "OK" if real is not None and real <= n else "WRONG"
    r, _ = grade(start, mv, n)
    got = "OK" if r["verdict"] in ("CORRECT", "ACCEPTED") else r["verdict"]
    return {"move": mv, "deep_total": real, "expect": expect, "got": got, "match": expect == got,
            "played": r.get("playedEval")}

if __name__ == "__main__":
    data = json.load(open(sys.argv[1])); out = sys.argv[2] if len(sys.argv) > 2 else None
    results = []
    for tag, puzzles in data.items():
        for p in puzzles:
            mv = p["Moves"].split(); start = fen_after(p["FEN"], [mv[0]]); sol = mv[1:]
            n = (len(sol) + 1) // 2
            flow = solve_flow(start, sol, n); alt = alt_first_move(start, sol, n)
            res = {"id": p["PuzzleId"], "tag": tag, "rating": p["Rating"], "n": n,
                   "side": start.split()[1], "start": start, "flow": flow, "alt": alt}
            results.append(res)
            d = flow["diverged"]
            print(f"{p['PuzzleId']} {tag} n={n} {res['side']} r={p['Rating']} | flow {'OK ' if flow['ok'] else 'FAIL(' + str(flow['fail_cause']) + ')'}"
                  f" {' '.join(flow['steps'])}" + (f" | 갈라짐 {d['step']}수: lichess {d['lichess']} / 엔진 {d['engine']}" if d else "")
                  + (f" | alt {alt['move']} 실제={alt['deep_total']} 기대={alt['expect']} 서버={alt['got']}{'' if alt['match'] else ' ✗'}" if alt else "")
                  + f" | {flow['maxt']:.1f}s", flush=True)
            if out: json.dump(results, open(out, "w"), indent=1)
