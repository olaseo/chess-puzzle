"""메이트 판정에 필요한 노드 수: long_mate_boundary.py 결과에서 기대 OK(N수 이내 메이트)인 수마다,
서버와 같은 순서(ucinewgame → 루트 MultiPV 5 분석 → 해시 유지한 채 둔 뒤 MultiPV 1 분석)로 노드 한도를 바꿔 가며
둔 뒤 분석이 "mateIn 이내 메이트"를 찾는지 본다. 서버 불필요 (Stockfish 직접). 측정 중 다른 무거운 작업 금지.

사용: python3 experiments/mate_node_sweep.py long_mate_boundary_결과.json
출력: 수마다 노드 격자별 o(찾음)/.(못 찾음)과, 그 이상에서 계속 찾는 최소 노드 수.
"""
import json
import sys
sys.path.insert(0, 'experiments')
import engine_determinism_probe as P
class E(P.Engine):
    def analyse_keep(self, fen, moves, multipv, go):
        orig = self.send
        def send(c):
            if c in ("ucinewgame",): return
            orig(c)
        self.send = send
        try: return self.analyse(fen, moves, multipv, go)
        finally: self.send = orig
e = E('/usr/games/stockfish')
ok = [x for x in json.load(open(sys.argv[1])) if x['expect'] == 'OK']
FEN = {"Q4":"8/5K2/8/8/k7/8/1Q6/8 w - - 0 1","R4":"8/7k/8/7K/8/8/8/R7 w - - 0 1","Q5":"8/8/8/8/7k/8/7K/3Q4 w - - 0 1","R5":"8/1k6/8/2K5/5R2/8/8/8 w - - 0 1","Q6":"8/k7/8/3Q4/8/6K1/8/8 w - - 0 1","R6":"8/5k2/8/5K2/8/1R6/8/8 w - - 0 1","T4":"6k1/5p2/4P1p1/5p2/8/1R1Q3r/1N3PPP/6K1 w - - 0 1","T5":"7k/6pp/3qR1P1/5r2/8/2Q5/5P1P/7K w - - 0 1","T6":"6k1/6pp/2q1rpP1/8/1P6/4RQ1P/6P1/7K w - - 0 1"}
grid = [100000, 200000, 250000, 300000, 350000, 400000, 450000, 500000, 600000, 700000, 800000, 1000000]
for x in ok:
    row = []
    for n in grid:
        e.analyse(FEN[x['pos']], [], 5, f"nodes {n} movetime 5000")  # 서버 순서: 루트 분석(ucinewgame 포함) 뒤
        r = e.analyse_keep(FEN[x['pos']], [x['move']], 1, f"nodes {n} movetime 5000")  # 해시 유지한 채 둔 뒤 분석
        b = r['lines'][0]
        # 둔 뒤 = 상대 차례: mate -k 이면 둔 쪽 기준 k+1수 메이트
        good = b['kind'] == 'mate' and b['v'] < 0 and (-b['v'] + 1) <= x['n']
        row.append('o' if good else '.')
    first = next((g for g, c in zip(grid, row) if c == 'o' and all(cc == 'o' for cc in row[grid.index(g):])), None)
    print(x['pos'], x['move'], 'n=%d' % x['n'], ''.join(row), '안정적으로 찾는 최소', first, flush=True)
print('grid', grid)
