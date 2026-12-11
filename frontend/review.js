// 대국 분석 화면: 아이디로 대국 불러오기(GET /api/games) 또는 PGN 붙여넣기 → 분석(POST /api/review, 진행률 조회)
// → 수마다 판정(?!, ?, ??)과 이유, 한쪽의 "고쳐야 할 점" 충고. 판은 보기 전용 (app.js의 판을 빌려 씀).
// PGN → 수(UCI)·포지션은 chess.js가 한다. 서버는 수 목록만 받는다 (docs/API.md "POST /api/review").

const GAMES_URL = "api/games"
const REVIEW_URL = "api/review"
const LOAD_TIMEOUT_MS = 30000      // 사이트 응답 대기 (서버 쪽 20초 + 여유)
const POLL_MS = 700                // 분석 진행률 조회 간격
const MARK = {INACCURACY: "?!", MISTAKE: "?", BLUNDER: "??"}
const JUDGMENT_TEXT = {INACCURACY: "부정확한 수", MISTAKE: "실수", BLUNDER: "블런더"}
const PLATFORM_TEXT = {LICHESS: "Lichess", CHESSCOM: "Chess.com"}
const PRACTICE_TEXT = {FORK: "포크", PIN: "핀", SKEWER: "스큐어", DISCOVERED_ATTACK: "디스커버드 어택",
    HANGING_PIECE: "공짜 기물", MATE: "메이트"}
// 판 표시: 실수로 판정된 둔 수(빨강)·엔진 추천 수(초록) — markers.svg의 칸 채우기 + style.css 색
const MARK_BAD = {class: "marker-review-bad", slice: "markerSquare"}
const MARK_BEST = {class: "marker-review-best", slice: "markerSquare"}
// 그래프 크기 (SVG 좌표). 화면 너비에 맞춰 같은 비율로 늘어남
const G = {w: 600, h: 120, left: 8, right: 8, top: 8, bottom: 8}

