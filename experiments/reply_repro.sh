#!/usr/bin/env bash
# 서버 응수 재현: 서버를 새로 띄우고 theme_puzzle_flow.py replies를 한 번 돌리기를 N번 반복 (docs/VERIFICATION.md "서버 응수 결정성").
# 사용: bash experiments/reply_repro.sh <N> <결과.json> <replies 인자...>
#   예: bash experiments/reply_repro.sh 10 /home/user/lichess/rep/a.json --rounds 3 --label fresh DISCOVERED_ATTACK:5e7cj PIN:0XP2X
#   SERVER_ARGS="--engine.analysis-time-ms=2000"처럼 서버 설정을 덮어쓸 수 있음 (대안 비교용)
#   SECOND="<replies 인자...>"를 주면 같은 서버에서 이어서 한 번 더 돌림 (예: 동시 요청 뒤 순차 요청)
# 저장소 루트에서 실행. jar는 미리 빌드(cd backend && ./gradlew bootJar). 서버 로그 <결과.json>.server.log (실행 전체를 이어 붙임 — WARN 줄 = 시간 상한에 먼저 닿은 분석)
set -u
N=$1; OUT=$2; shift 2
JAR=${JAR:-backend/build/libs/chess-puzzle-backend-0.1.0.jar}   # JAR=다른 빌드 (전후 비교)
LOG="$OUT.server.log"
: > "$LOG"
for i in $(seq 1 "$N"); do
  pkill -f '^java .*-jar' ; sleep 2
  # shellcheck disable=SC2086
  nohup java -jar "$JAR" ${SERVER_ARGS:-} >> "$LOG" 2>&1 &
  for t in $(seq 1 60); do curl -fs "localhost:8080/api/puzzles/random?theme=FORK" > /dev/null && break; sleep 1; done
  echo "== 서버 실행 $i/$N"
  python3 experiments/theme_puzzle_flow.py replies "$OUT" "$@" | grep -v '^전체\|^/home'
  if [ -n "${SECOND:-}" ]; then
    # shellcheck disable=SC2086
    python3 experiments/theme_puzzle_flow.py replies "$OUT" $SECOND | grep -v '^전체\|^/home'
  fi
done
pkill -f '^java .*-jar'
python3 experiments/theme_puzzle_flow.py summary-replies "$OUT" | tail -1
echo "시간 상한에 먼저 닿은 분석(WARN): $(grep -c '시간 상한에 닿음' "$LOG")"
