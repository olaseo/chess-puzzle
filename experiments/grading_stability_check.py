"""채점 흔들림 비교: lichess_pin_check.py 결과 JSON 여러 개(같은 표본·같은 코드로 반복 실행)를 (퍼즐, 수)마다 비교한다.

사용:
  python3 experiments/grading_stability_check.py run1.json run2.json run3.json
      → 회차 사이 흔들림: goal·verdict·acceptedMoves(집합)·bestMove·bestMaterialGain이 회차마다 다른 (퍼즐, 수) 수와 목록,
        회차 두 개씩 짝지은 불일치 수, 회차별 verdict·goal 분포, 응답 시간(평균·최대)
  python3 experiments/grading_stability_check.py run1.json run2.json run3.json --vs after1.json after2.json after3.json
      → 위를 두 묶음 각각 + 묶음 사이 비교 (각 묶음의 다수결 값이 다른 (퍼즐, 수) 목록: verdict·goal·acceptedMoves)

입력 형식: lichess_pin_check.py 출력 {"pin": [{"PuzzleId", "steps": [{"fen", "move", "verdict", "goal",
  "acceptedMoves", "bestMove", "bestMaterialGain", "ms", ...}]}], "control": [...]}.
acceptedMoves·ms 등은 2026-12-07 이후 lichess_pin_check.py만 기록한다 (이전 결과는 None으로 비교됨).
"""
import json
import sys
from collections import Counter
from itertools import combinations

FIELDS = ("goal", "verdict", "acceptedMoves", "bestMove", "bestMaterialGain")


def load(path):
    """{(그룹, 퍼즐, 수 번호, 수): step}"""
    data = json.load(open(path))
    out = {}
    for group, res in data.items():
        for r in res:
            for i, s in enumerate(r["steps"]):
                out[(group, r["PuzzleId"], i, s["move"])] = s
    return out


def value(step, field):
    v = step.get(field)
    if field == "acceptedMoves" and v is not None:
        return tuple(sorted(v))  # 순서(MultiPV 순위)는 보지 않고 집합으로
    return v


def unstable(runs):
    """필드별로 회차마다 값이 다른 키 목록."""
    keys = sorted(set.intersection(*(set(r) for r in runs)))
    out = {f: [] for f in FIELDS}
    for k in keys:
        for f in FIELDS:
            vals = [value(r[k], f) for r in runs]
            if len(set(vals)) > 1:
                out[f].append((k, vals))
    return keys, out


def short(k):
    group, pid, i, mv = k
    return f"{pid}#{i + 1} {mv}" + (" (대조군)" if group == "control" else "")


def fmt(v):
    if isinstance(v, tuple):
        return "{" + ",".join(v) + "}"
    return str(v)


def report(name, paths):
    runs = [load(p) for p in paths]
    keys, bad = unstable(runs)
    print(f"=== {name}: {len(paths)}회, 공통 (퍼즐, 수) {len(keys)}개 ===")
    for i, r in enumerate(runs):
        v = Counter(s["verdict"] for s in r.values())
        g = Counter(s["goal"] for s in r.values())
        ms = [s["ms"] for s in r.values() if s.get("ms") is not None]
        err = sum(s.get("error") is not None for s in r.values())
        t = f", 응답 평균 {sum(ms) / len(ms):.0f}ms 최대 {max(ms)}ms" if ms else ""
        print(f"  회차 {i + 1}: verdict {dict(sorted(v.items()))}, goal {dict(sorted(g.items()))}, 오류 {err}{t}")
    print("  회차 짝별 불일치 수 (goal / verdict / acceptedMoves):")
    for a, b in combinations(range(len(runs)), 2):
        cnt = [sum(value(runs[a][k], f) != value(runs[b][k], f) for k in keys)
               for f in ("goal", "verdict", "acceptedMoves")]
        print(f"    {a + 1} vs {b + 1}: {cnt[0]} / {cnt[1]} / {cnt[2]}")
    any_main = {k for f in ("goal", "verdict", "acceptedMoves") for k, _ in bad[f]}
    print(f"  {len(runs)}회 중 한 번이라도 다른 (퍼즐, 수): goal {len(bad['goal'])}, verdict {len(bad['verdict'])}, "
          f"acceptedMoves {len(bad['acceptedMoves'])}, (셋 중 하나라도) {len(any_main)}  | 참고: bestMove {len(bad['bestMove'])}, "
          f"bestMaterialGain {len(bad['bestMaterialGain'])}")
    for f in FIELDS:
        for k, vals in bad[f]:
            print(f"    [{f}] {short(k)}: " + " | ".join(fmt(v) for v in vals))
    return runs, keys


def majority(runs, k, f):
    return Counter(value(r[k], f) for r in runs).most_common(1)[0][0]


def main():
    args = sys.argv[1:]
    if "--vs" in args:
        i = args.index("--vs")
        a, b = args[:i], args[i + 1:]
    else:
        a, b = args, []
    ra, ka = report("A", a)
    if not b:
        return
    rb, kb = report("B", b)
    keys = sorted(set(ka) & set(kb))
    print(f"=== A vs B (각 묶음 다수결 값), 공통 {len(keys)}개 ===")
    for f in ("verdict", "goal", "acceptedMoves"):
        diff = [(k, majority(ra, k, f), majority(rb, k, f)) for k in keys if majority(ra, k, f) != majority(rb, k, f)]
        print(f"  {f}: {len(diff)}개 다름")
        for k, x, y in diff:
            print(f"    {short(k)}: {fmt(x)} → {fmt(y)}")


if __name__ == "__main__":
    main()
