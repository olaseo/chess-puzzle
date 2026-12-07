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
# Stockfish (GPLv3): Ubuntu noble 패키지 → /usr/games/stockfish, 라이선스 /usr/share/doc/stockfish/copyright
RUN apt-get update \
 && apt-get install -y --no-install-recommends stockfish curl \
 && rm -rf /var/lib/apt/lists/*
LABEL org.opencontainers.image.title="chess-puzzle backend" \
      org.opencontainers.image.licenses="Stockfish: GPL-3.0-or-later (/usr/share/doc/stockfish/copyright)"
RUN useradd --system --create-home app
USER app
WORKDIR /app
COPY --from=build /app.jar app.jar
ENV STOCKFISH_PATH=/usr/games/stockfish
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=3 \
  CMD curl -fsS -o /dev/null http://localhost:8080/ || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
