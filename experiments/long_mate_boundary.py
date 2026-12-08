"""4~6수 메이트 포지션(long_mate_flow.py의 9개)에서 첫 수 경계 검사. 서버를 먼저 띄울 것.

Lichess 표본(lichess_boundary_check.py)에는 "느리지만 메이트"인 후보가 없어서 경계를 실제로 시험하지 못한다.
이 9개(KQK·KRK·희생 중반)에는 N수 이내 다른 메이트와 N수를 넘는 느린 메이트가 많다.
각 포지션에서 Stockfish MultiPV 8(4초)의 후보 첫 수마다 둔 뒤 포지션을 10초 분석해 실제 메이트 길이를 재고
  - N수 이내 메이트 → 기대 OK(CORRECT/ACCEPTED)
  - N수 초과 메이트 또는 메이트 아님 → 기대 WRONG
으로 정한 뒤 서버에 goal=MATE, mateIn=N으로 3번씩 채점 요청해 비교한다.
기대값의 깊은 분석도 시간 기준이라 경계 수(실제 길이가 N 근처)는 기대 자체가 흔들릴 수 있음 → 출력의 실제M 값을 함께 볼 것.

사용: PYTHONPATH=experiments python3 experiments/long_mate_boundary.py [결과.json]  (약 9포지션 × 8후보 × (10초 + 채점 3회 6초))
"""
import json
import sys

import lichess_mate_check as L

# long_mate_flow.py의 POS와 같음 (그 파일은 import하면 바로 실행되므로 복사)
POS = [("Q4", "8/5K2/8/8/k7/8/1Q6/8 w - - 0 1", 4), ("R4", "8/7k/8/7K/8/8/8/R7 w - - 0 1", 4),
       ("Q5", "8/8/8/8/7k/8/7K/3Q4 w - - 0 1", 5), ("R5", "8/1k6/8/2K5/5R2/8/8/8 w - - 0 1", 5),
       ("Q6", "8/k7/8/3Q4/8/6K1/8/8 w - - 0 1", 6), ("R6", "8/5k2/8/5K2/8/1R6/8/8 w - - 0 1", 6),
       ("T4", "6k1/5p2/4P1p1/5p2/8/1R1Q3r/1N3PPP/6K1 w - - 0 1", 4),
       ("T5", "7k/6pp/3qR1P1/5r2/8/2Q5/5P1P/7K w - - 0 1", 5),
       ("T6", "6k1/6pp/2q1rpP1/8/1P6/4RQ1P/6P1/7K w - - 0 1", 6)]

out = []
for name, fen, n in POS:
    lines, _ = L.analyse(fen, ms=4000, multipv=8)
    for mv, _ in lines:
        real = L.mate_length_after(fen, mv, 10000)
        expect = "OK" if real is not None and real <= n else "WRONG"
        got, ms = [], []
        for _ in range(3):
            g, dt = L.grade(fen, mv, n)
            got.append(("OK" if g["verdict"] in ("CORRECT", "ACCEPTED") else g["verdict"]) + "/" + str(g.get("playedEval")))
            ms.append(round(dt * 1000))
        ok = all(x.split("/")[0] == expect for x in got)
        out.append({"pos": name, "n": n, "move": mv, "real": real, "expect": expect, "got": got, "ok": ok, "ms": ms})
        print(f"{name} n={n} {mv} 실제{'M' + str(real) if real else '-'} 기대={expect} 서버={', '.join(got)} "
              f"{max(ms)}ms{'' if ok else ' ✗'}", flush=True)
print(f"done: {sum(o['ok'] for o in out)}/{len(out)} 기대 일치, 기대 OK {sum(o['expect'] == 'OK' for o in out)}, "
      f"기대 WRONG {sum(o['expect'] == 'WRONG' for o in out)}", flush=True)
if len(sys.argv) > 1:
    json.dump(out, open(sys.argv[1], "w"), indent=1)
