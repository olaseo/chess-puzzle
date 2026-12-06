// 체스 퍼즐 채점 화면: 포지션 확인 → 목표 선택 → 판에서 수를 둠 → POST /api/grade 결과 표시
// 여러 수 퍼즐: 응답의 opponentReply를 판에 두고, 응수 반영 FEN + mateIn-1로 다음 수를 채점 (puzzleFinished까지)
import {Chessboard, COLOR, INPUT_EVENT_TYPE} from "./vendor/cm-chessboard/src/Chessboard.js"
import {Markers, MARKER_TYPE} from "./vendor/cm-chessboard/src/extensions/markers/Markers.js"
import {PromotionDialog, PROMOTION_DIALOG_RESULT_TYPE} from "./vendor/cm-chessboard/src/extensions/promotion-dialog/PromotionDialog.js"
import {Chess} from "./vendor/chess.js/chess.js"

const API_URL = "api/grade"          // 같은 출처 (Spring이 정적 파일과 API를 함께 서빙)
const REQUEST_TIMEOUT_MS = 20000     // 서버 응답 ≈ 2초 + 엔진 대기 최대 3초, 여유 있게
const REPLY_DELAY_MS = 400           // 채점 결과를 본 뒤 상대 응수가 움직이기까지의 간격

const $ = (id) => document.getElementById(id)
const els = {
    form: $("setup"), fen: $("fen"), ep: $("ep"), goal: $("goal"), mateIn: $("mateIn"),
    mateInBox: $("mateInBox"), theme: $("theme"), setupError: $("setupError"),
    apply: $("apply"), retry: $("retry"), status: $("status"),
    result: $("result"), verdict: $("verdict"), feedback: $("feedback"), details: $("details"),
    moves: $("moves"), moveList: $("moveList"),
}

const board = new Chessboard($("board"), {
    assetsUrl: "vendor/cm-chessboard/assets/",
    style: {pieces: {file: "pieces/standard.svg"}, animationDuration: 200},
    extensions: [{class: Markers, props: {autoMarkers: MARKER_TYPE.square}}, {class: PromotionDialog}],
})

// 퍼즐 상태: 적용된 시작 포지션과 그 위의 chess.js 인스턴스
let puzzle = null        // {fen, goal, mateIn, theme} — 사용자가 적용한 시작 조건 ("다시 풀기"는 여기로)
let game = null          // Chess — 현재 판 (내 수 + 상대 응수까지 반영)
let step = null          // 다음 채점 요청에 쓸 {goal, mateIn, theme}
let history = []         // 수순: [{number, color, san, uci, verdict|null(채점 중), reply: {san, uci}|null}]
let requestSeq = 0       // 늦게 도착한 이전 응답 무시용 (다시 풀기/새 포지션마다 증가)

// ---------- FEN ↔ 입력 컨트롤 동기화 ----------
// 인식 결과처럼 배치만 있는 FEN도 받도록 빠진 필드는 기본값으로 채운다.
function splitFen(text) {
    const parts = text.trim().split(/\s+/)
    return {
        placement: parts[0] || "",
        turn: parts[1] || "w",
        castling: parts[2] || "-",
        ep: parts[3] || "-",
        halfmove: parts[4] || "0",
        fullmove: parts[5] || "1",
    }
}

function controlsFromFen() {
    const f = splitFen(els.fen.value)
    document.querySelectorAll("input[name=turn]").forEach(r => r.checked = r.value === f.turn)
    document.querySelectorAll("input[name=castle]").forEach(c => c.checked = f.castling.includes(c.value))
    els.ep.value = f.ep === "-" ? "" : f.ep
}

function fenFromControls() {
    const f = splitFen(els.fen.value)
    f.turn = document.querySelector("input[name=turn]:checked")?.value || "w"
    const castling = [...document.querySelectorAll("input[name=castle]:checked")].map(c => c.value).join("")
    f.castling = castling || "-"
    f.ep = els.ep.value.trim().toLowerCase() || "-"
    els.fen.value = [f.placement, f.turn, f.castling, f.ep, f.halfmove, f.fullmove].join(" ")
}

els.fen.addEventListener("input", controlsFromFen)
document.querySelectorAll("input[name=turn], input[name=castle]").forEach(i => i.addEventListener("change", fenFromControls))
els.ep.addEventListener("input", fenFromControls)
els.goal.addEventListener("change", () => els.mateInBox.hidden = els.goal.value !== "MATE")

