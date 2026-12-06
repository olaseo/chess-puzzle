# 실험용 스크립트 (본 코드 아님): Stockfish로 N수 메이트 퍼즐 판정이 되는지 확인
# 실행: pip install chess && python3 experiments/stockfish_grading_demo.py
# Stockfish 경로는 환경에 맞게 수정 (apt install stockfish → /usr/games/stockfish)
import chess, chess.engine
eng = chess.engine.SimpleEngine.popen_uci("/usr/games/stockfish")
LIM = chess.engine.Limit(time=0.5)

def fmt(s):
    s = s.pov(chess.WHITE)
    return f"M{s.mate()}" if s.is_mate() else f"{s.score()/100:+.2f}"

def multipv(fen, n=5):
    b = chess.Board(fen)
    print(f"\n[MultiPV 상위 {n}] {fen}")
    for i in eng.analyse(b, LIM, multipv=n):
        print(f"  {b.san(i['pv'][0]):8s} {fmt(i['score'])}")

def grade_mate(fen, move, mate_in):
    b = chess.Board(fen); side = b.turn
    m = chess.Move.from_uci(move); san = b.san(m); b.push(m)
    if b.is_checkmate():
        ok, info = mate_in >= 1, "즉시 메이트"
    else:
        s = eng.analyse(b, LIM)["score"].pov(side)
        left = mate_in - 1
        ok = s.is_mate() and 0 < s.mate() <= left
        info = f"이후 평가 {fmt(eng.analyse(b, LIM)['score'])}"
    print(f"  {mate_in}수 메이트 퍼즐에서 {san:6s} → {'정답' if ok else '오답'} ({info})")

# 1) 메이트 방법이 2개인 1수 메이트
fen1 = "7k/6pp/8/8/8/8/8/RR4K1 w - - 0 1"
multipv(fen1)
for mv in ["a1a8", "b1b8", "a1a7"]:
    grade_mate(fen1, mv, 1)

# 2) 2수 메이트: 메이트로 이어지는 수 vs 크게 이기지만 메이트가 아닌 수
fen2 = "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1 w - - 0 1"
multipv(fen2)
for mv in ["d1d8", "b2b8", "b2b7"]:
    grade_mate(fen2, mv, 2)
eng.quit()
