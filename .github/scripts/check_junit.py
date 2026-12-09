"""JUnit XML 결과를 합산해 건너뜀이 있거나 테스트가 0개면 실패한다 (CI, docs/DECISIONS.md "CI (GitHub Actions)").

엔진 테스트는 Stockfish가 없으면 건너뛰므로(CLAUDE.md "통과가 아니라 건너뜀이 아닌지"), 설치가 조용히 깨져도 초록으로 보이지 않게 한다.
사용: python3 .github/scripts/check_junit.py <이름> <XML 파일...>
  Gradle(build/test-results/test/*.xml, 루트 <testsuite>)·pytest(--junitxml, 루트 <testsuites>) 둘 다 읽음.
  GITHUB_STEP_SUMMARY가 있으면 합계 한 줄과 건너뛴 테스트 이름을 job 요약에 적음.
"""
import os, sys, xml.etree.ElementTree as ET

name, paths = sys.argv[1], sys.argv[2:]
tot = {"tests": 0, "skipped": 0, "failures": 0, "errors": 0}
skipped_names = []
for p in paths:
    root = ET.parse(p).getroot()
    suites = [root] if root.tag == "testsuite" else root.iter("testsuite")
    for s in suites:
        for k in tot: tot[k] += int(s.get(k, 0))
        for c in s.iter("testcase"):
            if c.find("skipped") is not None: skipped_names.append(f"{c.get('classname')}.{c.get('name')}")
ok = tot["tests"] > 0 and tot["skipped"] == 0 and tot["failures"] == 0 and tot["errors"] == 0
line = (f"{name}: 테스트 {tot['tests']}, 건너뜀 {tot['skipped']}, 실패 {tot['failures']}, 오류 {tot['errors']} "
        f"(XML {len(paths)}개) → {'OK' if ok else '실패'}")
print(line)
for n in skipped_names: print("  건너뜀:", n)
if os.environ.get("GITHUB_STEP_SUMMARY"):
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
        f.write(f"- {line}\n" + "".join(f"  - 건너뜀: `{n}`\n" for n in skipped_names))
if not ok:
    if tot["skipped"]: print(f"::error::{name}: 건너뛴 테스트 {tot['skipped']}개 — Stockfish 설치 등 확인 (건너뜀은 통과가 아님)")
    if tot["tests"] == 0: print(f"::error::{name}: 테스트 결과가 0개")
    sys.exit(1)
