import {readFileSync, readdirSync} from "node:fs"
import {Chess} from "../../frontend/vendor/chess.js/chess.js"
const [file, tag, cacheDir] = process.argv.slice(2)
const data = JSON.parse(readFileSync(file, "utf8"))
const caches = readdirSync(cacheDir).map(f => JSON.parse(readFileSync(cacheDir + "/" + f, "utf8")))
const START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
for (const g of data) {
  const cache = caches.find(c => c.moves.join(" ") === g.moves.join(" ") && c.fen === (g.fen || START) && c.nodes === 500000)
  if (!cache) { console.error("no cache", tag, g.i); continue }
  const A = cache.analyses
  const c = new Chess(g.fen || undefined)
  g.result.moves.forEach((m, i) => {
    const before = c.fen()
    const label = `${tag}:${g.i}:${m.moveNumber}${m.color === "w" ? "." : "_"}${m.san}`
    c.move({from: m.uci.slice(0, 2), to: m.uci.slice(2, 4), promotion: m.uci[4]})
    const after = c.fen()
    for (const r of m.reasons) {
      if (r.code === "MISSED_TACTIC") console.log([label + ":MISSED", before, A[i].pv.join(" "), r.theme].join("\t"))
      if (r.code === "ALLOWED_TACTIC") console.log([label + ":ALLOWED", after, A[i + 1].pv.join(" "), r.theme].join("\t"))
    }
    if (m.praise?.code === "FOUND_TACTIC") console.log([label + ":PRAISE", before, [m.uci, ...(A[i + 1]?.pv || [])].join(" "), m.praise.theme].join("\t"))
  })
}
