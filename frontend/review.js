// 대국 분석 화면: 아이디로 대국 불러오기(GET /api/games) 또는 PGN 붙여넣기 → 분석(POST /api/review, 진행률 조회)
// → 수마다 판정(?!, ?, ??)과 이유, 한쪽의 "고쳐야 할 점" 충고. 판은 보기 전용 (app.js의 판을 빌려 씀).
// 대국 하나를 고르면 먼저 복기(recap.js: 엔진을 가리고 시작)가 열리고, "전체 분석"이 이 파일의 결과 화면이다.
// PGN → 수(UCI)·포지션은 chess.js가 한다. 서버는 수 목록만 받는다 (docs/API.md "POST /api/review").

import {initRecap, causeText} from "./recap.js"

const GAMES_URL = "api/games"
const REVIEW_URL = "api/review"
const LOAD_TIMEOUT_MS = 30000      // 사이트 응답 대기 (서버 쪽 20초 + 여유)
const CONVERT_MOVES = 6            // 마무리 연습에서 이어 두는 내 수
const WINNING_PERCENT = 80         // 최선수 기준 기대 승률이 이 이상이던 수에서 마무리 연습을 권함 (서버 ReviewJudge와 같은 값)
// 상대의 위협 찾기: 이 이유가 붙은 실수는 "내 수 뒤 상대의 최선 응수"가 곧 내가 못 본 위협 (기물을 잃거나 전술·메이트를 허용)
const THREAT_CODES = new Set(["MOVED_INTO_CAPTURE", "LEFT_HANGING", "ALLOWED_TACTIC", "ALLOWED_MATE", "LOST_MATERIAL"])
const GUESS_KEY = "chess-puzzle.guessFirst"   // "먼저 맞혀 보기" 켜 둠 (브라우저에 기억)
const CONVERTED_PERCENT = 85       // 여러 판 요약: 내 수 뒤 기대 승률이 이 이상이면 "이기는 형세를 만든 판"
const POLL_MS = 700                // 분석 진행률 조회 간격
const FAST_POLL_MS = 120           // 처음 FAST_POLLS번은 이 간격 (저장된 분석은 바로 끝남)
const FAST_POLLS = 3
const MARK = {INACCURACY: "?!", MISTAKE: "?", BLUNDER: "??"}
const JUDGMENT_TEXT = {INACCURACY: "부정확한 수", MISTAKE: "실수", BLUNDER: "블런더"}
const TONE_TEXT = {good: "좋음", bad: "아쉬움", info: "참고"}
// 좋은 수 표시: 희생은 !!, 나머지는 !
const praiseMark = (m) => m.praise ? (m.praise.code === "SACRIFICE" ? "!!" : "!") : ""
const markOf = (m) => m.judgment ? MARK[m.judgment] : praiseMark(m)
const PLATFORM_TEXT = {LICHESS: "Lichess", CHESSCOM: "Chess.com"}
const PRACTICE_TEXT = {FORK: "포크", PIN: "핀", SKEWER: "스큐어", DISCOVERED_ATTACK: "디스커버드 어택",
    HANGING_PIECE: "공짜 기물", MATE: "메이트"}
// 판 표시: 실수로 판정된 둔 수(빨강)·엔진 추천 수(초록) — markers.svg의 칸 채우기 + style.css 색
const MARK_BAD = {class: "marker-review-bad", slice: "markerSquare"}
const MARK_BEST = {class: "marker-review-best", slice: "markerSquare"}
// 화살표: 엔진 추천 수(초록)·상대의 최선 응수(주황)·수순을 볼 때 방금 둔 수(파랑) — style.css 색
const ARROW_BEST = {class: "arrow-review-best"}
const ARROW_REPLY = {class: "arrow-review-reply"}
const ARROW_LINE = {class: "arrow-review-line"}
const LINE_STEP_MS = 1100          // 수순 재생: 한 수를 보여 주는 시간
const ADVICE_SHOWN = 5             // 충고는 많이 나온 유형부터 이만큼만 펼쳐 둠
// 그래프 크기 (SVG 좌표). 화면 너비에 맞춰 같은 비율로 늘어남
const G = {w: 600, h: 120, left: 8, right: 8, top: 8, bottom: 8}

const $ = (id) => document.getElementById(id)
const el = (tag, props = {}, ...children) => {
    const e = Object.assign(document.createElement(tag), props)
    e.append(...children)
    return e
}
// 짧은 지문 (FNV-1a 32비트 두 개): 주소 없는 대국을 구분하는 이름
const hash = (text) => [0x811c9dc5, 0x01000193].map(seed => {
    let h = seed
    for (let i = 0; i < text.length; i++) h = Math.imul(h ^ text.charCodeAt(i), 16777619) >>> 0
    return h.toString(16).padStart(8, "0")
}).join("")
const svg = (tag, attrs = {}) => {
    const e = document.createElementNS("http://www.w3.org/2000/svg", tag)
    for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v)
    return e
}

