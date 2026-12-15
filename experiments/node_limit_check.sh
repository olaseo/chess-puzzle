#!/bin/sh
# 이 기기에서 분석 노드 한도(engine.analysis-nodes)가 시간 상한(engine.analysis-time-ms, 기본 2초)보다 먼저 닿는지 확인한다.
# 먼저 닿아야 채점 결과가 실행마다 같다 (docs/DECISIONS.md "채점 흔들림"). Python 없이 sh(dash)·Stockfish만 필요.
#
# 사용 (저장소 루트에서):
#   Docker (PowerShell·bash 공통):
#     docker compose cp experiments/node_limit_check.sh backend:/tmp/node_limit_check.sh
#     docker compose exec -T backend sh /tmp/node_limit_check.sh 500000
#   직접:    sh experiments/node_limit_check.sh 500000        (STOCKFISH=/경로/stockfish 로 엔진 지정 가능)
#   인자 = 노드 한도 N (기본 500000, application.yml engine.analysis-nodes와 같은 값으로), 둘째 인자 = 시간 상한 ms (기본 2000, engine.analysis-time-ms와 같게)
#
# 서버와 같은 설정(Threads 1, Hash 16, MultiPV 5)으로, 이 컨테이너(클라우드 4코어)에서 1초 nodes가 가장 적었던
# 포지션 6개 + 많았던 끝내기 2개를 각각 `go nodes N movetime MS`로 분석해 마지막 info의 nodes·time을 출력.
#   판정: nodes ≥ N 이면 "N 먼저"(결정적), nodes < N 이면 "시간 상한 먼저"(이 기기에서는 다시 흔들릴 수 있음).
# 다른 작업(채점 요청 등)을 하지 않을 때 돌릴 것. 약 40초.
#   포지션마다 go 뒤 5초 기다렸다 quit (2026-12-10: 2초였을 때 CPU가 바쁘면 엔진 시작이 늦어 quit이 탐색을 잘라 nodes가 작게 나온 적 있음 — VERIFICATION "서버 응수 결정성")
N=${1:-500000}
MS=${2:-2000}
SF=${STOCKFISH:-stockfish}
command -v "$SF" >/dev/null 2>&1 || SF=/usr/games/stockfish
first=0; total=0
for FEN in \
  "r4rk1/pp3ppp/5q2/2bP4/6P1/1B4P1/PP1P2P1/RNBQR2K b - - 0 17" \
  "rnbqk1nr/pp5p/3bppp1/3pN2Q/3P1B2/8/PPP2PPP/RN2KB1R w KQkq - 0 8" \
  "2kr2nr/ppp2p1p/3p1q1b/3B2p1/3PPpn1/2P3P1/PP3R1P/RNB2QK1 w - - 1 13" \
  "r1bqk2r/ppp1bp2/7p/3B2p1/3Q4/2N1PNP1/PPn2PP1/R4K1R b kq - 4 14" \
  "r5k1/p5p1/1p1p2qp/n1pP4/2P5/P1P3P1/2QN1RKP/R7 b - - 0 23" \
  "7r/Q4pk1/1p2nqp1/2p5/2NpP1R1/5r2/PPP5/2K3R1 w - - 0 38" \
  "8/8/pp1p1Kp1/1P6/4k3/8/P7/8 w - - 0 46" \
  "8/8/p1Pp2p1/p2k4/8/1P6/5K2/8 w - - 0 50"
do
  line=$( (printf 'uci\nsetoption name Threads value 1\nsetoption name Hash value 16\nsetoption name MultiPV value 5\nucinewgame\nisready\nposition fen %s\ngo nodes %s movetime %s\n' "$FEN" "$N" "$MS"; sleep 5; printf 'quit\n') \
    | "$SF" | grep '^info depth' | grep ' nodes ' | tail -1)
  nodes=$(echo "$line" | sed 's/.* nodes \([0-9]*\).*/\1/')
  ms=$(echo "$line" | sed 's/.* time \([0-9]*\).*/\1/')
  total=$((total + 1))
  if [ "$nodes" -ge "$N" ]; then first=$((first + 1)); who="N 먼저"; else who="${MS}ms 먼저 (!)"; fi
  echo "nodes $nodes  time ${ms}ms  $who  | $FEN"
done
echo "N=$N, 상한 ${MS}ms: N에 먼저 닿음 $first/$total"
