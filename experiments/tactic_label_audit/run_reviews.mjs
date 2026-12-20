import {readFileSync, writeFileSync} from "node:fs"
import {Chess} from "../../frontend/vendor/chess.js/chess.js"
const [gamesFile, outFile, server="http://localhost:8080"] = process.argv.slice(2)
const games = JSON.parse(readFileSync(gamesFile,"utf8")).games
const out = []
for (const [i,g] of games.entries()) {
  const c = new Chess(); c.loadPgn(g.pgn)
  const moves = c.history({verbose:true}).map(m=>m.lan); const fen = c.getHeaders().FEN||null
  let st = await (await fetch(`${server}/api/review`,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({fen,moves})})).json()
  while (st.status==="QUEUED"||st.status==="RUNNING"){await new Promise(r=>setTimeout(r,500)); st=await (await fetch(`${server}/api/review/${st.id}`)).json()}
  out.push({i, white:g.white, black:g.black, fen, moves, result:st.result}); console.error(i, st.status)
}
writeFileSync(outFile, JSON.stringify(out))
