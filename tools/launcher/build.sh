#!/usr/bin/env bash
# Windows용 실행기 빌드 (리눅스·맥에서 교차 컴파일, Go 1.24+). 결과: tools/launcher/dist/chess-puzzle-start.exe
# 사용: bash tools/launcher/build.sh   → exe를 저장소 루트(docker-compose.yml 옆)에 두고 더블클릭
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p dist
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" -o dist/chess-puzzle-start.exe .
ls -l dist/chess-puzzle-start.exe
sha256sum dist/chess-puzzle-start.exe