// ---------- 포지션 적용 ----------
els.form.addEventListener("submit", (e) => {
    e.preventDefault()
    fenFromControls()   // 빠진 필드 채우기
    const fen = els.fen.value
    let g
    try {
        g = new Chess(fen)
    } catch (err) {
        showSetupError("FEN이 올바르지 않습니다: " + err.message)
        return
    }
    if (g.moves().length === 0) {
        showSetupError("이 포지션에서 둘 수 있는 수가 없습니다 (메이트 또는 스테일메이트).")
        return
    }
    showSetupError(null)
    const goal = els.goal.value || null
    puzzle = {
        fen,
        goal,
        mateIn: goal === "MATE" && els.mateIn.value ? Number(els.mateIn.value) : null,
        theme: els.theme.value || null,
    }
    startPuzzle()
})

els.retry.addEventListener("click", () => {
    if (puzzle) startPuzzle()
})

function showSetupError(msg) {
    els.setupError.hidden = !msg
    els.setupError.textContent = msg || ""
}

async function startPuzzle() {
    requestSeq++
    game = new Chess(puzzle.fen)
    step = {goal: puzzle.goal, mateIn: puzzle.mateIn, theme: puzzle.theme}
    history = []
    renderMoveList()
    els.result.hidden = true
    els.retry.disabled = false
    board.disableMoveInput()
    board.removeMarkers()
    const color = game.turn() === "w" ? COLOR.white : COLOR.black
    await board.setOrientation(color)
    await board.setPosition(puzzle.fen, false)
    board.enableMoveInput(onMoveInput, color)
    setStatus(`${color === COLOR.white ? "백" : "흑"} 차례입니다. 한 수를 두세요.`)
}

function setStatus(text, kind = "") {
    els.status.textContent = text
    els.status.className = "status " + kind
}

// ---------- 판 입력 ----------
function onMoveInput(event) {
    switch (event.type) {
        case INPUT_EVENT_TYPE.moveInputStarted: {
            const moves = game.moves({square: event.squareFrom, verbose: true})
            if (moves.length === 0) return false
            event.chessboard.addLegalMovesMarkers(moves)
            return true
        }
        case INPUT_EVENT_TYPE.validateMoveInput: {
            event.chessboard.removeLegalMovesMarkers()
            const move = game.moves({square: event.squareFrom, verbose: true}).find(m => m.to === event.squareTo)
            if (!move) return false
            if (move.promotion) {
                event.chessboard.showPromotionDialog(event.squareTo, game.turn() === "w" ? COLOR.white : COLOR.black, (result) => {
                    if (result.type === PROMOTION_DIALOG_RESULT_TYPE.pieceSelected) {
                        playMove(move.from, move.to, result.piece.charAt(1))
                    } else {
                        board.setPosition(game.fen(), true)   // 취소: 기물을 되돌림
                    }
                })
                return true
            }
            playMove(move.from, move.to, null)
            return true
        }
        case INPUT_EVENT_TYPE.moveInputCanceled:
            event.chessboard.removeLegalMovesMarkers()
            return
    }
}

async function playMove(from, to, promotion) {
    const rootFen = game.fen()
    const move = game.move({from, to, promotion: promotion || undefined})
    board.disableMoveInput()
    const entry = {number: fullmoveOf(rootFen), color: move.color, san: move.san,
        uci: move.from + move.to + (move.promotion || ""), verdict: null, reply: null}
    history.push(entry)
    renderMoveList()
    // 캐슬링 룩, 앙파상으로 잡힌 폰, 프로모션 기물까지 판에 반영.
    // validateMoveInput이 true를 돌려준 직후 라이브러리가 기물을 직접 옮기므로, 그 뒤에 맞춘다.
    const fenAfter = game.fen()
    setTimeout(() => {
        board.setPosition(fenAfter, true)
        board.removeMarkers()
        board.addMarker(MARKER_TYPE.frame, from)
        board.addMarker(MARKER_TYPE.frame, to)
    }, 0)

    setStatus(`${move.san} (${entry.uci}) 채점 중… Stockfish 분석에 약 2초 걸립니다.`, "busy")
    await grade(rootFen, entry)
}

// ---------- 채점 요청 ----------
async function grade(rootFen, entry) {
    const seq = ++requestSeq
    const body = {fen: rootFen, move: entry.uci}
    if (step.goal) body.goal = step.goal
    if (step.mateIn) body.mateIn = step.mateIn
    if (step.theme) body.theme = step.theme

    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS)
    let res, data
    try {
        res = await fetch(API_URL, {
            method: "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify(body),
            signal: controller.signal,
        })
        data = await res.json().catch(() => null)
    } catch (err) {
        if (seq !== requestSeq) return
        showError(null, err.name === "AbortError" ? "TIMEOUT" : "NETWORK",
            err.name === "AbortError" ? "응답이 너무 오래 걸립니다." : "서버에 연결할 수 없습니다.")
        return
    } finally {
        clearTimeout(timer)
    }
    if (seq !== requestSeq) return   // 그 사이 다시 풀기/새 포지션
    if (!res.ok) {
        showError(res.status, data?.error || "HTTP_" + res.status, data?.message || res.statusText)
        return
    }
    entry.verdict = data.verdict
    renderMoveList()
    renderResult(rootFen, entry, data)
    await continueOrFinish(seq, data)
}

