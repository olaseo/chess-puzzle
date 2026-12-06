"""Lichess 메이트 퍼즐의 경계 수 검사. lichess_mate_check.py 결과(JSON)의 시작 포지션을 쓴다. 서버를 먼저 띄울 것.

각 퍼즐에서 Stockfish 상위 10개 후보 중 정답 첫 수가 아닌 수를 10초 분석으로 메이트 길이를 잰 뒤
  - N수 이내 메이트(다른 정답) → 기대 OK(CORRECT/ACCEPTED)
  - N수 초과 메이트(느린 메이트)  → 기대 WRONG
인 수만 골라 서버에 3번씩 채점 요청한다. 메이트가 아닌 후보는 이미 lichess_mate_check.py에서 확인했으므로 뺀다.
사용: python3 experiments/lichess_boundary_check.py results.json
"""
import sys, json
import lichess_mate_check as L

res = json.load(open(sys.argv[1]))
for r in res:
    sol0 = r["flow"]["steps"][0].split(":")[0]
    lines, _ = L.analyse(r["start"], ms=4000, multipv=10)
    for mv, _ in lines:
        if mv == sol0: continue
        real = L.mate_length_after(r["start"], mv, 10000)
        if real is None: continue
        expect = "OK" if real <= r["n"] else "WRONG"
        got = []
        for _ in range(3):
            g, _ = L.grade(r["start"], mv, r["n"])
            got.append("OK" if g["verdict"] in ("CORRECT", "ACCEPTED") else g["verdict"])
            got[-1] += "/" + str(g.get("playedEval"))
        ok = all(x.split("/")[0] == expect for x in got)
        print(f"{r['id']} n={r['n']} {mv} 실제M{real} 기대={expect} 서버={', '.join(got)}{'' if ok else ' ✗'}", flush=True)
print("done", flush=True)
