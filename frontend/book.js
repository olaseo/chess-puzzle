// 내 실수 복습장: 간격 반복 일정 계산과 카드 보관. 화면·저장은 dashboard.js가 한다 (여기는 DOM·시계를 쓰지 않음 — 오늘 날짜는 인자로 받음).
// 형식: {cards: {"대국#ply": {game, ply, label, step, due, seen, passed, full?}}, games: {대국: 메타 + pgn}, mastered: [익힌 카드 key]}
// full: 보통 분석에서 나온 실수(복기) — 다시 풀 때도 보통 분석으로 연다 (빠른 분석에서는 실수로 판정되지 않을 수 있음).
// 카드는 대국을 직접 들고 있다 — "내 기록"을 갱신하면 최근 대국 목록(snapshot)이 통째로 바뀌기 때문.

export const INTERVALS = [1, 3, 7, 21]   // 단계별 다음 복습까지 날 수. 마지막 간격 뒤에도 맞히면 익힌 것으로 (이유: docs/DECISIONS.md "내 실수 복습장")

export const emptyBook = () => ({cards: {}, games: {}, mastered: []})

/** "2026-12-24" + n일 */
export function addDays(date, n) {
    const [y, m, d] = date.split("-").map(Number)
    return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10)
}

/** 오늘까지 복습할 카드 key (오래 밀린 것부터) */
export function dueKeys(book, today) {
    return Object.keys(book.cards).filter(k => book.cards[k].due <= today)
        .sort((a, b) => book.cards[a].due < book.cards[b].due ? -1 : book.cards[a].due > book.cards[b].due ? 1 : 0)
}

/**
 * 한 번 푼 결과를 복습장에 적는다. item: {key, game, ply, label, meta(pgn 포함), full}.
 * 틀림 → 처음 간격부터. 맞힘 → 다음 간격, 단 예정일 전에 미리 푼 것은 일정을 바꾸지 않는다.
 * → {kind: "again"|"later"|"early"|"mastered", days}
 */
export function record(book, item, passed, today) {
    const {key} = item
    const old = book.cards[key]
    const known = book.mastered.includes(key)
    if (known && passed) return {kind: "mastered", days: null}
    if (known) book.mastered = book.mastered.filter(k => k !== key)
    if (old && passed && old.due > today) return {kind: "early", days: null}
    const step = passed ? (old ? old.step : 0) + 1 : 0
    if (step >= INTERVALS.length) {
        remove(book, key)
        book.mastered.push(key)
        return {kind: "mastered", days: null}
    }
    book.games[item.game] = old ? book.games[item.game] : item.meta
    book.cards[key] = {game: item.game, ply: item.ply, label: item.label, step, due: addDays(today, INTERVALS[step]),
        seen: (old?.seen || 0) + 1, passed: (old?.passed || 0) + (passed ? 1 : 0),
        ...(old?.full || item.full ? {full: true} : {})}
    return {kind: passed ? "later" : "again", days: INTERVALS[step]}
}

/** 카드를 빼고, 아무 카드도 가리키지 않는 대국을 지운다 (저장 크기 제한) */
export function remove(book, key) {
    const game = book.cards[key]?.game
    delete book.cards[key]
    if (game && !Object.values(book.cards).some(c => c.game === game)) delete book.games[game]
}
