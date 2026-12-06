# 외부 라이브러리 (빌드 도구 없이 그대로 포함)

| 경로 | 출처 | 버전 | 라이선스 |
|---|---|---|---|
| cm-chessboard/src, cm-chessboard/assets/*.css, markers.svg | npm `cm-chessboard` | 8.15.8 | MIT (cm-chessboard/LICENSE) |
| cm-chessboard/assets/pieces/standard.svg | 위 패키지에 포함된 기물 그림 (Wikimedia Commons, Cburnett·Rfc1394 작, shaack 수정) | — | CC BY-SA 3.0 (파일 상단 주석) |
| chess.js/chess.js | npm `chess.js` `dist/esm/chess.js` | 1.4.0 | BSD-2-Clause (chess.js/LICENSE) |

- cm-chessboard는 markers·promotion-dialog 확장만 남기고 나머지 확장은 뺐다.
- 기물 그림은 CC BY-SA 3.0 → 화면 하단에 출처 표기. 그림을 수정해 배포하면 같은 라이선스로 공개해야 함.
- 업데이트: `npm pack <패키지>@<버전>` 후 같은 파일만 교체.
