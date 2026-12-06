// 체스 퍼즐 채점 화면: 포지션 확인 → 목표 선택 → 판에서 한 수 → POST /api/grade 결과 표시
import {Chessboard, COLOR, INPUT_EVENT_TYPE} from "./vendor/cm-chessboard/src/Chessboard.js"
import {Markers, MARKER_TYPE} from "./vendor/cm-chessboard/src/extensions/markers/Markers.js"
import {PromotionDialog, PROMOTION_DIALOG_RESULT_TYPE} from "./vendor/cm-chessboard/src/extensions/promotion-dialog/PromotionDialog.js"
import {Chess} from "./vendor/chess.js/chess.js"

const API_URL = "api/grade"          // 같은 출처 (Spring이 정적 파일과 API를 함께 서빙)
const REQUEST_TIMEOUT_MS = 20000     // 서버 응답 ≈ 2초 + 엔진 대기 최대 3초, 여유 있게

const $ = (id) => document.getElementById(id)
const els = {
    form: $("setup"), fen: $("fen"), ep: $("ep"), goal: $("goal"), mateIn: $("mateIn"),
    mateInBox: $("mateInBox"), theme: $("theme"), setupError: $("setupError"),
    apply: $("apply"), retry: $("retry"), status: $("status"),
    result: $("result"), verdict: $("verdict"), feedback: $("feedback"), details: $("details"),
}

const board = new Chessboard($("board"), {
    assetsUrl: "vendor/cm-chessboard/assets/",
    style: {pieces: {file: "pieces/standard.svg"}, animationDuration: 200},
    extensions: [{class: Markers, props: {autoMarkers: MARKER_TYPE.square}}, {class: PromotionDialog}],
})

// 퍼즐 상태: 적용된 시작 포지션과 그 위의 chess.js 인스턴스
let puzzle = null        // {fen, goal, mateIn, theme}
let game = null          // Chess
let requestSeq = 0       // 늦게 도착한 이전 응답 무시용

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
    // 캐슬링 룩, 앙파상으로 잡힌 폰, 프로모션 기물까지 판에 반영.
    // validateMoveInput이 true를 돌려준 직후 라이브러리가 기물을 직접 옮기므로, 그 뒤에 맞춘다.
    const fenAfter = game.fen()
    setTimeout(() => {
        board.setPosition(fenAfter, true)
        board.removeMarkers()
        board.addMarker(MARKER_TYPE.frame, from)
        board.addMarker(MARKER_TYPE.frame, to)
    }, 0)

    const uci = move.from + move.to + (move.promotion || "")
    setStatus(`${move.san} (${uci}) 채점 중… Stockfish 분석에 약 2초 걸립니다.`, "busy")
    await grade(rootFen, uci, move.san)
}

// ---------- 채점 요청 ----------
async function grade(rootFen, uci, san) {
    const seq = ++requestSeq
    const body = {fen: rootFen, move: uci}
    if (puzzle.goal) body.goal = puzzle.goal
    if (puzzle.mateIn) body.mateIn = puzzle.mateIn
    if (puzzle.theme) body.theme = puzzle.theme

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
    renderResult(rootFen, uci, san, data)
}

// ---------- 결과 표시 ----------
const VERDICT_TEXT = {CORRECT: "정답", ACCEPTED: "인정", WRONG: "오답"}
const GOAL_TEXT = {MATE: "메이트", WIN_MATERIAL: "기물 이득", BEST: "최선수"}

function renderResult(rootFen, uci, san, r) {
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
    if (r.opponentReply) {
        rows.push(["상대 응수", `${toSan(game.fen(), r.opponentReply)} (${r.opponentReply}) — 이어 두기는 아직 지원하지 않습니다`])
    }

    els.details.replaceChildren(...rows.flatMap(([k, v]) => {
        const dt = document.createElement("dt")
        dt.textContent = k
        const dd = document.createElement("dd")
        dd.textContent = v
        return [dt, dd]
    }))
    setStatus(`채점 완료: ${VERDICT_TEXT[r.verdict] || r.verdict}. "다시 풀기"로 다른 수를 시도할 수 있습니다.`,
        r.verdict.toLowerCase())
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
    setStatus("채점하지 못했습니다. 포지션을 되돌렸으니 다시 둘 수 있습니다.", "error")
    // 같은 퍼즐을 바로 다시 시도할 수 있게 시작 포지션으로 복귀 (결과 패널은 유지)
    game = new Chess(puzzle.fen)
    board.setPosition(puzzle.fen, true)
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
