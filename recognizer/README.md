# recognizer — 화면 캡쳐 → FEN 배치 (Python + FastAPI)

API 형식: docs/API.md "인식 서버". 방식과 이유: docs/DECISIONS.md "인식 서버 1차", "책 다이어그램 기물 읽기". 검증: docs/VERIFICATION.md.

## 실행
```
pip install -r requirements-dev.txt
python3 -m uvicorn app.main:app --port 8001      # POST http://localhost:8001/recognize (multipart: image, orientation) → {image, boards: [...]}
                                                  # 웹 화면은 backend의 /api/recognize 중계로 부름 (backend 설정 recognizer.url)
python3 -m pytest -q                              # 테스트 (엔진·브라우저 불필요)
```

## 구조
- app/recognize.py : 판 찾기 → 칸 분류(템플릿 합성 비교) → 방향 추정 → 배치. 책·PDF 다이어그램으로 보이면 app/book.py로 칸을 읽음
- app/book.py      : 책 다이어그램 칸 읽기 (점유 → 크기·위치 탐색 템플릿 매칭 → 몸통 어두움으로 색 → 킹 개수 규칙)
- app/main.py      : FastAPI (`POST /recognize`, `GET /health`), 오류 형식은 backend와 같음
- app/templates/cburnett/ : 기물 템플릿 PNG 12장 (아래 라이선스)
- tools/render.html, tools/render.cjs : cm-chessboard로 판·기물을 렌더 (템플릿·테스트 이미지 생성)
- tests/ : 픽스처 이미지 + 기대 배치 (tests/fixtures/README.md)

## 템플릿 다시 만들기
저장소 루트에서 `python3 -m http.server 8765 --bind 127.0.0.1 &` 후
`node recognizer/tools/render.cjs jobs.json` — jobs.json은 `[{"out": "recognizer/app/templates/cburnett/wk.png", "query": "piece=wk&px=160", "transparent": true}, ...]`
(w/b × k,q,r,b,n,p 12개). node에서 전역 playwright를 쓰려면 `NODE_PATH=$(npm root -g)`.

## 라이선스
- 기물 그림(app/templates/cburnett/*.png, 테스트 픽스처 속 기물): Cburnett·Rfc1394 / Wikimedia Commons, shaack 수정(cm-chessboard) — **CC BY-SA 3.0**.
  frontend/vendor/cm-chessboard/assets/pieces/standard.svg를 PNG로 렌더한 것. 수정해 배포하면 같은 라이선스.
- 테스트 포지션: Lichess 퍼즐 DB (CC0).