// ---------- 여러 수 진행 ----------
// 응수가 있으면 판에 두고 다음 수를 받는다. WRONG·메이트 완료·MATE 외 목표면 서버가 puzzleFinished=true.
async function continueOrFinish(seq, r) {
    if (r.puzzleFinished || !r.opponentReply) {
        finishPuzzle(r)
        return
    }
    const entry = history[history.length - 1]
    const uci = r.opponentReply
    let reply
    try {
        reply = game.move({from: uci.slice(0, 2), to: uci.slice(2, 4), promotion: uci[4]})
    } catch {
        reply = null
    }
    if (!reply) {   // 서버와 판 상태가 어긋남 — 이어 갈 수 없으니 여기서 멈춤
        finishPuzzle(r, `상대 응수 ${uci}를 이 판에 둘 수 없어 퍼즐을 이어 갈 수 없습니다.`)
        return
    }
    entry.reply = {san: reply.san, uci}
    // 다음 요청: 서버가 실제 적용한 목표/제한 수 기준 (자동 추정이었어도 같은 목표로 이어 감).
    // 연습 전술(theme)은 첫 수에만 적용한다 — 마무리 수까지 같은 전술일 필요는 없음.
    step = {goal: r.goal, mateIn: r.mateIn ? r.mateIn - 1 : null, theme: null}
    setStatus(`상대가 ${reply.san}로 응수합니다…`, "busy")

    await new Promise(res => setTimeout(res, REPLY_DELAY_MS))
    if (seq !== requestSeq) return
    renderMoveList()
    board.removeMarkers()
    await board.setPosition(game.fen(), true)   // 애니메이션
    if (seq !== requestSeq) return
    board.addMarker(MARKER_TYPE.frame, reply.from)
    board.addMarker(MARKER_TYPE.frame, reply.to)
    board.enableMoveInput(onMoveInput, game.turn() === "w" ? COLOR.white : COLOR.black)
    const left = step.mateIn ? ` (${step.mateIn}수 이내 메이트)` : ""
    setStatus(`상대 응수: ${reply.san}. ${history.length + 1}번째 수를 두세요${left}.`)
}

function finishPuzzle(r, problem = null) {
    const overall = overallVerdict()
    els.verdict.className = "verdict " + overall.toLowerCase()
    els.verdict.textContent = `퍼즐 ${VERDICT_TEXT[overall]} · ${overall}`
    if (problem) {
        els.feedback.textContent = (r.feedback ? r.feedback + " " : "") + problem
    }
    const n = history.length
    let text
    if (overall === "WRONG") {
        text = `퍼즐 종료 — ${n}번째 수 ${history[n - 1].san}: 오답입니다.`
    } else if (game.isCheckmate()) {
        text = `퍼즐 완료: ${VERDICT_TEXT[overall]}! ${n}수 만에 메이트했습니다.`
    } else {
        text = `퍼즐 완료: ${VERDICT_TEXT[overall]}.`
    }
    setStatus(text + ` "다시 풀기"로 처음부터 다시 풀 수 있습니다.`, overall.toLowerCase())
}

// 퍼즐 전체 판정: 한 수라도 WRONG이면 WRONG, ACCEPTED가 있으면 ACCEPTED, 모두 CORRECT면 CORRECT
function overallVerdict() {
    const vs = history.map(h => h.verdict)
    if (vs.includes("WRONG")) return "WRONG"
    if (vs.includes("ACCEPTED")) return "ACCEPTED"
    return "CORRECT"
}

function fullmoveOf(fen) {
    return Number(fen.split(/\s+/)[5]) || 1
}

// 수순 목록: "1. R2d8+ [정답] Rxd8" — 내 수마다 판정, 상대 응수는 회색
function renderMoveList() {
    els.moves.hidden = history.length === 0
    els.moveList.replaceChildren(...history.map((h, i) => {
        const li = document.createElement("li")
        const num = document.createElement("span")
        num.className = "num"
        num.textContent = h.number + (h.color === "w" ? "." : "…")
        const mine = document.createElement("span")
        mine.className = "san"
        mine.textContent = h.san
        const badge = document.createElement("span")
        badge.className = "badge " + (h.verdict ? h.verdict.toLowerCase() : "pending")
        badge.textContent = h.verdict ? VERDICT_TEXT[h.verdict] : "채점 중"
        li.append(num, mine, badge)
        if (h.reply) {
            const reply = document.createElement("span")
            reply.className = "reply"
            reply.textContent = `상대 ${h.reply.san}`
            li.append(reply)
        }
        li.dataset.index = String(i + 1)
        return li
    }))
}

