"""테마 연습 퍼즐을 화면 흐름과 같은 방식으로 끝까지 풀어 본다 (docs/VERIFICATION.md "퍼즐 DB 테마 연습" ⑥).

서버 먼저: cd backend && java -jar build/libs/*.jar  (Stockfish `d`·`go`도 로컬에서 씀, python-chess 안 씀)

python3 experiments/theme_puzzle_flow.py run <THEME> <결과.json>
  - backend 리소스 puzzles/<theme>.json의 퍼즐 전부를 GET /api/puzzles/{id}?theme=로 받아
    1) Lichess FEN에 opponentFirstMove를 둔 포지션에서 Lichess 정답 첫 수를 goal·mateIn·theme 그대로 채점 (화면과 같음)
    2) puzzleFinished가 아니면 서버 응수(opponentReply)를 두고 다음 내 수를 채점 (goal = 응답 goal, mateIn - 1, theme 없음 — 화면과 같음)
       내 수: 서버 응수가 Lichess 수순과 같으면 Lichess 다음 수, 갈라지면(또는 Lichess 수순이 끝났으면) 그때부터 로컬 Stockfish 최선수
       (go nodes 500000 — 서버와 같은 노드 한도, ucinewgame)
  - 기록: 수별 verdict·goal·mateIn·내 수 출처(lichess/engine), 끝난 이유(체크메이트/MATE 아닌 목표 첫 수/WRONG/오류)
python3 experiments/theme_puzzle_flow.py summary <결과.json> [<비교할 결과.json>]
  - theme 표 한 줄 + 두 결과의 수별 차이 (반복 흔들림 확인)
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


def play(theme, pid):
    p = http("GET", f"/api/puzzles/{pid}?theme={theme}")
    sol = p["solution"]
    fen = fen_after(p["fen"], [p["opponentFirstMove"]])
    step = {"goal": p["goal"], "mateIn": p["mateIn"], "theme": p["theme"]}
    move, src, li = sol[0], "lichess", 0
    steps, end = [], None
    while True:
        body = {"fen": fen, "move": move, **{k: v for k, v in step.items() if v is not None}}
        r = http("POST", "/api/grade", body)
        s = {"fen": fen, "move": move, "src": src, "verdict": r.get("verdict"), "goal": r.get("goal"),
             "mateIn": r.get("mateIn"), "themesFound": r.get("themesFound"), "reply": r.get("opponentReply"),
             "finished": r.get("puzzleFinished"), "error": r.get("error")}
        steps.append(s)
        if s["error"]: end = "오류"; break
        if s["verdict"] == "WRONG": end = "WRONG"; break
        after = fen_after(fen, [move])
        if s["finished"] or not s["reply"]:
            end = "체크메이트" if legal_count(after) == 0 else ("목표 " + str(s["goal"]) + " 첫 수로 끝" if len(steps) == 1 else "끝(메이트 아님)")
            break
        if len(steps) > 12: end = "너무 김"; break
        reply = s["reply"]
        fen = fen_after(after, [reply])
        if src == "lichess" and li + 2 < len(sol) and sol[li + 1] == reply:
            li += 2; move = sol[li]
        else:
            src = "engine"; move = engine_best(fen)
        step = {"goal": r["goal"], "mateIn": r["mateIn"] - 1 if r.get("mateIn") else None, "theme": None}
    return {"id": pid, "rating": p["rating"], "goal": p["goal"], "mateIn": p["mateIn"], "solutionLen": len(sol),
            "end": end, "steps": steps}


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
    mate = [r for r in rows if r["goal"] == "MATE"]
    print(f"{d['theme']}: 퍼즐 {len(rows)} (메이트 {len(mate)}), 첫 수 {dict(first)}, "
          f"이후 수 {len(later)} {dict(Counter(s['verdict'] for s in later))}, "
          f"엔진으로 이어 둔 수 {sum(s['src'] == 'engine' for s in later)}, 끝 {dict(Counter(r['end'] for r in rows))}, "
          f"메이트 퍼즐 체크메이트까지 {sum(r['end'] == '체크메이트' for r in mate)}/{len(mate)}")
    for r in rows:
        if r["steps"][0]["verdict"] != "CORRECT" or r["end"] in ("WRONG", "오류", "너무 김", "끝(메이트 아님)"):
            print("   ", r["id"], r["rating"], r["goal"], r["mateIn"], r["end"],
                  [(s["move"], s["src"], s["verdict"]) for s in r["steps"]])
    if other:
        o = {r["id"]: r for r in json.load(open(other))["puzzles"]}
        key = lambda r: [(s["move"], s["verdict"], s["goal"], s["mateIn"], s["reply"], tuple(s["themesFound"] or [])) for s in r["steps"]]
        diff = [r["id"] for r in rows if key(r) != key(o[r["id"]])]
        print(f"  비교 {other}: 수별 차이 퍼즐 {len(diff)} {diff[:10]}")


if __name__ == "__main__":
    if sys.argv[1] == "run": run(sys.argv[2], sys.argv[3])
    elif sys.argv[1] == "summary": summary(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
