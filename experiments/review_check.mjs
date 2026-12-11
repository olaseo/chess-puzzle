// 대국 분석 점검: 서버에서 대국을 불러와(또는 PGN 파일) 분석을 돌리고 요약을 출력한다.
// 사용: node experiments/review_check.mjs <LICHESS|CHESSCOM> <아이디> [대국 번호=0] [서버=http://localhost:8080]
//       node experiments/review_check.mjs pgn <파일> [서버]
// 출력: 걸린 시간, 수마다 판정(?!, ?, ??)과 이유, 양쪽 충고. --json을 붙이면 결과 JSON 전체(같은 대국 두 번 돌려 비교할 때).
import {readFileSync} from "node:fs"
import {Chess} from "../frontend/vendor/chess.js/chess.js"

const args = process.argv.slice(2).filter(a => a !== "--json")
const asJson = process.argv.includes("--json")
let pgn, server
if (args[0] === "pgn") {
    pgn = readFileSync(args[1], "utf8")
    server = args[2] || "http://localhost:8080"
} else {
    server = args[3] || "http://localhost:8080"
    const res = await fetch(`${server}/api/games?platform=${args[0]}&username=${args[1]}&max=${Number(args[2] || 0) + 1}`)
    const data = await res.json()
    if (!res.ok) throw new Error(JSON.stringify(data))
    const g = data.games[Number(args[2] || 0)]
    if (!asJson) console.log(`${g.white} (${g.whiteRating}) - ${g.black} (${g.blackRating}) ${g.result} ${g.speed} ${g.url}`)
    pgn = g.pgn
}
const game = new Chess()
game.loadPgn(pgn)
const moves = game.history({verbose: true}).map(m => m.lan)
const fen = game.getHeaders().FEN || null

const t0 = Date.now()
let res = await fetch(`${server}/api/review`, {
    method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify({fen, moves}),
})
let st = await res.json()
if (!res.ok) throw new Error(JSON.stringify(st))
while (st.status === "QUEUED" || st.status === "RUNNING") {
    await new Promise(r => setTimeout(r, 500))
    st = await (await fetch(`${server}/api/review/${st.id}`)).json()
}
if (st.status !== "DONE") throw new Error(JSON.stringify(st))
if (asJson) {
    console.log(JSON.stringify(st.result))
    process.exit(0)
}
console.log(`${moves.length}반수, 포지션 ${st.total}개, ${((Date.now() - t0) / 1000).toFixed(1)}초`)
const MARK = {INACCURACY: "?!", MISTAKE: "?", BLUNDER: "??"}
for (const m of st.result.moves) {
    if (!m.judgment) continue
    console.log(`${m.moveNumber}${m.color === "w" ? "." : "…"} ${m.san}${MARK[m.judgment]}  손실 ${m.loss}%p  평가 ${m.bestEval} → ${m.eval}  [${m.phase}]`)
    console.log(`    최선: ${m.bestLine.join(" ")}   | 반박: ${m.refutation.join(" ")}`)
    for (const r of m.reasons) console.log(`    - (${r.code}${r.theme ? " " + r.theme : ""}) ${r.text}`)
}
for (const m of st.result.moves) {
    if (m.praise) console.log(`${m.moveNumber}${m.color === "w" ? "." : "…"} ${m.san}!  (${m.praise.code}${m.praise.theme ? " " + m.praise.theme : ""}) ${m.praise.text}`)
}
for (const [name, s] of [["백", st.result.white], ["흑", st.result.black]]) {
    console.log(`\n${name}: 수 ${s.moves}, 부정확 ${s.inaccuracies}, 실수 ${s.mistakes}, 블런더 ${s.blunders}, 평균 손실 ${s.avgLoss}%p`)
    for (const f of s.overview) console.log(`  [총평 ${f.tone} ${f.key}] ${f.text} ${f.examples.length ? "(" + f.examples.join(", ") + ")" : ""}`)
    for (const a of s.advice) console.log(`  * [${a.key} ×${a.count}${a.practice ? " → 연습 " + a.practice : ""}] ${a.text} ${a.examples.length ? "(" + a.examples.join(", ") + ")" : ""}`)
}
