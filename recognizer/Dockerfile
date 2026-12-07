# recognizer 이미지 (FastAPI, 이미지 → FEN). 빌드 컨텍스트는 저장소 루트:
#   docker build -f recognizer/Dockerfile -t chess-puzzle-recognizer .
# 이유: docs/DECISIONS.md "Docker 이미지·compose"
FROM python:3.13-slim-bookworm
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 PIP_DISABLE_PIP_VERSION_CHECK=1
WORKDIR /app
# opencv-python-headless 휠은 GUI 라이브러리가 필요 없어 apt 설치 없음
COPY recognizer/requirements.txt .
RUN pip install -r requirements.txt
COPY recognizer/app app
RUN useradd --system app
USER app
EXPOSE 8001
HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --retries=3 \
  CMD python -c "import urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://localhost:8001/health', timeout=2).status == 200 else 1)"
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8001"]
