"""여러 수 메이트 퍼즐을 API로 끝까지 풀어 보는 확인 스크립트 (서버를 먼저 띄울 것: cd backend && ./gradlew bootRun).

내 수 = Stockfish 깊은 최선수(5초), 상대 수 = API의 opponentReply, 다음 요청은 응수 반영 FEN + mateIn-1.
모든 수가 CORRECT이고 메이트로 끝나야 정상. 사용: python3 experiments/long_mate_flow.py [반복 횟수]
포지션의 메이트 수는 Stockfish 8초 분석으로 확인한 값 (KQK/KRK 무작위 생성 + 희생이 있는 중반 무작위 생성).
"""
import os, subprocess, json, urllib.request, time, sys
p = subprocess.Popen([os.environ.get('STOCKFISH_PATH', '/usr/games/stockfish')], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
def send(s): p.stdin.write(s+"\n"); p.stdin.flush()
send("uci")
def best(fen, ms=5000):
    send("ucinewgame"); send(f"position fen {fen}"); send(f"go movetime {ms}")
    for l in p.stdout:
        if l.startswith('bestmove'): return l.split()[1]
def apply(fen, moves):
    send(f"position fen {fen} moves {' '.join(moves)}"); send("d")
    for l in p.stdout:
        if l.startswith('Fen:'): f=l[5:].strip()
        if l.startswith('Checkers'): return f
def grade(fen, move, mateIn):
    body={"fen":fen,"move":move,"goal":"MATE"}
    if mateIn: body["mateIn"]=mateIn
    req=urllib.request.Request("http://localhost:8080/api/grade", json.dumps(body).encode(), {"Content-Type":"application/json"})
    t=time.time(); r=json.load(urllib.request.urlopen(req, timeout=30)); return r, time.time()-t
POS=[("Q4","8/5K2/8/8/k7/8/1Q6/8 w - - 0 1",4),("R4","8/7k/8/7K/8/8/8/R7 w - - 0 1",4),
     ("Q5","8/8/8/8/7k/8/7K/3Q4 w - - 0 1",5),("R5","8/1k6/8/2K5/5R2/8/8/8 w - - 0 1",5),
     ("Q6","8/k7/8/3Q4/8/6K1/8/8 w - - 0 1",6),("R6","8/5k2/8/5K2/8/1R6/8/8 w - - 0 1",6),
     ("T4","6k1/5p2/4P1p1/5p2/8/1R1Q3r/1N3PPP/6K1 w - - 0 1",4),("T5","7k/6pp/3qR1P1/5r2/8/2Q5/5P1P/7K w - - 0 1",5),
     ("T6","6k1/6pp/2q1rpP1/8/1P6/4RQ1P/6P1/7K w - - 0 1",6)]
runs=int(sys.argv[1]) if len(sys.argv)>1 else 1
for name,fen0,n in POS:
    for run in range(runs):
        fen,mateIn,line,verdicts,times=fen0,n,[],[],[]
        while True:
            mv=best(fen); r,dt=grade(fen,mv,mateIn); times.append(dt)
            verdicts.append(r["verdict"]); line.append(mv)
            if r["verdict"]=="WRONG": line.append(f"[WRONG played={r['playedEval']} limit={mateIn} best={r['bestEval']}]")
            if r["puzzleFinished"]: break
            line.append(r["opponentReply"].upper())
            fen=apply(fen,[mv,r["opponentReply"]]); mateIn=r["mateIn"]-1
        mated = r["verdict"]!="WRONG" and "체크메이트" in r["feedback"]
        print(f"{name} run{run+1}: {' '.join(verdicts)} | steps={len(verdicts)} mated={mated} | max {max(times):.1f}s | {' '.join(line)}", flush=True)
