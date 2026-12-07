# 책 다이어그램 측정 공통: 기준(truth.json, 2026-12-07 사용자 확인)과 비교. 애매한 칸(ambiguous.json)은 뺀다
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, '.'); sys.path.insert(0, '../experiments')
from recognizer_check import squares  # noqa: E402

truth = json.load(open(os.path.join(HERE, 'truth.json')))
_amb = json.load(open(os.path.join(HERE, 'ambiguous.json')))
A_TYPE = ('20261207_064901.jpg', 'image.png')  # 점무늬 사진(A형). 나머지는 빗금(B형)


def skip(f, i):
    return set(_amb.get(f, {}).get(str(i), []))


def compare(f, i, placement, uncertain):
    """→ (틀린 칸 목록, 빈칸/기물 구분 맞은 수, 기물 수, 기물 맞은 수, 틀렸는데 불확실 표시 안 된 수, 비교한 칸 수)"""
    a, b = squares(placement), squares(truth[f][i])
    keys = [s for s in b if s not in skip(f, i)]
    wrong = [s for s in keys if a[s] != b[s]]
    occ = sum((a[s] != '.') == (b[s] != '.') for s in keys)
    pcs = sum(b[s] != '.' for s in keys); pok = sum(b[s] != '.' and a[s] == b[s] for s in keys)
    unf = sum(s not in uncertain for s in wrong)
    return wrong, occ, pcs, pok, unf, len(keys), a, b
