#!/usr/bin/env bash
# 클라우드 세션(에이전트 프록시 뒤)에서 docker compose 이미지를 빌드한다. 저장소 Dockerfile은 그대로 두고
# 임시 폴더에 "프록시 CA 신뢰 + 프록시 경유"만 더한 사본을 만들어 같은 태그(chess-puzzle-backend/-recognizer)로 빌드.
# 실행 이미지에는 CA·프록시 설정을 남기지 않음(backend는 마지막에 CA 제거, recognizer는 빌드 단계에서만 사용).
# PC(Windows Docker Desktop 등)에서는 필요 없음 — 그냥 `docker compose up --build`.
#
# 사용 (저장소 루트에서):
#   (dockerd > /tmp/dockerd.log 2>&1 &)      # 데몬이 안 떠 있으면
#   bash experiments/docker_cloud_build.sh
#   docker compose up -d --no-build
#   node frontend/e2e/recognize_flow.cjs http://localhost:18080/
#   docker compose down
set -euo pipefail
CA=${CA:-/root/.ccr/agent-proxy-ca.crt}
PROXY=${HTTPS_PROXY:-http://127.0.0.1:38561}
HOSTPORT=${PROXY#http://}; PHOST=${HOSTPORT%%:*}; PPORT=${HOSTPORT##*:}
S=$(mktemp -d)
trap 'rm -rf "$S"' EXIT
cp "$CA" "$S/ccr.crt"
python3 - "$S" "$PHOST" "$PPORT" <<'PY'
import sys
S, P, PORT = sys.argv[1:]
def sub(s, a, b):
    assert s.count(a) == 1, a
    return s.replace(a, b)
b = open('backend/Dockerfile').read()
b = sub(b, 'FROM eclipse-temurin:21-jdk-noble AS build\n',
        'FROM eclipse-temurin:21-jdk-noble AS build\n'
        'COPY --from=ccr ccr.crt /tmp/ccr.crt\n'
        'RUN keytool -importcert -noprompt -alias ccr -file /tmp/ccr.crt -cacerts -storepass changeit\n'
        f'ENV JAVA_TOOL_OPTIONS="-Dhttps.proxyHost={P} -Dhttps.proxyPort={PORT}"\n')
b = sub(b, 'FROM eclipse-temurin:21-jre-noble\n',
        'FROM eclipse-temurin:21-jre-noble\nCOPY --from=ccr ccr.crt /usr/local/share/ca-certificates/ccr.crt\n')
b = sub(b, ' && rm -rf /var/lib/apt/lists/*\n',
        f' && rm -rf /var/lib/apt/lists/* && update-ca-certificates\nENV https_proxy=http://{P}:{PORT}\n')
b = sub(b, 'RUN useradd --system --create-home app',
        'ENV https_proxy=\nRUN rm /usr/local/share/ca-certificates/ccr.crt && update-ca-certificates --fresh > /dev/null\n'
        'RUN useradd --system --create-home app')
open(f'{S}/backend.Dockerfile', 'w').write(b)
r = open('recognizer/Dockerfile').read()
r = sub(r, 'RUN pip install -r requirements.txt',
        'COPY --from=ccr ccr.crt /tmp/ccr.crt\n'
        'RUN cat /etc/ssl/certs/ca-certificates.crt /tmp/ccr.crt > /tmp/bundle.crt'
        f' && PIP_CERT=/tmp/bundle.crt https_proxy=http://{P}:{PORT} pip install -r requirements.txt'
        ' && rm /tmp/ccr.crt /tmp/bundle.crt')
open(f'{S}/recognizer.Dockerfile', 'w').write(r)
PY
docker build --network host --build-context ccr="$S" -f "$S/recognizer.Dockerfile" -t chess-puzzle-recognizer .
docker build --network host --build-context ccr="$S" -f "$S/backend.Dockerfile" -t chess-puzzle-backend .
