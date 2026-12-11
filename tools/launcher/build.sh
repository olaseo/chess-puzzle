#!/usr/bin/env bash
# Windows용 실행기 빌드 (리눅스·맥에서 교차 컴파일, Go 1.24+). 결과: 저장소 루트의 chess-puzzle-start.exe (커밋 대상)
# 사용: bash tools/launcher/build.sh   → 실행기 소스를 고쳤으면 다시 빌드해 exe도 함께 커밋
set -euo pipefail
cd "$(dirname "$0")"
OUT=../../chess-puzzle-start.exe
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w" -o "$OUT" .
ls -l "$OUT"
sha256sum "$OUT"