// ---------- 결과 표시 ----------
const VERDICT_TEXT = {CORRECT: "정답", ACCEPTED: "인정", WRONG: "오답"}
const GOAL_TEXT = {MATE: "메이트", WIN_MATERIAL: "기물 이득", BEST: "최선수"}

function renderResult(rootFen, entry, r) {
    const {uci, san} = entry
    els.result.hidden = false
    els.verdict.className = "verdict " + r.verdict.toLowerCase()
    els.verdict.textContent = `${VERDICT_TEXT[r.verdict] || r.verdict} · ${r.verdict}`
    els.feedback.textContent = r.feedback || ""

    const rows = []
    rows.push(["목표", (GOAL_TEXT[r.goal] || r.goal) + (r.goal === "MATE" && r.mateIn ? ` (${r.mateIn}수 이내)` : "")
        + (puzzle.goal ? "" : " — 엔진 추정")])
    rows.push(["둔 수", `${san} (${uci}) · 평가 ${formatEval(r.playedEval)}`])
    if (r.bestMove) rows.push(["엔진 최선수", `${toSan(rootFen, r.bestMove)} (${r.bestMove}) · 평가 ${formatEval(r.bestEval)}`])
    if (r.acceptedMoves?.length) rows.push(["정답 인정 수", r.acceptedMoves.map(m => toSan(rootFen, m)).join(", ")])
    if (r.materialGain !== null && r.materialGain !== undefined) {
        rows.push(["기물 득실", `둔 수 ${signed(r.materialGain)} / 최선 ${signed(r.bestMaterialGain)} (폰=1)`])
    }
    rows.push(["감지된 전술", r.themesFound?.length ? r.themesFound.join(", ") : "없음"])
    if (r.opponentReply && !r.puzzleFinished) {
        rows.push(["상대 응수", `${toSan(game.fen(), r.opponentReply)} (${r.opponentReply}) — 판에 둡니다`])
    }

    els.details.replaceChildren(...rows.flatMap(([k, v]) => {
        const dt = document.createElement("dt")
        dt.textContent = k
        const dd = document.createElement("dd")
        dd.textContent = v
        return [dt, dd]
    }))
    els.verdict.textContent = `${history.length}번째 수 · ` + els.verdict.textContent
}

function showError(httpStatus, code, message) {
    els.result.hidden = false
    els.verdict.className = "verdict error"
    els.verdict.textContent = `오류 · ${code}`
    const hint = httpStatus === 503 ? " 엔진이 바쁘거나 실행되지 않았습니다. 잠시 후 다시 시도하세요."
        : code === "INVALID_FEN" ? " 포지션(차례·캐슬링·앙파상 포함)을 확인하세요." : ""
    const msg = (message || "").trim()
    els.feedback.textContent = msg && hint && !/[.!?。]$/.test(msg) ? msg + "." + hint : msg + hint
    els.details.replaceChildren()
    setStatus("채점하지 못했습니다. 방금 둔 수를 되돌렸으니 다시 둘 수 있습니다.", "error")
    // 채점 못 한 수만 되돌림 (여러 수 퍼즐에서 앞 수순은 유지, 결과 패널은 유지)
    game.undo()
    history.pop()
    renderMoveList()
    board.setPosition(game.fen(), true)
    board.removeMarkers()
    board.enableMoveInput(onMoveInput, game.turn() === "w" ? COLOR.white : COLOR.black)
}

function toSan(fen, uci) {
    try {
        const m = new Chess(fen).move({from: uci.slice(0, 2), to: uci.slice(2, 4), promotion: uci[4]})
        return m.san
    } catch {
        return uci
    }
}

// API 평가값은 항상 백 기준: "M3", "M-3", "+2.50"
function formatEval(e) {
    if (!e) return "-"
    const mate = /^M(-?)(\d+)$/.exec(e)
    if (mate) return `${e} (${mate[1] ? "흑" : "백"} ${mate[2]}수 메이트)`
    return `${e} (백 기준)`
}

function signed(n) {
    if (n === null || n === undefined) return "-"
    return n > 0 ? "+" + n : String(n)
}

// 초기 상태
controlsFromFen()
board.setPosition(splitFen(els.fen.value).placement ? els.fen.value : "8/8/8/8/8/8/8/8 w - - 0 1")