export function initReview(ctx) {
    const {board, Chess, COLOR, MARKER_TYPE} = ctx
    const els = {
        form: $("reviewForm"), platform: $("reviewPlatform"), user: $("reviewUser"), load: $("reviewLoad"),
        pgn: $("reviewPgn"), pgnStart: $("reviewPgnStart"), games: $("reviewGames"), status: $("reviewStatus"),
        setup: $("reviewSetup"), progressBox: $("reviewProgressBox"), progress: $("reviewProgress"), cancel: $("reviewCancel"),
        result: $("reviewResult"), gameTitle: $("reviewGameTitle"), sideWhite: $("reviewSideWhite"),
        sideBlack: $("reviewSideBlack"), exit: $("reviewExit"), graph: $("reviewGraph"), tip: $("reviewTip"),
        graphBox: $("reviewGraphBox"), summary: $("reviewSummary"), advice: $("reviewAdvice"), moves: $("reviewMoves"),
        overview: $("reviewOverview"),
        detail: $("reviewDetail"), first: $("reviewFirst"), prev: $("reviewPrev"), next: $("reviewNext"),
        last: $("reviewLast"), nextError: $("reviewNextError"), moveTitle: $("reviewMoveTitle"),
        lineBar: $("reviewLineBar"), lineText: $("reviewLineText"), lineBack: $("reviewLineBack"),
        reasons: $("reviewReasons"), lines: $("reviewLines"), legend: $("reviewLegend"),
        max: $("reviewMax"), allBox: $("reviewAllBox"), all: $("reviewAll"), stats: $("reviewStats"), quick: $("reviewQuick"),
        statsTitle: $("reviewStatsTitle"), statsTotals: $("reviewStatsTotals"), statsAdvice: $("reviewStatsAdvice"),
        statsGames: $("reviewStatsGames").tBodies[0], solve: $("reviewSolve"), convert: $("reviewConvert"), solveBox: $("reviewSolveBox"),
        solveText: $("reviewSolveText"), solveBack: $("reviewSolveBack"), solveRetry: $("reviewSolveRetry"),
        solveNext: $("reviewSolveNext"), guess: $("reviewGuess"), guessStart: $("reviewGuessStart"), reveal: $("reviewReveal"),
        recap: $("reviewRecap"), note: $("reviewNote"),
    }

    let seq = 0            // 늦게 도착한 응답 무시용
    let jobId = null       // 진행 중인 분석 작업
    let view = null        // 보고 있는 분석: {meta, fens, result, ply, side}
    let loaded = null      // 불러온 대국 목록: {user, site, games}
    let stats = null       // 여러 대국 요약: {user, site, summary, entries: [분석 data — summary.perGame과 같은 순서]}
    let paused = null      // 실수 포지션을 푸는 동안 접어 둔 view (돌아올 때 그 수로)
    let drill = null       // 맞혀 보기 훈련: {m, fens, stages: ["guess", "threat"?], index, results[], counted}
    const done = new Map() // 끝난 분석 ((빠른 분석 여부 + PGN) → data) — 같은 대국을 다시 고르면 바로 보여 줌

    let statusSink = null   // 대시보드가 분석을 돌릴 때: 진행 문구를 대시보드로 보냄
    function setStatus(text, kind = "") {
        if (statusSink) statusSink(text, kind)
        els.status.hidden = !text
        els.status.textContent = text || ""
        els.status.className = "recog-status " + kind
    }

    async function getJson(url, options = {}) {
        const res = await fetch(url, {signal: AbortSignal.timeout(LOAD_TIMEOUT_MS), ...options})
        const data = await res.json().catch(() => null)
        return {res, data}
    }

    // ---------- 대국 불러오기 ----------
    els.form.addEventListener("submit", async (e) => {
        e.preventDefault()
        const user = els.user.value.trim()
        if (!user) {
            setStatus("아이디를 입력하세요.", "error")
            return
        }
        const mine = ++seq
        const site = PLATFORM_TEXT[els.platform.value]
        els.games.hidden = true
        els.allBox.hidden = true
        setStatus(`${site}에서 ${user}의 최근 대국을 불러오는 중…`, "busy")
        let out
        try {
            out = await getJson(`${GAMES_URL}?${new URLSearchParams({platform: els.platform.value, username: user, max: els.max.value})}`)
        } catch {
            if (mine === seq) setStatus("서버에 연결할 수 없습니다.", "error")
            return
        }
        if (mine !== seq) return
        if (!out.res.ok || !out.data?.games) {
            setStatus(`불러오지 못했습니다: ${out.data?.message || out.res.statusText} (${out.data?.error || "HTTP_" + out.res.status})`, "error")
            return
        }
        if (out.data.games.length === 0) {
            setStatus(`${site}에 ${user}의 표준 체스 대국이 없습니다 (최근 기록 기준).`, "error")
            return
        }
        loaded = {user, site, games: out.data.games}
        const mineGames = out.data.games.filter(g => g.userColor).length
        els.all.textContent = `불러온 ${mineGames}판 모두 분석 (되풀이되는 실수 찾기)`
        els.allBox.hidden = mineGames < 2
        setStatus(`대국 ${out.data.games.length}개 — 분석할 대국을 고르거나, 모두 분석해 되풀이되는 실수를 찾으세요.`)
        els.games.replaceChildren(...out.data.games.map(g => {
            const day = (g.playedAt || "").slice(0, 10)
            const b = el("button", {type: "button", className: "secondary"},
                el("span", {className: "players", textContent: `${g.white}${g.whiteRating ? ` (${g.whiteRating})` : ""} – ${g.black}${g.blackRating ? ` (${g.blackRating})` : ""}`}),
                el("span", {className: "meta", textContent: [g.result, g.speed, day, g.userColor ? (g.userColor === "white" ? "내가 백" : "내가 흑") : null].filter(Boolean).join(" · ")}))
            b.addEventListener("click", () => analyse(g.pgn, {...g, site}))
            return b
        }))
        els.games.hidden = false
    })

    els.pgnStart.addEventListener("click", () => {
        const pgn = els.pgn.value.trim()
        if (!pgn) {
            setStatus("PGN을 붙여넣으세요.", "error")
            return
        }
        analyse(pgn, {site: "PGN"})
    })

    // ---------- 분석 ----------
    async function analyse(pgn, meta) {
        const mine = ++seq
        recap.close()
        await cancelJob()
        const game = parseGame(pgn, meta, "")
        if (!game || mine !== seq) return
        setStatus(null)
        await recap.open(blindGame(game), null, sideOf(game.meta))   // 복기부터. 엔진 분석은 그동안 뒤에서
    }

    const sideOf = (meta) => meta.userColor ? (meta.userColor === "black" ? "b" : "w") : null

    // 엔진 없이 볼 수 있는 대국: 수마다 판정·평가가 없다
    const blindGame = (g) => ({key: g.key, pgn: g.pgn, meta: g.meta, fens: g.fens, result: {moves: g.history.map((m, i) => ({
        ply: i + 1, moveNumber: Number(m.before.split(" ")[5]), color: m.color, uci: m.lan, san: m.san, judgment: null, praise: null, reasons: [], refutation: []}))}})

    const recap = initRecap({
        show, goto: (ply) => goto(ply, false), setSide: (side) => setSide(side), drill: () => beginDrill(),
        ply: () => view?.ply ?? 0,
        move: () => view?.ply > 0 ? view.result.moves[view.ply - 1] : null,
        label: (m) => moveLabel(m),
        judgment: (m) => JUDGMENT_TEXT[m.judgment],
        // 복기 중인 대국의 보통 분석 (실패·취소하면 null, 이유는 상태 줄에)
        async run(game) {
            const mine = ++seq
            const data = await runReview(game.pgn, game.meta, mine, "", false)
            if (data && mine === seq) setStatus(null)
            return data
        },
    }, ctx.recaps)

    els.recap.addEventListener("click", () => {
        if (!view) return
        const {pgn, meta, fens, result, id, quick, key, side} = view
        recap.open({key, pgn, meta, fens, result: {moves: result.moves.map(m => ({...m, judgment: null, praise: null, reasons: [], refutation: []}))}},
            {key, pgn, meta, fens, result, id, quick}, sideOf(meta) || side)
    })

    // PGN → {key, pgn, meta, fens, history}. 읽을 수 없으면 상태 줄에 이유를 쓰고 null
    function parseGame(pgn, meta, prefix) {
        let game
        try {
            game = new Chess()
            game.loadPgn(pgn)
        } catch (err) {
            setStatus(`${prefix}PGN을 읽을 수 없습니다: ${err.message}`, "error")
            return null
        }
        const history = game.history({verbose: true})
        if (history.length === 0) {
            setStatus(`${prefix}수가 없는 대국입니다.`, "error")
            return null
        }
        // chess.js는 없는 머리말을 "?"로 채운다 → 없는 것으로 본다
        const headers = Object.fromEntries(Object.entries(game.getHeaders()).filter(([, v]) => v && v !== "?"))
        const info = {
            white: meta.white || headers.White || "백", black: meta.black || headers.Black || "흑",
            whiteRating: meta.whiteRating ?? null, blackRating: meta.blackRating ?? null,
            result: meta.result || headers.Result || "*", url: meta.url || null, site: meta.site,
            userColor: meta.userColor || null,
        }
        const fens = [history[0].before, ...history.map(m => m.after)]
        // 복기·복습장의 대국 이름: 주소, 주소가 없는 대국(PGN 붙여넣기)은 시작 포지션과 수순
        const key = info.url || "pgn:" + hash(fens[0] + " " + history.map(m => m.lan).join(" "))
        return {key, pgn, meta: info, fens, history}
    }

    // 대국 하나를 분석해 {meta, fens, result, id}를 돌려준다. 실패하면 상태 줄에 이유를 쓰고 null.
    // mine: 시작할 때의 seq (그 사이 다른 일을 시작했으면 조용히 null). prefix: 진행 문구 앞에 붙일 말 ("3/10판 · ")
    // quick: 빠른 분석 (여러 판 요약용 — 엔진이 보는 양을 줄임)
    async function runReview(pgn, meta, mine, prefix, quick) {
        const key = (quick ? "Q" : "F") + pgn
        if (done.has(key)) return done.get(key)
        const game = parseGame(pgn, meta, prefix)
        if (!game) return null
        const {fens, history} = game
        const body = {fen: fens[0], moves: history.map(m => m.lan), quick}

        setStatus(`${prefix}분석을 시작합니다…`, "busy")
        let out
        try {
            out = await getJson(REVIEW_URL, {method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify(body)})
        } catch {
            if (mine === seq) setStatus(`${prefix}서버에 연결할 수 없습니다.`, "error")
            return null
        }
        if (mine !== seq) return null
        if (!out.res.ok || !out.data?.id) {
            setStatus(`${prefix}분석을 시작하지 못했습니다: ${out.data?.message || out.res.statusText} (${out.data?.error || "HTTP_" + out.res.status})`, "error")
            return null
        }
        jobId = out.data.id
        els.progressBox.hidden = false
        let st = out.data
        let failures = 0, polls = 0
        while (st.status === "QUEUED" || st.status === "RUNNING") {
            els.progress.max = st.total
            els.progress.value = st.done
            setStatus(prefix + (st.status === "QUEUED" ? "다른 대국 분석이 끝나기를 기다리는 중…"
                : `Stockfish가 분석하는 중… ${st.done}/${st.total} 포지션`), "busy")
            // 저장해 둔 분석은 바로 끝나므로 처음 몇 번은 짧게 기다린다
            await new Promise(r => setTimeout(r, polls++ < FAST_POLLS ? FAST_POLL_MS : POLL_MS))
            if (mine !== seq) return null
            try {
                const next = await getJson(`${REVIEW_URL}/${jobId}`)
                if (mine !== seq) return null
                if (!next.res.ok) throw new Error(next.data?.message || "HTTP " + next.res.status)
                st = next.data
                failures = 0
            } catch (err) {
                if (mine !== seq) return null
                if (++failures >= 5) {   // 잠깐 끊긴 것은 넘어가고, 계속 안 되면 멈춤
                    st = {status: "FAILED", message: "서버에서 진행 상황을 받지 못했습니다", error: "NO_RESPONSE"}
                }
            }
        }
        const id = jobId
        jobId = null
        els.progressBox.hidden = true
        if (st.status !== "DONE") {
            setStatus(st.status === "CANCELLED" ? "분석을 취소했습니다."
                : `${prefix}분석하지 못했습니다: ${st.message || ""} (${st.error || st.status})`, st.status === "CANCELLED" ? "" : "error")
            return null
        }
        const data = {key: game.key, pgn, meta: game.meta, fens, result: st.result, id, quick}
        done.set(key, data)
        return data
    }

    // ---------- 여러 대국 요약 ----------
    // 불러온 대국(내 색을 아는 것)을 차례로 분석한 뒤 서버에서 내 수만 묶어 요약 (POST /api/review/summary)
    els.all.addEventListener("click", async () => {
        if (!loaded) return
        const mine = ++seq
        await cancelJob()
        const {user, site} = loaded
        const quick = els.quick.checked
        els.stats.hidden = true
        stats = null
        const out = await analyseGames(loaded.games.filter(g => g.userColor), site, quick, mine, null)
        if (!out) return
        stats = {user, site, summary: out.summary, entries: out.entries, quick}
        renderStats()
        els.stats.hidden = false
        setStatus(out.failed ? `${out.entries.length}판을 묶었습니다 (${out.failed}판은 분석하지 못함).` : null)
    })

    // 대국 여러 판을 차례로 분석하고 요약을 받는다 → {summary, entries, games(분석된 판만, entries와 같은 순서), failed} 또는 null.
    // lessonsDone: 커리큘럼 단계 → 읽은 카드 수 (대시보드가 넘김)
    async function analyseGames(games, site, quick, mine, lessonsDone) {
        const entries = [], used = []
        let failed = 0
        for (let i = 0; i < games.length; i++) {
            const data = await runReview(games[i].pgn, {...games[i], site}, mine, `${i + 1}/${games.length}판 · `, quick)
            if (mine !== seq) return null
            if (data) {
                entries.push(data)
                used.push(games[i])
            } else failed++
        }
        if (entries.length === 0) return null   // 이유는 runReview가 상태 줄에 씀
        setStatus("요약하는 중…", "busy")
        const OUTCOME = {"승": "W", "무": "D", "패": "L"}
        const items = entries.map(d => ({id: d.id, color: d.meta.userColor === "black" ? "b" : "w", outcome: OUTCOME[outcomeOf(d.meta)] || null}))
        let out
        try {
            out = await getJson(`${REVIEW_URL}/summary`, {method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify({items, lessonsDone})})
        } catch {
            if (mine === seq) setStatus("서버에 연결할 수 없습니다.", "error")
            return null
        }
        if (mine !== seq) return null
        if (!out.res.ok || !out.data?.perGame) {
            // 서버가 오래된 분석 결과를 지웠으면 다시 분석해야 함 (저장해 둔 엔진 분석이 있어 금방 끝남)
            if (out.data?.error === "REVIEW_NOT_FOUND") done.clear()
            setStatus(`요약하지 못했습니다: ${out.data?.message || out.res.statusText} (${out.data?.error || "HTTP_" + out.res.status})${out.data?.error === "REVIEW_NOT_FOUND" ? " — 다시 눌러 주세요." : ""}`, "error")
            return null
        }
        return {summary: out.data, entries, games: used, failed}
    }

    const opponentOf = (m) => m.userColor === "black" ? m.white : m.black
    const outcomeOf = (m) => m.result === "1/2-1/2" ? "무" : m.result === "*" ? "-"
        : (m.result === "1-0") === (m.userColor !== "black") ? "승" : "패"

    function renderStats() {
        const s = stats.summary
        els.statsTitle.textContent = `${stats.user}의 최근 ${s.games}판 요약 (${stats.site}${stats.quick ? " · 빠른 분석" : ""})`
        const rows = [
            ["둔 수", `${s.moves}수 (${s.games}판)`],
            ["실수", `부정확 ${s.inaccuracies} · 실수 ${s.mistakes} · 블런더 ${s.blunders}`],
            ["판당", `실수·블런더 ${((s.mistakes + s.blunders) / s.games).toFixed(1)}개`],
            ["평균 손실", `수마다 기대 승률 ${s.avgLoss}%p`],
        ]
        // 마무리: 내 수 뒤 기대 승률이 85% 이상이던 판(이기는 형세를 만든 판)을 실제로 이겼는가
        const conv = stats.entries.map((d, i) => {
            const c = d.meta.userColor === "black" ? "b" : "w"
            const mine = d.result.moves.filter(m => m.color === c)
            const first = mine.find(m => winAfter(m) >= CONVERTED_PERCENT)
            if (!first) return null
            // 놓친 판을 열 때 보여 줄 수: 이기는 형세에서 가장 크게 잃은 내 수 (거기서 바로 마무리 연습을 할 수 있게).
            // 없으면 이기는 형세를 만든 뒤 가장 크게 잃은 수
            const after = mine.filter(m => m.ply > first.ply && m.judgment).sort((a, b) => b.loss - a.loss)
            const worst = after.find(m => winBefore(m) >= WINNING_PERCENT) || after[0]
            return {game: i, outcome: outcomeOf(d.meta), ply: worst ? worst.ply : first.ply}
        }).filter(Boolean)
        const count = (o) => conv.filter(c => c.outcome === o).length
        if (conv.length) rows.push(["마무리", `이기는 형세를 만든 ${conv.length}판 → 승 ${count("승")} · 무 ${count("무")} · 패 ${count("패")}`])
        els.statsTotals.replaceChildren(...rows.flatMap(([k, v]) => [el("dt", {textContent: k}), el("dd", {textContent: v})]))
        const missed = conv.filter(c => c.outcome === "무" || c.outcome === "패")
        if (missed.length) {
            const dd = els.statsTotals.lastElementChild
            const links = el("span", {className: "examples"}, " 놓친 판: ")
            missed.forEach((c, i) => {
                const b = el("button", {type: "button", className: "link", textContent: `${c.game + 1}번째 판`})
                b.addEventListener("click", () => show(stats.entries[c.game], c.ply))
                links.append(i ? ", " : "", b)
            })
            dd.append(links)
        }
        fillAdvice(els.statsAdvice, s.advice.map(a => {
            const li = el("li", {}, el("span", {textContent: a.text}))
            if (a.examples.length) {
                const ex = el("span", {className: "examples"}, "해당 수: ")
                a.examples.forEach((ref, i) => {
                    const b = el("button", {type: "button", className: "link", textContent: `${ref.game + 1}번째 판 ${ref.label}`})
                    b.addEventListener("click", () => show(stats.entries[ref.game], ref.ply))
                    ex.append(i ? ", " : "", b)
                })
                if (a.count > a.examples.length) ex.append(` 외 ${a.count - a.examples.length}개`)
                li.append(ex)
            }
            if (a.practice) {
                const b = el("button", {type: "button", className: "secondary practice-link", textContent: `${PRACTICE_TEXT[a.practice] || a.practice} 연습하기`})
                b.addEventListener("click", () => ctx.practice(a.practice))
                li.append(b)
            }
            return li
        }))
        els.statsGames.replaceChildren(...s.perGame.map(g => {
            const m = stats.entries[g.game].meta
            const open = el("button", {type: "button", className: "link", textContent: `${g.game + 1}. ${g.color === "w" ? "백" : "흑"} vs ${opponentOf(m)}`})
            open.addEventListener("click", () => show(stats.entries[g.game]))
            return el("tr", {}, el("td", {}, open), el("td", {textContent: outcomeOf(m)}), el("td", {textContent: g.inaccuracies}),
                el("td", {textContent: g.mistakes}), el("td", {textContent: g.blunders}), el("td", {textContent: `${g.avgLoss}%p`}))
        }))
    }

    async function cancelJob() {
        if (!jobId) return
        const id = jobId
        jobId = null
        els.progressBox.hidden = true
        await fetch(`${REVIEW_URL}/${id}`, {method: "DELETE"}).catch(() => {})
    }

    els.cancel.addEventListener("click", async () => {
        seq++
        recap.cancelled()
        await cancelJob()
        setStatus("분석을 취소했습니다.")
    })

    // ---------- 결과 화면 ----------
    // ply: 처음 보여 줄 수 (0 = 시작 포지션), side: 볼 쪽 (없으면 내 색, 모르면 백)
    async function show(data, ply = 0, side = null) {
        await ctx.enter()
        view = {...data, ply, side: side || (data.meta.userColor === "black" ? "b" : "w"), revealed: data.revealed || new Set()}
        els.setup.hidden = true
        els.games.hidden = true
        els.allBox.hidden = true
        els.stats.hidden = true
        els.solveBox.hidden = true
        els.result.hidden = false
        els.detail.hidden = false
        const m = view.meta
        const title = `${m.white}${m.whiteRating ? ` (${m.whiteRating})` : ""} – ${m.black}${m.blackRating ? ` (${m.blackRating})` : ""} · ${m.result}`
        els.gameTitle.replaceChildren(el("strong", {textContent: title}))
        if (m.url) {
            els.gameTitle.append(" · ", el("a", {href: m.url, target: "_blank", rel: "noopener", textContent: `${m.site} 원본`}))
        }
        if (view.quick) {
            els.gameTitle.append(el("span", {className: "hint quick-note", textContent: " · 빠른 분석 결과 (대국 목록에서 이 판을 고르면 보통 분석)"}))
        }
        renderMoves()
        if (!view.blind) renderGraph()
        els.recap.textContent = {none: "복기하기", partial: "이어서 복기하기", done: "내 복기 보기"}[recap.state(view.key)]
        await setSide(view.side)
        recap.shown()
    }

    async function setSide(side) {
        view.side = side
        els.sideWhite.setAttribute("aria-pressed", String(side === "w"))
        els.sideBlack.setAttribute("aria-pressed", String(side === "b"))
        els.sideWhite.textContent = `백 ${view.meta.white}`
        els.sideBlack.textContent = `흑 ${view.meta.black}`
        if (!view.blind) renderSummary()
        els.moves.querySelectorAll("button").forEach(b => b.classList.toggle("other-side", b.dataset.color !== side))
        await ctx.turnBoard(side === "w" ? COLOR.white : COLOR.black)
        if (!view) return   // 판을 돌리는 사이 분석 화면을 떠남
        await goto(view.ply, false)
    }

    els.sideWhite.addEventListener("click", () => view && setSide("w"))
    els.sideBlack.addEventListener("click", () => view && setSide("b"))
    els.exit.addEventListener("click", () => ctx.exit())

    function renderSummary() {
        const s = view.side === "w" ? view.result.white : view.result.black
        const rows = [
            ["둔 수", `${s.moves}수`],
            ["실수", `부정확 ${s.inaccuracies} · 실수 ${s.mistakes} · 블런더 ${s.blunders}`],
            ["평균 손실", `수마다 기대 승률 ${s.avgLoss}%p`],
        ]
        els.summary.replaceChildren(...rows.flatMap(([k, v]) => [el("dt", {textContent: k}), el("dd", {textContent: v})]))
        // 예시 수 목록 ("해당 수: 12. Nd5, …") — 누르면 그 수로. 총평에는 상대 수가 예시로 올 수도 있음
        const exampleLinks = (labels) => {
            const ex = el("span", {className: "examples"}, "해당 수: ")
            labels.forEach((label, i) => {
                const mv = view.result.moves.find(m => moveLabel(m) === label)
                const b = el("button", {type: "button", className: "link", textContent: label + (mv ? markOf(mv) : "")})
                if (mv) b.addEventListener("click", () => goto(mv.ply))
                ex.append(i ? ", " : "", b)
            })
            return ex
        }
        // 판 전체 총평: 흐름·좋았던 수·단계별 손실·마무리·오프닝 원칙 (말머리로 좋음/아쉬움/참고 구분)
        els.overview.replaceChildren(...s.overview.map(f => {
            const li = el("li", {className: f.tone}, el("span", {className: "tone", textContent: TONE_TEXT[f.tone] || f.tone}),
                el("span", {textContent: f.text}))
            if (f.examples.length) li.append(exampleLinks(f.examples))
            return li
        }))
        fillAdvice(els.advice, s.advice.map(a => {
            const li = el("li", {}, el("span", {textContent: a.text}))
            if (a.examples.length) li.append(exampleLinks(a.examples))
            if (a.practice) {
                const b = el("button", {type: "button", className: "secondary practice-link", textContent: `${PRACTICE_TEXT[a.practice] || a.practice} 연습하기`})
                b.addEventListener("click", () => ctx.practice(a.practice))
                li.append(b)
            }
            return li
        }))
    }

    const moveLabel = (m) => `${m.moveNumber}${m.color === "w" ? ". " : "… "}${m.san}`
    const moveNo = (m) => `${m.moveNumber}${m.color === "w" ? "." : "…"}`

    function renderMoves() {
        els.moves.replaceChildren(...view.result.moves.map(m => {
            const b = el("button", {type: "button", title: m.judgment ? JUDGMENT_TEXT[m.judgment] : m.praise ? "좋은 수" : ""},
                el("span", {className: "num", textContent: m.color === "w" ? `${m.moveNumber}.` : (m.ply === 1 ? `${m.moveNumber}…` : "")}),
                el("span", {className: "san", textContent: m.san + markOf(m)}))
            b.dataset.ply = String(m.ply)
            b.dataset.color = m.color
            if (m.judgment) b.classList.add(m.judgment.toLowerCase())
            else if (m.praise) b.classList.add("good")
            b.addEventListener("click", () => goto(m.ply))
            return el("li", {}, b)
        }))
    }

    // 기대 승률 그래프: 선 하나(백의 기대 승률), 50% 기준선, 실수(●)·블런더(◆) 표시, 현재 수 세로선
    function renderGraph() {
        const moves = view.result.moves
        const n = moves.length
        const x = (ply) => G.left + (G.w - G.left - G.right) * (n <= 1 ? 0.5 : (ply - 1) / (n - 1))
        const y = (win) => G.top + (G.h - G.top - G.bottom) * (1 - win / 100)
        const root = svg("svg", {viewBox: `0 0 ${G.w} ${G.h}`, role: "img",
            "aria-label": "수마다 백의 기대 승률 그래프. 같은 내용은 아래 수순 목록에 있습니다."})
        root.append(svg("rect", {x: 0, y: 0, width: G.w, height: G.h, class: "g-surface"}))
        root.append(svg("line", {x1: G.left, x2: G.w - G.right, y1: y(50), y2: y(50), class: "g-mid"}))
        const cursor = svg("line", {y1: G.top, y2: G.h - G.bottom, class: "g-cursor"})
        root.append(cursor)
        root.append(svg("polyline", {points: moves.map(m => `${x(m.ply).toFixed(1)},${y(m.winWhite).toFixed(1)}`).join(" "), class: "g-line"}))
        for (const m of moves) {
            const cx = x(m.ply), cy = y(m.winWhite)
            if (m.praise) {
                root.append(svg("polygon", {points: `${cx},${cy - 5.5} ${cx + 5},${cy + 4} ${cx - 5},${cy + 4}`, class: "g-mark good"}))
                continue
            }
            if (m.judgment !== "MISTAKE" && m.judgment !== "BLUNDER") continue
            root.append(m.judgment === "BLUNDER"
                ? svg("rect", {x: cx - 4.5, y: cy - 4.5, width: 9, height: 9, transform: `rotate(45 ${cx} ${cy})`, class: "g-mark blunder"})
                : svg("circle", {cx, cy, r: 4.5, class: "g-mark mistake"}))
        }
        const hover = svg("line", {y1: G.top, y2: G.h - G.bottom, class: "g-hover", visibility: "hidden"})
        root.append(hover)
        els.graph.replaceChildren(root)
        view.graph = {cursor, x}

        const plyAt = (ev) => {
            const r = root.getBoundingClientRect()
            const gx = (ev.clientX - r.left) / r.width * G.w
            const t = n <= 1 ? 0 : (gx - G.left) / (G.w - G.left - G.right)
            return Math.max(1, Math.min(n, Math.round(t * (n - 1)) + 1))
        }
        root.addEventListener("pointermove", (ev) => {
            const m = moves[plyAt(ev) - 1]
            hover.setAttribute("x1", x(m.ply))
            hover.setAttribute("x2", x(m.ply))
            hover.setAttribute("visibility", "visible")
            els.tip.textContent = `${moveLabel(m)}${m.judgment ? MARK[m.judgment] + " " + JUDGMENT_TEXT[m.judgment] : m.praise ? praiseMark(m) + " 좋은 수" : ""} · 백 승률 ${Math.round(m.winWhite)}% (${m.eval})`
            els.tip.hidden = false
            const box = els.graphBox.getBoundingClientRect(), r = root.getBoundingClientRect()
            const px = r.left - box.left + x(m.ply) / G.w * r.width
            els.tip.style.left = Math.max(0, Math.min(box.width - els.tip.offsetWidth, px - els.tip.offsetWidth / 2)) + "px"
        })
        root.addEventListener("pointerleave", () => {
            hover.setAttribute("visibility", "hidden")
            els.tip.hidden = true
        })
        root.addEventListener("click", (ev) => goto(plyAt(ev)))
    }

    // ---------- 수 이동 ----------
    let moveSeq = 0   // 판이 움직이는 사이 다른 수로 가면, 늦게 끝난 쪽이 표시를 덧그리지 않게
    async function goto(ply, animated = true) {
        if (!view) return
        const mine = ++moveSeq
        leaveLine()
        const n = view.result.moves.length
        view.ply = Math.max(0, Math.min(n, ply))
        const m = view.ply > 0 ? view.result.moves[view.ply - 1] : null
        board.removeMarkers()
        board.removeArrows()
        await board.setPosition(view.fens[view.ply], animated)
        if (!view || mine !== moveSeq) return
        if (m) {
            const played = m.judgment ? MARK_BAD : MARKER_TYPE.frame
            board.addMarker(played, m.uci.slice(0, 2))
            board.addMarker(played, m.uci.slice(2, 4))
            if (m.judgment && m.bestUci && m.bestUci !== m.uci && !hidden(m)) {
                board.addMarker(MARK_BEST, m.bestUci.slice(0, 2))
                board.addMarker(MARK_BEST, m.bestUci.slice(2, 4))
                board.addArrow(ARROW_BEST, m.bestUci.slice(0, 2), m.bestUci.slice(2, 4))
            }
            if (m.judgment && m.refutation.length && !hidden(m)) {
                const reply = stepsOf(view.fens[m.ply], m.refutation.slice(0, 1))[0]
                if (reply) board.addArrow(ARROW_REPLY, reply.from, reply.to)
            }
        }
        els.moves.querySelectorAll("button").forEach(b => {
            const current = Number(b.dataset.ply) === view.ply
            b.setAttribute("aria-current", String(current))
            if (current) keepVisible(els.moves, b)
        })
        if (view.ply === 0) els.moves.scrollTop = 0
        if (view.graph) {
            const gx = m ? view.graph.x(m.ply) : -10
            view.graph.cursor.setAttribute("x1", gx)
            view.graph.cursor.setAttribute("x2", gx)
        }
        els.first.disabled = els.prev.disabled = view.ply === 0
        els.last.disabled = els.next.disabled = view.ply === n
        els.nextError.disabled = nextErrorPly() === null
        renderDetail(m)
    }

    // ---------- 엔진 수순을 판에서 보기 ----------
    // 추천 수순·상대의 응수·이유에 딸린 위협 수순을 누르면 그 포지션을 판에 놓는다. 대국의 위치(view.ply)는 그대로 — Esc나 다른 수로 가면 돌아옴

    // SAN 수순 → [{san, from, to, fen(둔 뒤)}] (읽을 수 없는 수가 나오면 거기까지)
    function stepsOf(fen, sans) {
        const out = []
        try {
            const g = new Chess(fen)
            for (const san of sans) {
                const mv = g.move(san)
                out.push({san: mv.san, from: mv.from, to: mv.to, fen: mv.after})
            }
        } catch { /* 앞부분만 보여 줌 */ }
        return out
    }

    // 누를 수 있는 수순: [▶] Nf3 Nc6 …
    function lineView(title, fen, sans) {
        const line = {title, steps: stepsOf(fen, sans), index: -1, buttons: []}
        const box = el("span", {className: "line-moves san-line"})
        line.steps.forEach((s, i) => {
            const b = el("button", {type: "button", className: "line-move", textContent: s.san, title: "이 수까지 판에서 보기"})
            b.addEventListener("click", () => {
                stopPlaying()
                showStep(line, i)
            })
            line.buttons.push(b)
            box.append(b, " ")
        })
        if (line.steps.length > 1) {
            const play = el("button", {type: "button", className: "line-play", textContent: "재생", title: `${title}을 판에서 차례로 보기`})
            play.addEventListener("click", () => playLine(line))
            box.append(play)
        }
        return box
    }

    async function showStep(line, index) {
        if (!view) return
        const mine = ++moveSeq
        if (view.line && view.line !== line) markStep(view.line, -1)
        view.line = line
        line.index = index
        const s = line.steps[index]
        markStep(line, index)
        els.lineText.textContent = `${line.title} ${index + 1}/${line.steps.length} — ${s.san}`
        els.lineBar.hidden = false
        els.legend.hidden = true
        els.first.disabled = els.prev.disabled = false
        els.last.disabled = els.next.disabled = index === line.steps.length - 1
        board.removeMarkers()
        board.removeArrows()
        await board.setPosition(s.fen, true)
        if (!view || mine !== moveSeq) return
        board.addArrow(ARROW_LINE, s.from, s.to)
    }

    const markStep = (line, index) => line.buttons.forEach((b, i) => b.setAttribute("aria-current", String(i === index)))

    let playing = null
    function stopPlaying() {
        clearTimeout(playing)
        playing = null
    }
    function playLine(line) {
        stopPlaying()
        const next = (i) => {
            showStep(line, i)
            if (i + 1 < line.steps.length) playing = setTimeout(() => next(i + 1), LINE_STEP_MS)
        }
        next(0)
    }

    function leaveLine() {
        stopPlaying()
        if (view?.line) markStep(view.line, -1)
        if (view) view.line = null
        els.lineBar.hidden = true
    }
    els.lineBack.addEventListener("click", () => view && goto(view.ply))

    // ◀ ▶(←/→): 수순을 보는 중이면 그 안에서, 처음보다 앞이면 대국으로 돌아옴
    function stepBy(d) {
        const line = view?.line
        if (!line) return goto(view.ply + d)
        stopPlaying()
        const i = line.index + d
        if (i < 0) return goto(view.ply)
        if (i < line.steps.length) return showStep(line, i)
    }

    // 충고 목록: 앞의 것(많이 나온 유형)만 보이고 나머지는 눌러서 편다
    function fillAdvice(list, items) {
        const rest = items.slice(ADVICE_SHOWN)
        if (rest.length < 2) return list.replaceChildren(...items)      // 하나를 접느니 그대로 보여 줌
        rest.forEach(li => li.hidden = true)
        const more = el("button", {type: "button", className: "link", textContent: `나머지 ${rest.length}개 더 보기`})
        const row = el("li", {className: "more"}, more)
        more.addEventListener("click", () => {
            rest.forEach(li => li.hidden = false)
            row.remove()
        })
        list.replaceChildren(...items, row)
    }

    // 수순 목록 안에서만 스크롤한다. scrollIntoView는 페이지 전체도 함께 움직여, 수를 넘길 때마다 화면이 아래로 밀렸음
    function keepVisible(list, item) {
        const top = item.offsetTop - list.offsetTop, bottom = top + item.offsetHeight
        if (top < list.scrollTop) list.scrollTop = top
        else if (bottom > list.scrollTop + list.clientHeight) list.scrollTop = bottom - list.clientHeight
    }

    // 고른 쪽의 다음 실수·블런더 (끝까지 없으면 처음부터 다시 찾음)
    function nextErrorPly() {
        const errors = view.result.moves.filter(m => m.color === view.side && (m.judgment === "MISTAKE" || m.judgment === "BLUNDER"))
        if (errors.length === 0) return null
        return (errors.find(m => m.ply > view.ply) || errors[0]).ply
    }

    // "먼저 맞혀 보기"를 켜면 고른 쪽의 실수·블런더는 답(이유·추천 수)을 가린다 — 맞혀 보거나 "답 보기"를 누르면 보임
    const isMyError = (m) => !!m && m.color === view.side && (m.judgment === "MISTAKE" || m.judgment === "BLUNDER")
    // 복기 중에는 아직 답을 보지 않은 핵심 장면을 가린다
    const hidden = (m) => recap.active ? !!m && recap.hides(m.ply) : els.guess.checked && isMyError(m) && !view.revealed.has(m.ply)

    function renderDetail(m) {
        const note = m && !recap.active ? recap.note(view.key, m.ply) : null
        els.note.hidden = !note
        els.note.textContent = note ? noteText(note) : ""
        recap.onMove(m)
        if (view.blind) {
            for (const b of [els.legend, els.solve, els.convert, els.guessStart, els.reveal]) b.hidden = true
            els.moveTitle.textContent = m ? moveLabel(m) : "시작 포지션"
            els.reasons.replaceChildren()
            els.lines.replaceChildren()
            ctx.setStatus(m ? `${m.color === "w" ? "백" : "흑"}: ${moveLabel(m)}` : "복기: ▶ 또는 →로 수를 넘기며 중요했던 순간을 찾으세요.")
            return
        }
        const hide = hidden(m)
        els.legend.hidden = !m?.judgment || hide
        els.solve.hidden = !m?.judgment || hide
        els.convert.hidden = !(m?.judgment && winBefore(m) >= WINNING_PERCENT) || hide
        els.guessStart.hidden = els.reveal.hidden = !hide
        if (hide && recap.active) {
            els.moveTitle.replaceChildren(`${moveLabel(m)}${MARK[m.judgment]} `,
                el("span", {className: "badge " + m.judgment.toLowerCase(), textContent: JUDGMENT_TEXT[m.judgment]}))
            els.reasons.replaceChildren(el("li", {className: "guess-note", textContent: "답은 다시 둬 본 뒤에 보입니다."}))
            els.lines.replaceChildren()
            ctx.setStatus(`${moveLabel(m)}${MARK[m.judgment]}: 답을 가렸습니다.`, "accepted")
            return
        }
        if (hide) {
            const who = m.color === "w" ? "백" : "흑"
            els.moveTitle.replaceChildren(`${moveLabel(m)}${MARK[m.judgment]} `,
                el("span", {className: "badge " + m.judgment.toLowerCase(), textContent: JUDGMENT_TEXT[m.judgment]}))
            els.reasons.replaceChildren(el("li", {className: "guess-note",
                textContent: `답을 가렸습니다. 이 수를 두기 전 포지션에서 무엇을 둬야 했는지 먼저 맞혀 보세요${threatOf(m) ? " — 이어서 상대가 노리던 수도 찾습니다" : ""}.`}))
            els.lines.replaceChildren()
            ctx.setStatus(`${who}의 ${JUDGMENT_TEXT[m.judgment]}: ${moveLabel(m)}${MARK[m.judgment]} — 답을 가렸습니다 ("맞혀 보기" 또는 "답 보기").`, "accepted")
            return
        }
        if (!m) {
            els.moveTitle.textContent = "시작 포지션"
            els.reasons.replaceChildren()
            els.lines.replaceChildren()
            ctx.setStatus(`대국 분석 — ▶ 또는 →로 수를 넘기고, "다음 실수"로 ${view.side === "w" ? "백" : "흑"}의 실수로 바로 갑니다.`)
            return
        }
        const who = m.color === "w" ? "백" : "흑"
        els.moveTitle.replaceChildren(`${moveLabel(m)}${markOf(m)} `)
        if (m.judgment) els.moveTitle.append(el("span", {className: "badge " + m.judgment.toLowerCase(), textContent: JUDGMENT_TEXT[m.judgment]}))
        else if (m.praise) els.moveTitle.append(el("span", {className: "badge good", textContent: "좋은 수"}))
        els.reasons.replaceChildren(...(m.praise ? [el("li", {textContent: m.praise.text})] : m.reasons.map(reasonItem)))
        const rows = [["둔 뒤 평가", `${m.eval} (백 기준) · 백 승률 ${Math.round(m.winWhite)}%`]]
        if (m.judgment) {
            rows.push(["잃은 승률", `${m.loss}%p (${who} 기준, 최선수로 두면 ${m.bestEval})`])
            if (m.bestLine.length) rows.push(["추천 수순", lineView("추천 수순", view.fens[m.ply - 1], m.bestLine)])
            if (m.refutation.length) rows.push(["상대의 응수", lineView("상대의 응수", view.fens[m.ply], m.refutation)])
        }
        els.lines.replaceChildren(...rows.flatMap(([k, v]) => [el("dt", {textContent: k}), el("dd", {className: typeof v === "string" ? "" : "san-line"}, v)]))
        ctx.setStatus(m.judgment ? `${who}의 ${JUDGMENT_TEXT[m.judgment]}: ${moveLabel(m)}${MARK[m.judgment]}`
                : m.praise ? `${who}의 좋은 수: ${moveLabel(m)}${praiseMark(m)}` : `${who}: ${moveLabel(m)}`,
            m.judgment === "BLUNDER" ? "wrong" : m.judgment ? "accepted" : m.praise ? "correct" : "")
    }

    // 지난 복기에서 적은 것 한 줄
    const noteText = (s) => ["내 복기", s.thought ? `그때 생각: ${s.thought}` : null, s.understood === false ? "이해하지 못한 수" : null,
        s.cause ? `원인: ${causeText(s.cause)}` : null, s.how ? `다음엔: ${s.how}` : null].filter(Boolean).join(" · ")

    // 이유 한 줄. 엔진이 확인한 위협 수순(demo)이 있으면 판에서 볼 수 있게 붙인다
    function reasonItem(r) {
        const li = el("li", {textContent: r.text})
        if (r.demo?.line.length) li.append(el("span", {className: "reason-demo"}, el("span", {className: "demo-label", textContent: "위협 수순"}), lineView("위협 수순", r.demo.fen, r.demo.line)))
        return li
    }

    // 그 수를 둔 쪽 기준 기대 승률: 둔 뒤 / 두기 전(최선수 기준 = 둔 뒤 + 잃은 만큼)
    const winAfter = (m) => m.color === "w" ? m.winWhite : 100 - m.winWhite
    const winBefore = (m) => winAfter(m) + m.loss

    // 마무리 연습: 이기고 있던 포지션(그 수 직전)에서 Stockfish를 상대로 CONVERT_MOVES수 동안 우세를 지키기
    els.convert.addEventListener("click", () => beginConvert())
    function beginConvert() {
        const m = view?.ply > 0 ? view.result.moves[view.ply - 1] : null
        if (!m?.judgment) return false
        paused = view
        const who = m.color === "w" ? "백" : "흑"
        els.solveText.textContent = `마무리 연습 — ${moveLabel(m)} 직전 포지션 (${who} 차례, 기대 승률 ${Math.round(winBefore(m))}%). `
            + `대국에서는 ${m.san}${MARK[m.judgment]}로 우세를 줄였습니다. ${CONVERT_MOVES}수 동안 우세를 지키며 둬 보세요 — 상대는 Stockfish이고, 최선수가 아니어도 우세를 지키면 정답입니다.`
        setSolveButtons(false)
        return Promise.resolve(ctx.solve(view.fens[m.ply - 1], {convertMoves: CONVERT_MOVES})).then(() => true)   // 풀이 판이 다 놓인 뒤 끝남
    }

    // 실수한 수 직전 포지션을 직접 풀어 보기: 분석 화면은 접어 두고(paused) 풀이 모드로, 끝나면 그 수로 돌아옴
    els.solve.addEventListener("click", () => beginSolve())
    function beginSolve() {
        const m = view?.ply > 0 ? view.result.moves[view.ply - 1] : null
        if (!m?.judgment) return false
        paused = view
        const who = m.color === "w" ? "백" : "흑"
        els.solveText.textContent = `${moveLabel(m)} 직전 포지션 (${who} 차례). 대국에서는 ${m.san}${MARK[m.judgment]}를 뒀습니다 — 더 나은 수를 찾아 판에서 둬 보세요.`
        setSolveButtons(false)
        return Promise.resolve(ctx.solve(view.fens[m.ply - 1])).then(() => true)
    }

    // ---------- 먼저 맞혀 보기 + 상대의 위협 찾기 ----------
    // 1단계: 실수한 수 직전 포지션에서 내 수를 맞혀 봄 (대국에서 둔 수는 알려 주지 않음)
    // 2단계(기물·전술·메이트를 허용한 실수만): 대국에서 둔 수 뒤 포지션에서 상대가 노리던 수를 상대 기물로 둬 봄 — 엔진이 본 상대 최선 응수
    const threatOf = (m) => m.refutation?.length && m.reasons.some(r => THREAT_CODES.has(r.code)) ? m.refutation[0] : null

    els.guess.checked = localStorage.getItem(GUESS_KEY) === "1"
    els.guess.addEventListener("change", () => {
        localStorage.setItem(GUESS_KEY, els.guess.checked ? "1" : "0")
        if (view) goto(view.ply, false)
    })
    els.reveal.addEventListener("click", () => {
        if (!view?.ply) return
        view.revealed.add(view.ply)
        goto(view.ply, false)
    })
    els.guessStart.addEventListener("click", () => beginDrill())

    function beginDrill() {
        const m = view?.ply > 0 ? view.result.moves[view.ply - 1] : null
        if (!m?.judgment) return false
        paused = view
        drill = {m, key: view.key, fens: view.fens, stages: threatOf(m) ? ["guess", "threat"] : ["guess"], index: 0, results: [], passed: null, counted: false}
        return runStage()
    }

    function runStage() {
        const {m, fens, stages, index} = drill
        const who = m.color === "w" ? "백" : "흑", opp = m.color === "w" ? "흑" : "백"
        const step = stages.length > 1 ? `${index + 1}/${stages.length} · ` : ""
        setSolveButtons(true)
        if (stages[index] === "guess") {
            els.solveText.textContent = `${step}먼저 맞혀 보기 — ${moveNo(m)} ${who} 차례. 대국에서는 여기서 ${JUDGMENT_TEXT[m.judgment]}가 나왔습니다. `
                + `무엇을 두겠습니까? 답은 둔 뒤에 보입니다.`
            return Promise.resolve(ctx.solve(fens[m.ply - 1])).then(() => true)
        }
        els.solveText.textContent = `${step}상대의 위협 찾기 — 대국에서는 ${m.san}${MARK[m.judgment]}를 뒀습니다. 이 수 뒤 ${opp} 차례입니다. `
            + `상대가 노리던 수를 찾아 ${opp} 기물로 둬 보세요.`
        return Promise.resolve(ctx.solve(fens[m.ply], {singleMove: true, orientation: m.color,
            prompt: `${opp}(상대) 차례 — 상대가 노리는 수를 찾아 두세요. 한 수만 채점합니다.`})).then(() => true)
    }

    // 맞혀 보기 중에는 "분석으로 돌아가기"가 "답 보기"(그 수의 답을 펼쳐 둠), 단계 사이에는 "다음" 버튼
    function setSolveButtons(inDrill) {
        if (!inDrill) drill = null
        els.solveBack.textContent = inDrill ? "답 보기" : "분석으로 돌아가기"
        els.solveNext.hidden = true
    }

    els.solveNext.addEventListener("click", () => {
        if (!drill || drill.index + 1 >= drill.stages.length) return
        drill.index++
        runStage()
    })
    els.solveBack.addEventListener("click", () => resume())
    els.solveRetry.addEventListener("click", () => {
        els.solveNext.hidden = true
        ctx.retrySolve()
    })

    // 끝난 훈련을 한 번 알림 (대시보드 "오늘 10분"·복습장) — 끝까지 했거나 "답 보기"를 눌렀을 때. 아무것도 안 풀고 답을 봤으면 passed는 null
    function countDrill() {
        if (!drill || drill.counted) return
        drill.counted = true
        if (recap.active) recap.drillDone(drill.m.ply, drill.passed)
        else ctx.drillFinished(drill.passed)
    }

    async function resume() {
        if (!paused) return
        if (drill) {
            countDrill()
            paused.revealed.add(drill.m.ply)
            drill = null
        }
        const v = paused
        paused = null
        await show(v, v.ply, v.side)
    }

    els.first.addEventListener("click", () => goto(0))
    els.prev.addEventListener("click", () => stepBy(-1))
    els.next.addEventListener("click", () => stepBy(1))
    els.last.addEventListener("click", () => goto(view.result.moves.length))
    els.nextError.addEventListener("click", () => {
        const p = nextErrorPly()
        if (p !== null) goto(p)
    })
    document.addEventListener("keydown", (e) => {
        if (!view || e.altKey || e.ctrlKey || e.metaKey) return
        if (/^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement?.tagName || "")) return
        if (e.key === "ArrowLeft" || e.key === "ArrowRight" || (e.key === "Escape" && view.line)) {
            e.preventDefault()
            if (e.key === "Escape") goto(view.ply)
            else stepBy(e.key === "ArrowLeft" ? -1 : 1)
            return
        }
        const to = {Home: 0, End: view.result.moves.length}[e.key]
        if (to === undefined) return
        e.preventDefault()
        goto(to)
    })

    // 결과 화면을 떠난 뒤: 입력 폼과 불러온 목록·요약을 다시 보인다
    function showSetup() {
        els.setup.hidden = false
        els.games.hidden = els.games.childElementCount === 0   // 불러온 목록은 남겨 둠 (다른 대국 고르기)
        els.allBox.hidden = els.games.hidden || !loaded || loaded.games.filter(g => g.userColor).length < 2
        els.stats.hidden = !stats
    }

    return {
        // app.js가 분석 모드를 떠날 때 부름 (연습 시작·분석 끝내기): 결과 화면을 접고 입력 폼으로
        left() {
            leaveLine()
            board.removeArrows()
            moveSeq++
            view = null
            els.result.hidden = true
            els.detail.hidden = true
            els.tip.hidden = true
            if (!paused && recap.active) {   // 복기를 떠남: 뒤에서 돌던 분석도 멈춤
                recap.close()
                seq++
                cancelJob()
                setStatus(null)
            }
            if (paused) {   // 실수 포지션을 푸는 중: 안내와 "분석으로 돌아가기"만 보임
                els.solveBox.hidden = false
                return
            }
            showSetup()
        },

        // ---------- 대시보드(dashboard.js)가 쓰는 것 ----------
        // 아이디의 최근 대국을 불러와 모두 분석·요약한다. onStatus(text, kind)로 진행 상황을 알림.
        // → {user, site, platform, summary, entries, games, failed} 또는 null (이유는 onStatus로 이미 알림)
        async batch({platform, user, max, quick, lessonsDone, onStatus}) {
            const mine = ++seq
            await cancelJob()
            statusSink = onStatus
            try {
                const site = PLATFORM_TEXT[platform]
                setStatus(`${site}에서 ${user}의 최근 대국을 불러오는 중…`, "busy")
                let out
                try {
                    out = await getJson(`${GAMES_URL}?${new URLSearchParams({platform, username: user, max: String(max)})}`)
                } catch {
                    setStatus("서버에 연결할 수 없습니다.", "error")
                    return null
                }
                if (mine !== seq) return null
                if (!out.res.ok || !out.data?.games) {
                    setStatus(`불러오지 못했습니다: ${out.data?.message || out.res.statusText} (${out.data?.error || "HTTP_" + out.res.status})`, "error")
                    return null
                }
                const games = out.data.games.filter(g => g.userColor)
                if (games.length === 0) {
                    setStatus(`${site}에 ${user}의 표준 체스 대국이 없습니다 (최근 기록 기준).`, "error")
                    return null
                }
                const done = await analyseGames(games, site, quick, mine, lessonsDone)
                if (!done) return null
                setStatus(null)
                return {user, site, platform, ...done}
            } finally {
                statusSink = null
            }
        },
        // 저장해 둔 대국(PGN)을 분석 화면으로 연다 (엔진 분석은 서버에 저장돼 있어 금방 뜸). 성공하면 true
        async openPgn(pgn, meta, ply = 0, quick = true) {
            const mine = ++seq
            recap.close()
            await cancelJob()
            const data = await runReview(pgn, meta, mine, "", quick)
            if (!data || mine !== seq) return false
            setStatus(null)
            await show(data, ply)
            return true
        },
        // 그 대국의 ply번째 수를 바로 훈련으로 연다: 맞혀 보기(+ 상대의 위협 찾기), convert면 마무리 연습. 대국을 열지 못하면 false, 그 수가 (이제) 실수로 판정되지 않으면 null
        async startSolve(pgn, meta, ply, convert = false, quick = true) {
            if (!await this.openPgn(pgn, meta, ply, quick)) return false
            return (convert ? beginConvert() : beginDrill()) || null   // 오늘 10분의 실수 포지션은 맞혀 보기 훈련으로
        },
        // app.js: 대국 분석에서 연 풀이 하나가 끝남. 맞혀 보기 훈련 중이면 {more, text}(more: 다음 단계가 있음), 아니면 null
        stageFinished(verdict, uci) {
            if (!drill) return null
            const {m, stages, index} = drill
            drill.results[index] = verdict
            let text
            if (stages[index] === "guess") {
                // 첫 시도만 본다("다시 풀기"는 추천 수를 본 뒤). 대국의 실수를 그대로 두면 채점이 인정해도 맞힌 것이 아님
                drill.passed ??= verdict !== "WRONG" && uci !== m.uci
                text = uci === m.uci ? `대국에서 둔 ${m.san}와 같은 수입니다.`
                    : `대국에서는 ${m.san}${MARK[m.judgment]}를 뒀습니다${m.bestSan ? ` (엔진 추천 ${m.bestSan})` : ""}.`
            } else {
                text = `상대가 노리던 수는 ${threatOf(m)}였습니다${m.refutation.length > 1 ? ` (엔진 수순 ${m.refutation.join(" ")})` : ""}.`
            }
            const more = index + 1 < stages.length
            els.solveNext.hidden = !more
            if (more) els.solveNext.textContent = "다음: 상대의 위협 찾기"
            else countDrill()
            const how = !more && !recap.active ? recap.note(drill.key, m.ply)?.how : null
            if (how) text += ` 지난 복기의 다짐: ${how}`
            return {more, text: text + (more ? ` "다음: 상대의 위협 찾기"로 이어 가세요.` : ` "답 보기"로 돌아가면 이유와 추천 수가 보입니다.`)}
        },
        // 훈련 도중에 나갈 때: 내 수를 이미 뒀으면(추천 수를 봤으므로) 그 결과로 끝난 것으로 침. 손대지 않았으면 그대로
        settleDrill() {
            if (drill && drill.passed !== null) countDrill()
        },
        // 풀이·분석 화면을 정리하고 편집 상태로 (대시보드로 돌아갈 때)
        async abandon() {
            paused = null
            drill = null
            recap.close()
            els.solveBox.hidden = true
            showSetup()     // 풀이 중에 나가면 left()가 접어 둔 채이므로 입력 폼을 되살린다
            await ctx.exit()
        },
        siteName: (platform) => PLATFORM_TEXT[platform],
    }
}
