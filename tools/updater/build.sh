#!/usr/bin/env bash
# Windows용 업데이트 exe 빌드 (교차 컴파일, Go 1.24+). 결과: 저장소 루트의 chess-puzzle-update.exe (커밋 대상)
set -euo pipefail
cd "$(dirname "$0")"
OUT=../../chess-puzzle-update.exe
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" -o "$OUT" .
ls -l "$OUT"
sha256sum "$OUT"
