"""인식 속도 비교 (같은 입력, 인식기 코드 두 벌을 번갈아): 책 페이지 recognize_all 3회 평균, 사이트 렌더 recognize 평균.

사용 (저장소 루트에서):
  git worktree add /tmp/old <비교할 커밋>      # 변경 전 코드
  python3 experiments/recognizer_speed.py <recognizer 폴더> <렌더 폴더(recognizer_check.py 작업 폴더)> [개수=60]
  예: python3 experiments/recognizer_speed.py /tmp/old/recognizer /tmp/rc_42 60   →  python3 ... recognizer /tmp/rc_42 60 → 다시 반복
책 이미지는 recognizer/local/ (저장소 밖, 커밋 금지). 한 줄 JSON으로 결과를 출력한다. 측정은 동시에 돌리지 않는다.
"""
import glob, json, os, sys, time
import cv2

rec = os.path.abspath(sys.argv[1]); renders = sys.argv[2]; n = int(sys.argv[3]) if len(sys.argv) > 3 else 60
sys.path.insert(0, rec)
import app.recognize as R  # noqa: E402

LOCAL = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "recognizer", "local")
out = {"recognizer": rec}
for f in ("20261207_064901.jpg", "20261207_064919.jpg", "20261207_064926.jpg", "image.png"):
    img = cv2.imread(os.path.join(LOCAL, f))
    R.recognize_all(img)  # 템플릿 캐시 데우기
    t = time.time()
    for _ in range(3):
        R.recognize_all(img)
    out[f] = round((time.time() - t) / 3, 2)
files = sorted(glob.glob(os.path.join(renders, "*_in.png")))[:n]
t = time.time()
for p in files:
    try:
        R.recognize(cv2.imread(p))
    except R.BoardNotFound:
        pass
out[f"render{len(files)}_ms"] = round((time.time() - t) / max(1, len(files)) * 1000)
print(json.dumps(out, ensure_ascii=False))