const $ = (id) => document.getElementById(id)
const el = (tag, props = {}, ...children) => {
    const e = Object.assign(document.createElement(tag), props)
    e.append(...children)
    return e
}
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
        detail: $("reviewDetail"), first: $("reviewFirst"), prev: $("reviewPrev"), next: $("reviewNext"),
        last: $("reviewLast"), nextError: $("reviewNextError"), moveTitle: $("reviewMoveTitle"),
        reasons: $("reviewReasons"), lines: $("reviewLines"), legend: $("reviewLegend"),
    }

    let seq = 0            // 늦게 도착한 응답 무시용
    let jobId = null       // 진행 중인 분석 작업
    let view = null        // 보고 있는 분석: {meta, fens, result, ply, side}

    function setStatus(text, kind = "") {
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
        setStatus(`${site}에서 ${user}의 최근 대국을 불러오는 중…`, "busy")
        let out
        try {
            out = await getJson(`${GAMES_URL}?${new URLSearchParams({platform: els.platform.value, username: user, max: "10"})}`)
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
        setStatus(`대국 ${out.data.games.length}개 — 분석할 대국을 고르세요.`)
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
        await cancelJob()
        let game
        try {
            game = new Chess()
            game.loadPgn(pgn)
        } catch (err) {
            setStatus(`PGN을 읽을 수 없습니다: ${err.message}`, "error")
            return
        }
        const history = game.history({verbose: true})
        if (history.length === 0) {
            setStatus("수가 없는 대국입니다.", "error")
            return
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
        const body = {fen: fens[0], moves: history.map(m => m.lan)}

        setStatus("분석을 시작합니다…", "busy")
        let out
        try {
            out = await getJson(REVIEW_URL, {method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify(body)})
        } catch {
            if (mine === seq) setStatus("서버에 연결할 수 없습니다.", "error")
            return
        }
        if (mine !== seq) return
        if (!out.res.ok || !out.data?.id) {
            setStatus(`분석을 시작하지 못했습니다: ${out.data?.message || out.res.statusText} (${out.data?.error || "HTTP_" + out.res.status})`, "error")
            return
        }
        jobId = out.data.id
        els.progressBox.hidden = false
        let st = out.data
        let failures = 0
        while (st.status === "QUEUED" || st.status === "RUNNING") {
            els.progress.max = st.total
            els.progress.value = st.done
            setStatus(st.status === "QUEUED" ? "다른 대국 분석이 끝나기를 기다리는 중…"
                : `Stockfish가 분석하는 중… ${st.done}/${st.total} 포지션`, "busy")
            await new Promise(r => setTimeout(r, POLL_MS))
            if (mine !== seq) return
            try {
                const next = await getJson(`${REVIEW_URL}/${jobId}`)
                if (mine !== seq) return
                if (!next.res.ok) throw new Error(next.data?.message || "HTTP " + next.res.status)
                st = next.data
                failures = 0
            } catch (err) {
                if (mine !== seq) return
                if (++failures >= 5) {   // 잠깐 끊긴 것은 넘어가고, 계속 안 되면 멈춤
                    st = {status: "FAILED", message: "서버에서 진행 상황을 받지 못했습니다", error: "NO_RESPONSE"}
                }
            }
        }
        jobId = null
        els.progressBox.hidden = true
        if (st.status !== "DONE") {
            setStatus(st.status === "CANCELLED" ? "분석을 취소했습니다."
                : `분석하지 못했습니다: ${st.message || ""} (${st.error || st.status})`, st.status === "CANCELLED" ? "" : "error")
            return
        }
        setStatus(null)
        await show({meta: info, fens, result: st.result})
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
        await cancelJob()
        setStatus("분석을 취소했습니다.")
    })

    // ---------- 결과 화면 ----------
    async function show(data) {
        await ctx.enter()
        view = {...data, ply: 0, side: data.meta.userColor === "black" ? "b" : "w"}
        els.setup.hidden = true
        els.games.hidden = true
        els.result.hidden = false
        els.detail.hidden = false
        const m = view.meta
        const title = `${m.white}${m.whiteRating ? ` (${m.whiteRating})` : ""} – ${m.black}${m.blackRating ? ` (${m.blackRating})` : ""} · ${m.result}`
        els.gameTitle.replaceChildren(el("strong", {textContent: title}))
        if (m.url) {
            els.gameTitle.append(" · ", el("a", {href: m.url, target: "_blank", rel: "noopener", textContent: `${m.site} 원본`}))
        }
        renderMoves()
        renderGraph()
        await setSide(view.side)
    }

    async function setSide(side) {
        view.side = side
        els.sideWhite.setAttribute("aria-pressed", String(side === "w"))
        els.sideBlack.setAttribute("aria-pressed", String(side === "b"))
        els.sideWhite.textContent = `백 ${view.meta.white}`
        els.sideBlack.textContent = `흑 ${view.meta.black}`
        renderSummary()
        els.moves.querySelectorAll("button").forEach(b => b.classList.toggle("other-side", b.dataset.color !== side))
        const color = side === "w" ? COLOR.white : COLOR.black
        if (board.getOrientation() !== color) await board.setOrientation(color)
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
        els.advice.replaceChildren(...s.advice.map(a => {
            const li = el("li", {}, el("span", {textContent: a.text}))
            if (a.examples.length) {
                const ex = el("span", {className: "examples"}, "해당 수: ")
                a.examples.forEach((label, i) => {
                    const mv = view.result.moves.find(m => moveLabel(m) === label && m.color === view.side)
                    const b = el("button", {type: "button", className: "link", textContent: label})
                    if (mv) b.addEventListener("click", () => goto(mv.ply))
                    ex.append(i ? ", " : "", b)
                })
                li.append(ex)
            }
            if (a.practice) {
                const b = el("button", {type: "button", className: "secondary practice-link", textContent: `${PRACTICE_TEXT[a.practice] || a.practice} 연습하기`})
                b.addEventListener("click", () => ctx.practice(a.practice))
                li.append(b)
            }
            return li
        }))
    }

    const moveLabel = (m) => `${m.moveNumber}${m.color === "w" ? ". " : "… "}${m.san}`

    function renderMoves() {
        els.moves.replaceChildren(...view.result.moves.map(m => {
            const b = el("button", {type: "button", title: m.judgment ? JUDGMENT_TEXT[m.judgment] : ""},
                el("span", {className: "num", textContent: m.color === "w" ? `${m.moveNumber}.` : (m.ply === 1 ? `${m.moveNumber}…` : "")}),
                el("span", {className: "san", textContent: m.san + (m.judgment ? MARK[m.judgment] : "")}))
            b.dataset.ply = String(m.ply)
            b.dataset.color = m.color
            if (m.judgment) b.classList.add(m.judgment.toLowerCase())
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
            if (m.judgment !== "MISTAKE" && m.judgment !== "BLUNDER") continue
            const cx = x(m.ply), cy = y(m.winWhite)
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
            els.tip.textContent = `${moveLabel(m)}${m.judgment ? MARK[m.judgment] + " " + JUDGMENT_TEXT[m.judgment] : ""} · 백 승률 ${Math.round(m.winWhite)}% (${m.eval})`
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
    async function goto(ply, animated = true) {
        if (!view) return
        const n = view.result.moves.length
        view.ply = Math.max(0, Math.min(n, ply))
        const m = view.ply > 0 ? view.result.moves[view.ply - 1] : null
        board.removeMarkers()
        await board.setPosition(view.fens[view.ply], animated)
        if (!view) return
        if (m) {
            const played = m.judgment ? MARK_BAD : MARKER_TYPE.frame
            board.addMarker(played, m.uci.slice(0, 2))
            board.addMarker(played, m.uci.slice(2, 4))
            if (m.judgment && m.bestUci && m.bestUci !== m.uci) {
                board.addMarker(MARK_BEST, m.bestUci.slice(0, 2))
                board.addMarker(MARK_BEST, m.bestUci.slice(2, 4))
            }
        }
        els.moves.querySelectorAll("button").forEach(b => {
            const current = Number(b.dataset.ply) === view.ply
            b.setAttribute("aria-current", String(current))
            if (current) b.scrollIntoView({block: "nearest"})
        })
        const gx = m ? view.graph.x(m.ply) : -10
        view.graph.cursor.setAttribute("x1", gx)
        view.graph.cursor.setAttribute("x2", gx)
        els.first.disabled = els.prev.disabled = view.ply === 0
        els.last.disabled = els.next.disabled = view.ply === n
        els.nextError.disabled = nextErrorPly() === null
        renderDetail(m)
    }

    // 고른 쪽의 다음 실수·블런더 (끝까지 없으면 처음부터 다시 찾음)
    function nextErrorPly() {
        const errors = view.result.moves.filter(m => m.color === view.side && (m.judgment === "MISTAKE" || m.judgment === "BLUNDER"))
        if (errors.length === 0) return null
        return (errors.find(m => m.ply > view.ply) || errors[0]).ply
    }

    function renderDetail(m) {
        els.legend.hidden = !m?.judgment
        if (!m) {
            els.moveTitle.textContent = "시작 포지션"
            els.reasons.replaceChildren()
            els.lines.replaceChildren()
            ctx.setStatus(`대국 분석 — ▶ 또는 →로 수를 넘기고, "다음 실수"로 ${view.side === "w" ? "백" : "흑"}의 실수로 바로 갑니다.`)
            return
        }
        const who = m.color === "w" ? "백" : "흑"
        els.moveTitle.replaceChildren(`${moveLabel(m)}${m.judgment ? MARK[m.judgment] : ""} `)
        if (m.judgment) els.moveTitle.append(el("span", {className: "badge " + m.judgment.toLowerCase(), textContent: JUDGMENT_TEXT[m.judgment]}))
        els.reasons.replaceChildren(...m.reasons.map(r => el("li", {textContent: r.text})))
        const rows = [["둔 뒤 평가", `${m.eval} (백 기준) · 백 승률 ${Math.round(m.winWhite)}%`]]
        if (m.judgment) {
            rows.push(["잃은 승률", `${m.loss}%p (${who} 기준, 최선수로 두면 ${m.bestEval})`])
            if (m.bestLine.length) rows.push(["추천 수순", m.bestLine.join(" ")])
            if (m.refutation.length) rows.push(["상대의 응수", m.refutation.join(" ")])
        }
        els.lines.replaceChildren(...rows.flatMap(([k, v]) => [el("dt", {textContent: k}), el("dd", {className: k.endsWith("수순") || k.endsWith("응수") ? "san-line" : "", textContent: v})]))
        ctx.setStatus(m.judgment ? `${who}의 ${JUDGMENT_TEXT[m.judgment]}: ${moveLabel(m)}${MARK[m.judgment]}` : `${who}: ${moveLabel(m)}`,
            m.judgment === "BLUNDER" ? "wrong" : m.judgment ? "accepted" : "")
    }

    els.first.addEventListener("click", () => goto(0))
    els.prev.addEventListener("click", () => goto(view.ply - 1))
    els.next.addEventListener("click", () => goto(view.ply + 1))
    els.last.addEventListener("click", () => goto(view.result.moves.length))
    els.nextError.addEventListener("click", () => {
        const p = nextErrorPly()
        if (p !== null) goto(p)
    })
    document.addEventListener("keydown", (e) => {
        if (!view || e.altKey || e.ctrlKey || e.metaKey) return
        if (/^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement?.tagName || "")) return
        const to = {ArrowLeft: view.ply - 1, ArrowRight: view.ply + 1, Home: 0, End: view.result.moves.length}[e.key]
        if (to === undefined) return
        e.preventDefault()
        goto(to)
    })

    return {
        // app.js가 분석 모드를 떠날 때 부름 (연습 시작·분석 끝내기): 결과 화면을 접고 입력 폼으로
        left() {
            view = null
            els.result.hidden = true
            els.detail.hidden = true
            els.setup.hidden = false
            els.games.hidden = els.games.childElementCount === 0   // 불러온 목록은 남겨 둠 (다른 대국 고르기)
            els.tip.hidden = true
        },
    }
}
