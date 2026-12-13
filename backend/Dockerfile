# backend 이미지 (Spring Boot + Stockfish). 빌드 컨텍스트는 저장소 루트:
#   docker build -f backend/Dockerfile -t chess-puzzle-backend .
# 이유: docs/DECISIONS.md "Docker 이미지·compose"

# --- 1단계: jar 빌드 (JDK + Gradle wrapper) ---
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /src
# frontend/ 는 processResources 때 ../frontend 에서 static/ 으로 복사되므로 backend/ 와 같은 높이에 둔다
COPY backend/gradlew backend/settings.gradle backend/build.gradle backend/
COPY backend/gradle backend/gradle
WORKDIR /src/backend
# 의존성만 먼저 받아 두면 소스만 바뀐 재빌드에서 이 층을 재사용
# Windows에서 받은 저장소는 gradlew가 CRLF일 수 있음 → 리눅스 sh가 '#!/bin/sh\r'을 못 찾음. LF로 바꾼 뒤 실행
RUN --mount=type=cache,target=/root/.gradle sed -i 's/\r$//' gradlew && chmod +x gradlew \
 && ./gradlew --no-daemon dependencies -q > /dev/null
COPY backend/src src
COPY frontend /src/frontend
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar -x test \
 && cp "$(find build/libs -name "*.jar" ! -name "*-plain.jar")" /app.jar

# --- 2단계: 실행 (JRE + Stockfish) ---
FROM eclipse-temurin:21-jre-noble
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl ca-certificates \
 && rm -rf /var/lib/apt/lists/*
# Stockfish 19 (GPLv3): 공식 릴리스 universal 빌드 (실행 시 CPU에 맞는 경로 선택, glibc 2.35 이상)
# 버전·체크섬 고정. 바꿀 때는 클라우드 환경 setup script·EngineVersionTest도 함께 (docs/DECISIONS.md "Stockfish 버전 고정")
# 릴리스 tar에 같은 태그 소스(src/)·Copying.txt·AUTHORS가 들어 있어 그대로 /opt/stockfish/sf_19/stockfish/ 에 둔다 (GPLv3 대응 소스)
# TARGETARCH는 BuildKit이 채움 (Docker Desktop 기본). 비어 있으면 amd64
ARG TARGETARCH
ARG SF_TAG=sf_19
RUN set -eu; \
    case "${TARGETARCH:-amd64}" in \
      amd64) SF=stockfish-linux-x86-64-universal; SHA=9defc0d4e55d49c65a6d042f3e571a39fcea499ade6dbe741b53b8c65e03611f ;; \
      arm64) SF=stockfish-linux-arm64-universal;  SHA=fe26cfd1d9db4c8af3d21e24d9ff34cacb31c1f940085a7583da11796f2bac01 ;; \
      *) echo "지원하지 않는 아키텍처: ${TARGETARCH}" >&2; exit 1 ;; \
    esac; \
    curl -fsSL -o /tmp/sf.tar.gz "https://github.com/official-stockfish/Stockfish/releases/download/${SF_TAG}/${SF}.tar.gz"; \
    echo "${SHA}  /tmp/sf.tar.gz" | sha256sum -c -; \
    mkdir -p /opt/stockfish/${SF_TAG} /usr/games; \
    tar -xzf /tmp/sf.tar.gz -C /opt/stockfish/${SF_TAG}; \
    rm /tmp/sf.tar.gz; \
    ln -sf /opt/stockfish/${SF_TAG}/stockfish/${SF} /usr/games/stockfish; \
    ln -sf /usr/games/stockfish /usr/local/bin/stockfish; \
    /usr/games/stockfish compiler | head -1
LABEL org.opencontainers.image.title="chess-puzzle backend" \
      org.opencontainers.image.licenses="Stockfish 19: GPL-3.0-or-later (/opt/stockfish/sf_19/stockfish/Copying.txt, 소스 같은 폴더 src/)"
# /data/review-cache: 대국 분석 저장 폴더, /data/profile: 내 기록 (compose가 볼륨을 붙임 — 새 볼륨은 이 폴더의 소유자를 물려받으므로 app 소유로 만들어 둔다)
RUN useradd --system --create-home app && mkdir -p /data/review-cache /data/profile && chown app /data/review-cache /data/profile
USER app
WORKDIR /app
COPY --from=build /app.jar app.jar
ENV STOCKFISH_PATH=/usr/games/stockfish
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=3 \
  CMD curl -fsS -o /dev/null http://localhost:8080/ || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
