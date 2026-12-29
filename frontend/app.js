// 체스 퍼즐 채점 화면. 한 페이지에 두 모드:
//  - 편집 모드: 이미지 업로드(POST /api/recognize) 또는 FEN → 판에서 기물 수정·뒤집기 → 차례·캐슬링·앙파상 입력
//  - 풀이 모드: 판에서 수를 둠 → POST /api/grade 결과 표시
// 여러 수 퍼즐: 응답의 opponentReply를 판에 두고, 응수 반영 FEN + mateIn-1로 다음 수를 채점 (puzzleFinished까지)
// 테마 연습: GET /api/puzzles/random으로 Lichess 퍼즐을 받아 상대 첫 수를 자동으로 둔 뒤 같은 풀이 흐름으로 채점.
//   연습 중에는 편집 폼을 숨기고 건드리지 않는다 ("판 수정으로" → 연습 전 편집 상태)
//  - 대국 분석 모드("review"): review.js가 판을 보기 전용으로 쓴다 (수 입력·편집 없음). 들어가고 나갈 때만 여기 setMode를 거친다
import {Chessboard, COLOR, INPUT_EVENT_TYPE, POINTER_EVENTS} from "./vendor/cm-chessboard/src/Chessboard.js"
import {Markers, MARKER_TYPE} from "./vendor/cm-chessboard/src/extensions/markers/Markers.js"
import {Arrows} from "./vendor/cm-chessboard/src/extensions/arrows/Arrows.js"
import {PromotionDialog, PROMOTION_DIALOG_RESULT_TYPE} from "./vendor/cm-chessboard/src/extensions/promotion-dialog/PromotionDialog.js"
import {Chess} from "./vendor/chess.js/chess.js"
import {initReview} from "./review.js"
import {initDashboard} from "./dashboard.js"

const API_URL = "api/grade"          // 같은 출처 (Spring이 정적 파일과 API를 함께 서빙)
const REQUEST_TIMEOUT_MS = 20000     // 서버 응답: 분석 2번(각 최대 2초, 보통 1초 안) + 엔진 대기 최대 3초, 여유 있게
const REPLY_DELAY_MS = 400           // 채점 결과를 본 뒤 상대 응수가 움직이기까지의 간격
const RECOGNIZE_URL = "api/recognize"   // Spring이 인식 서버로 중계 (docs/DECISIONS.md)
const RECOGNIZE_TIMEOUT_MS = 60000      // 판 여러 개인 큰 페이지는 수 초
const MAX_IMAGE_BYTES = 10 * 1024 * 1024
const EMPTY_PLACEMENT = "8/8/8/8/8/8/8/8"
const PUZZLES_URL = "api/puzzles/random"   // 테마 연습 (docs/API.md)
const OPPONENT_MOVE_DELAY_MS = 600          // 연습 퍼즐: 판을 보여 준 뒤 상대 첫 수를 두기까지
const RECENT_LIMIT = 30                     // 최근 받은 퍼즐 id — 다음 요청의 exclude (반복 줄이기)
// 인식이 애매한 칸 표시 (markers.svg의 그림 조각 + style.css의 색)
const UNCERTAIN = {class: "marker-uncertain", slice: "markerSquare"}
const UNCERTAIN_FRAME = {class: "marker-uncertain-frame", slice: "markerFrame"}

const $ = (id) => document.getElementById(id)
const els = {
    form: $("setup"), fen: $("fen"), ep: $("ep"), goal: $("goal"), mateIn: $("mateIn"),
    mateInBox: $("mateInBox"), theme: $("theme"), setupError: $("setupError"),
    apply: $("apply"), retry: $("retry"), status: $("status"),
    result: $("result"), verdict: $("verdict"), feedback: $("feedback"), details: $("details"),
    moves: $("moves"), moveList: $("moveList"), board: $("board"), checks: $("checks"),
    imageFile: $("imageFile"), dropZone: $("dropZone"), recogStatus: $("recogStatus"),
    boardPicker: $("boardPicker"), boardPickerLabel: $("boardPickerLabel"), boardList: $("boardList"),
    cropBox: $("cropBox"), cropView: $("cropView"), palette: $("palette"),
    flipBoard: $("flipBoard"), clearBoard: $("clearBoard"), resetRecog: $("resetRecog"),
    orientationLabel: $("orientationLabel"), backToEdit: $("backToEdit"), turnAuto: $("turnAuto"),
    practiceTheme: $("practiceTheme"), practiceLevel: $("practiceLevel"), practiceNew: $("practiceNew"),
    practiceRetry: $("practiceRetry"), practiceReveal: $("practiceReveal"), practiceExit: $("practiceExit"),
    practiceStatus: $("practiceStatus"), practiceDetails: $("practiceDetails"), practiceSolution: $("practiceSolution"),
    practiceSolutionMoves: $("practiceSolutionMoves"), practicePuzzleLink: $("practicePuzzleLink"),
    practiceGameLink: $("practiceGameLink"), practiceMateIn: $("practiceMateIn"), practiceMateInBox: $("practiceMateInBox"),
}

const board = new Chessboard($("board"), {
    assetsUrl: "vendor/cm-chessboard/assets/",
    style: {cssClass: "ink", pieces: {file: "pieces/standard.svg"}, animationDuration: 200},
    extensions: [{class: Markers, props: {autoMarkers: MARKER_TYPE.square}}, {class: PromotionDialog},
        {class: Arrows, props: {offsetFrom: 0.3, headSize: 5}}],
})

// 판 돌리기는 한 번에 하나씩. cm-chessboard는 도는 중에 온 다음 요청을 경고만 남기고 버려서,
// 모드를 빠르게 바꾸면(분석 → 판 수정, 연습 시작 직후 나가기) 판이 엉뚱한 방향으로 남을 수 있다 → 줄을 세워 차례로 돌린다
let turning = Promise.resolve()
function turnBoard(color) {
    const turn = turning.then(() => board.getOrientation() !== color ? board.setOrientation(color) : undefined)
    turning = turn.catch(() => {})
    return turn
}

// 퍼즐 상태: 적용된 시작 포지션과 그 위의 chess.js 인스턴스
let puzzle = null        // {fen, goal, mateIn, theme, lichess} — 시작 조건 ("다시 풀기"는 여기로). lichess: 연습 퍼즐 API 응답(아니면 없음)
                         // 대국 분석에서 온 풀이: fromReview, singleMove(한 수만 채점), orientation("w"|"b": 판 방향, 없으면 둘 차례 쪽), prompt(시작 안내)
let game = null          // Chess — 현재 판 (내 수 + 상대 응수까지 반영)
let step = null          // 다음 채점 요청에 쓸 {goal, mateIn, theme}
let history = []         // 수순: [{number, color, san, uci, verdict|null(채점 중), reply: {san, uci}|null}]
let requestSeq = 0       // 늦게 도착한 이전 응답 무시용 (다시 풀기/새 포지션마다 증가)

// 편집 모드 상태
let mode = "edit"        // "edit" | "solve" | "review"
const editor = {
    tool: "wq",              // 팔레트 도구: "wk".."bp" | "erase" | "toggle"
    bottom: "w",             // 판 아래쪽 색 (이미지 화면 방향과 같게 보여 줌)
    uncertain: new Set(),    // 인식이 애매한 칸 — 사용자가 고친 칸은 빠짐
    edited: false,           // 인식 뒤 사용자가 배치를 바꿨는가 (인식 서버 경고는 바꾸기 전 배치 기준)
    turnChosen: true,        // 차례를 사용자가 골랐는가 (이미지를 불러오면 false → 풀이 전 필수)
    turnFromImage: null,     // 이미지에서 읽어 미리 고른 차례: "b"(● 있음)·"w"(● 확실히 없음)·null — 사용자가 차례를 만지면 null
}
let recog = null         // {img, scale, boards, selected} — 마지막 인식 결과
let recogSeq = 0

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

els.fen.addEventListener("input", () => {
    controlsFromFen()
    // 이미지를 불러온 뒤 차례를 아직 안 골랐으면 FEN의 기본값(w)으로 고른 것처럼 보이지 않게
    if (!editor.turnChosen) document.querySelectorAll("input[name=turn]").forEach(r => r.checked = false)
    // FEN 글자로 차례를 바꾸면 "이미지에서 읽음" 안내는 더 이상 맞지 않음
    if (editor.turnFromImage && splitFen(els.fen.value).turn !== editor.turnFromImage) editor.turnFromImage = null
    // FEN을 직접 고치면 판도 따라감 (배치 필드가 8줄 형식일 때만)
    const placement = splitFen(els.fen.value).placement
    if (mode === "edit" && /^([1-8pnbrqkPNBRQK]+\/){7}[1-8pnbrqkPNBRQK]+$/.test(placement)) {
        editor.edited = true
        setUncertain([])
        board.setPosition(placement, false)
    }
    afterPositionChange()
})
document.querySelectorAll("input[name=turn]").forEach(i => i.addEventListener("change", () => {
    editor.turnChosen = true
    editor.turnFromImage = null
    fenFromControls()
    afterPositionChange()
}))
document.querySelectorAll("input[name=castle]").forEach(i => i.addEventListener("change", () => {
    fenFromControls()
    afterPositionChange()
}))
els.ep.addEventListener("input", () => {
    fenFromControls()
    afterPositionChange()
})
els.goal.addEventListener("change", () => els.mateInBox.hidden = els.goal.value !== "MATE")

// ---------- 풀이 시작 ----------
// 시작 전 FEN 유효성 확인 (화면에서 미리 알려 주기 위함 — 최종 검증은 채점 API)
els.form.addEventListener("submit", (e) => {
    e.preventDefault()
    if (mode !== "edit") return
    fenFromControls()   // 빠진 필드 채우기
    const fen = els.fen.value
    const errors = positionProblems(fen).filter(p => p.level === "error")
    renderChecks()
    if (errors.length) {
        showSetupError("풀이를 시작할 수 없습니다: " + errors.map(p => p.text).join(" / "))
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
els.backToEdit.addEventListener("click", () => backToEdit())

function showSetupError(msg) {
    els.setupError.hidden = !msg
    els.setupError.textContent = msg || ""
}

async function startPuzzle() {
    const seq = ++requestSeq
    setMode("solve")
    game = new Chess(puzzle.fen)
    // 연습 퍼즐(MATE 아님): 정답 수순의 내 수 개수만큼 둔다 — 서버에 남은 수(movesLeft)를 알려 응수를 받음
    // 대국 분석의 마무리 연습(goal CONVERT)은 정한 수만큼 Stockfish 응수를 받으며 이어 둔다
    const movesLeft = puzzle.movesLeft ?? (puzzle.lichess && puzzle.goal !== "MATE" ? (puzzle.lichess.solution.length + 1) / 2 : null)
    step = {goal: puzzle.goal, mateIn: puzzle.mateIn, theme: puzzle.theme, movesLeft}
    history = []
    renderMoveList()
    els.result.hidden = true
    els.retry.disabled = false
    board.disableMoveInput()
    board.removeMarkers()
    els.practiceSolution.hidden = true
    els.practiceReveal.disabled = false
    const color = game.turn() === "w" ? COLOR.white : COLOR.black
    // 상대의 위협 찾기: 상대 수를 두지만 판은 내 쪽에서 본다
    await turnBoard(puzzle.orientation ? (puzzle.orientation === "w" ? COLOR.white : COLOR.black) : color)
    if (seq !== requestSeq) return   // 판을 돌리는 사이 "판 수정으로"·다른 퍼즐로 넘어감
    const side = color === COLOR.white ? "백" : "흑"
    if (puzzle.lichess) {
        // Lichess 퍼즐: FEN은 상대 첫 수 전 → 그 판을 보인 뒤 상대 첫 수를 두고 시작 (puzzle.fen은 둔 뒤)
        const first = puzzle.lichess.opponentFirstMove
        await board.setPosition(puzzle.lichess.fen, false)
        setStatus("상대가 수를 둡니다…", "busy")
        await new Promise(res => setTimeout(res, OPPONENT_MOVE_DELAY_MS))
        if (seq !== requestSeq) return
        await board.setPosition(puzzle.fen, true)
        if (seq !== requestSeq) return
        board.addMarker(MARKER_TYPE.frame, first.slice(0, 2))
        board.addMarker(MARKER_TYPE.frame, first.slice(2, 4))
        board.enableMoveInput(onMoveInput, color)
        const goal = puzzle.goal === "MATE" ? `${puzzle.mateIn}수 메이트` : GOAL_TEXT[puzzle.goal]
        const tactic = puzzle.theme ? `, 연습 전술: ${THEME_TEXT[puzzle.theme]}` : ""   // 메이트 연습은 theme 없음
        setStatus(`상대 수: ${toSan(puzzle.lichess.fen, first)}. ${side} 차례 — 목표: ${goal}${tactic}. 한 수를 두세요${movesLeft > 1 ? ` (남은 내 수 ${movesLeft})` : ""}.`)
        return
    }
    await board.setPosition(puzzle.fen, false)
    if (seq !== requestSeq) return
    board.enableMoveInput(onMoveInput, color)
    setStatus(puzzle.prompt || (puzzle.goal === "CONVERT"
        ? `${side} 차례 — 마무리 연습: ${movesLeft}수 동안 우세를 지키세요 (상대는 Stockfish). 최선수가 아니어도 우세를 지키면 정답입니다.`
        : `${side} 차례입니다. 한 수를 두세요.`))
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
    if (step.movesLeft) body.movesLeft = step.movesLeft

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
    const reply = chooseReply(data)
    renderResult(rootFen, entry, data, reply)
    await continueOrFinish(seq, data, reply)
}

// ---------- 여러 수 진행 ----------
// 응수가 있으면 판에 두고 다음 수를 받는다. WRONG·체크메이트, MATE 외 목표는 남은 수(movesLeft)가 없거나 1이면 서버가 puzzleFinished=true.
// 상대 응수 고르기: 연습 퍼즐에서 지금까지 Lichess 수순대로 뒀으면 Lichess 다음 응수, 벗어났으면 서버 응수 (DECISIONS "정답 수순 끝까지")
function chooseReply(r) {
    if (r.puzzleFinished || !r.opponentReply || puzzle.singleMove) return null
    if (!puzzle.lichess) return r.opponentReply
    const sol = puzzle.lichess.solution
    const onLine = history.every((h, i) => h.uci === sol[2 * i] && (i === history.length - 1 || h.reply?.uci === sol[2 * i + 1]))
    const next = sol[2 * history.length - 1]
    return onLine && next ? next : r.opponentReply
}

async function continueOrFinish(seq, r, uci) {
    if (!uci) {
        finishPuzzle(r)
        return
    }
    const entry = history[history.length - 1]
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
    // 연습 퍼즐(MATE 아님)은 퍼즐 목표 그대로 + 남은 수 하나 줄임 (서버가 BEST로 바꿔 채점했어도 다음 수는 다시 퍼즐 목표로)
    step = step.movesLeft
        ? {goal: puzzle.goal, mateIn: null, theme: null, movesLeft: step.movesLeft - 1}
        : {goal: r.goal, mateIn: r.mateIn ? r.mateIn - 1 : null, theme: null, movesLeft: null}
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
    const left = step.mateIn ? ` (${step.mateIn}수 이내 메이트)` : step.movesLeft ? ` (남은 내 수 ${step.movesLeft})` : ""
    setStatus(`상대 응수: ${reply.san}. ${history.length + 1}번째 수를 두세요${left}.`)
}

function finishPuzzle(r, problem = null) {
    const overall = overallVerdict()
    // 대국 분석의 맞혀 보기 훈련은 단계가 여럿 — 훈련이 끝날 때 review.js가 drillFinished로 알림
    const stage = puzzle.fromReview ? review.stageFinished(overall, history[0]?.uci) : null
    if (!stage) dashboard.puzzleFinished()   // "오늘 10분" 진행 중이면 한 개 끝난 것으로 셈 (dashboard.js)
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
    if (puzzle.fromReview) {
        if (puzzle.goal === "CONVERT" && overall !== "WRONG") {
            text = game.isCheckmate() ? `마무리 연습 완료: ${n}수 만에 메이트했습니다.` : `마무리 연습 완료: ${n}수 동안 우세를 지켰습니다.`
        }
        setStatus(text + (stage ? " " + stage.text : ` "분석으로 돌아가기"로 대국으로 돌아가거나 "다시 풀기"로 다시 풀 수 있습니다.`), overall.toLowerCase())
        return
    }
    if (puzzle.lichess) {
        showPracticeSolution()
        setStatus(text + ` 아래에 Lichess 정답 수순이 있습니다. "새 퍼즐"로 다음 퍼즐, "다시 풀기"로 처음부터.`, overall.toLowerCase())
        return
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
const GOAL_TEXT = {MATE: "메이트", WIN_MATERIAL: "기물 이득", BEST: "최선수", CONVERT: "우세 지키기"}
const THEME_TEXT = {FORK: "포크 (FORK)", PIN: "핀 (PIN)", SKEWER: "스큐어 (SKEWER)",
    DISCOVERED_ATTACK: "디스커버드 어택 (DISCOVERED_ATTACK)", HANGING_PIECE: "공짜 기물 (HANGING_PIECE)"}

function renderResult(rootFen, entry, r, reply) {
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
    // 메이트 연습은 전술 연습이 아니라 판정에 쓰지 않는 감지 결과를 보이지 않음 (DECISIONS "메이트 연습 모드")
    if (puzzle.lichess?.kind !== "MATE") rows.push(["감지된 전술", r.themesFound?.length ? r.themesFound.join(", ") : "없음"])
    if (reply) {
        const from = reply === r.opponentReply ? "" : " — Lichess 수순"
        rows.push(["상대 응수", `${toSan(game.fen(), reply)} (${reply}) — 판에 둡니다${from}`])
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

// ---------- 편집 모드 ----------
function setMode(m) {
    if (mode === "review" && m !== "review") review.left()   // 분석 화면을 떠남 (연습 시작·판 수정으로)
    mode = m
    const solving = m === "solve"
    const editing = m === "edit"
    document.body.classList.toggle("solving", solving)
    document.body.classList.toggle("reviewing", m === "review")
    document.body.classList.toggle("practice", solving && !!puzzle?.lichess)
    document.body.classList.toggle("review-solve", solving && !!puzzle?.fromReview)   // 대국 분석의 실수 포지션 풀기
    els.board.classList.toggle("editing", editing)
    // 풀이 중에는 포지션·목표 입력을 잠근다 ("판 수정으로"를 눌러 돌아가서 바꿈)
    els.form.querySelectorAll("input, textarea, select").forEach(i => i.disabled = solving)
    els.apply.disabled = solving
    els.backToEdit.hidden = !solving
    els.retry.hidden = !solving
    if (!editing) {
        board.disableSquareSelect(POINTER_EVENTS.pointerdown)
        els.checks.hidden = true
    } else {
        board.enableSquareSelect(POINTER_EVENTS.pointerdown, onSquareSelect)
        updateCastlingAvailability()
    }
}

async function backToEdit() {
    requestSeq++                 // 채점 중이던 응답은 무시
    board.disableMoveInput()
    board.removeMarkers()
    history = []
    renderMoveList()
    els.result.hidden = true
    showSetupError(null)
    els.practiceSolution.hidden = true
    if (puzzle?.lichess || puzzle?.fromReview) {
        // 연습 퍼즐·대국 분석의 포지션은 편집기로 가져오지 않음: 편집 중이던 FEN·인식 결과가 그대로 남아 있음
        puzzle = null
    } else if (puzzle) {
        els.fen.value = puzzle.fen
        controlsFromFen()
    }
    setMode("edit")
    await showOnBoard(splitFen(els.fen.value).placement)
    afterPositionChange()
    setStatus(`판을 확인·수정한 뒤 "풀이 시작"을 누르세요.`)
}

// 편집 판에 배치를 그린다: 아래쪽 색(editor.bottom) 방향 + 애매한 칸 표시
async function showOnBoard(placement) {
    const color = editor.bottom === "w" ? COLOR.white : COLOR.black
    await turnBoard(color)
    await board.setPosition(placement, false)
    drawUncertain()
    els.orientationLabel.textContent = `아래쪽: ${editor.bottom === "w" ? "백" : "흑"} — 이미지와 방향이 다르면 "판 뒤집기"`
}

function setUncertain(squares) {
    editor.uncertain = new Set(squares)
    drawUncertain()
}

function drawUncertain() {
    board.removeMarkers(UNCERTAIN)
    board.removeMarkers(UNCERTAIN_FRAME)
    if (mode !== "edit") return
    for (const sq of editor.uncertain) {
        board.addMarker(UNCERTAIN, sq)
        board.addMarker(UNCERTAIN_FRAME, sq)
    }
}

// 팔레트: 1줄 백 기물 + 지우개, 2줄 흑 기물 + 색 바꾸기
const PIECE_NAMES = {k: "킹", q: "퀸", r: "룩", b: "비숍", n: "나이트", p: "폰"}
const TOOLS = [..."kqrbnp"].map(t => "w" + t).concat("erase", [..."kqrbnp"].map(t => "b" + t), "toggle")

function buildPalette() {
    const sprite = "vendor/cm-chessboard/assets/pieces/standard.svg"
    els.palette.replaceChildren(...TOOLS.map(tool => {
        const b = document.createElement("button")
        b.type = "button"
        b.setAttribute("role", "radio")
        b.dataset.tool = tool
        if (tool === "erase") {
            b.textContent = "지우개"
            b.title = "칸 비우기"
        } else if (tool === "toggle") {
            b.textContent = "색 바꾸기"
            b.title = "누른 칸 기물의 흑백을 바꿈"
        } else {
            b.title = (tool[0] === "w" ? "백 " : "흑 ") + PIECE_NAMES[tool[1]]
            b.setAttribute("aria-label", b.title)
            b.innerHTML = `<svg viewBox="0 0 40 40" aria-hidden="true"><use href="${sprite}#${tool}"></use></svg>`
        }
        b.addEventListener("click", () => selectTool(tool))
        return b
    }))
    selectTool(editor.tool)
}

function selectTool(tool) {
    editor.tool = tool
    els.palette.querySelectorAll("button").forEach(b => b.setAttribute("aria-checked", String(b.dataset.tool === tool)))
}

function onSquareSelect(e) {
    if (mode !== "edit") return
    const square = e.event.target.closest?.("[data-square]")?.getAttribute("data-square") || e.square
    if (!square) return
    e.event.preventDefault()
    const cur = board.getPiece(square)
    let next
    if (editor.tool === "erase") next = undefined
    else if (editor.tool === "toggle") next = cur ? (cur[0] === "w" ? "b" : "w") + cur[1] : undefined
    else next = cur === editor.tool ? undefined : editor.tool   // 같은 기물을 다시 누르면 지움
    // 사용자가 손댄 칸은 확인한 것으로 보고 강조를 뗀다 (바뀌지 않았어도)
    if (editor.uncertain.delete(square)) drawUncertain()
    if (next !== cur) {
        board.setPiece(square, next)
        editor.edited = true
        writePlacement(board.getPosition())
    }
    afterPositionChange()
}

function writePlacement(placement) {
    const f = splitFen(els.fen.value)
    f.placement = placement
    els.fen.value = [f.placement, f.turn, f.castling, f.ep, f.halfmove, f.fullmove].join(" ")
}

els.flipBoard.addEventListener("click", async () => {
    // 인식된 방향이 틀렸을 때: 배치를 180° 돌리고 아래쪽 색을 바꾼다 → 화면의 그림은 그대로, 좌표만 바뀜
    editor.bottom = editor.bottom === "w" ? "b" : "w"
    editor.uncertain = new Set([...editor.uncertain].map(rotateSquare))
    const placement = rotatePlacement(board.getPosition())
    writePlacement(placement)
    els.ep.value = ""            // 앙파상 칸은 방향이 바뀌면 의미가 없어짐
    if (editor.turnFromImage) {  // ● 표시는 "백이 아래인 판"에서 읽은 것 → 방향을 바꾸면 뜻이 불확실 → 다시 고르게
        editor.turnFromImage = null
        editor.turnChosen = false
        document.querySelectorAll("input[name=turn]").forEach(r => r.checked = false)
    }
    fenFromControls()
    await showOnBoard(placement)
    afterPositionChange()
})

els.clearBoard.addEventListener("click", async () => {
    editor.edited = true
    editor.uncertain.clear()
    writePlacement(EMPTY_PLACEMENT)
    await showOnBoard(EMPTY_PLACEMENT)
    afterPositionChange()
})

els.resetRecog.addEventListener("click", () => {
    if (recog) selectBoard(recog.selected)
})

function rotateSquare(sq) {
    return "abcdefgh"[7 - "abcdefgh".indexOf(sq[0])] + (9 - Number(sq[1]))
}

function expandPlacement(placement) {   // → 64칸 배열 (a8, b8, … h1), 빈 칸은 ""
    return placement.split("/").flatMap(row => [...row].flatMap(ch => /\d/.test(ch) ? Array(Number(ch)).fill("") : [ch]))
}

function compressPlacement(cells) {
    const rows = []
    for (let r = 0; r < 8; r++) {
        let row = "", empty = 0
        for (const ch of cells.slice(r * 8, r * 8 + 8)) {
            if (!ch) { empty++; continue }
            row += (empty || "") + ch
            empty = 0
        }
        rows.push(row + (empty || ""))
    }
    return rows.join("/")
}

function rotatePlacement(placement) {
    return compressPlacement(expandPlacement(placement).reverse())
}

// 캐슬링: 킹·룩이 처음 자리에 없으면 그 체크박스는 고를 수 없게 (FEN 오류 예방)
const CASTLE_NEEDS = {K: ["e1", "K", "h1", "R"], Q: ["e1", "K", "a1", "R"], k: ["e8", "k", "h8", "r"], q: ["e8", "k", "a8", "r"]}

function pieceAt(cells, sq) {
    return cells[(8 - Number(sq[1])) * 8 + "abcdefgh".indexOf(sq[0])]
}

function updateCastlingAvailability() {
    const cells = expandPlacement(splitFen(els.fen.value).placement)
    let changed = false
    document.querySelectorAll("input[name=castle]").forEach(c => {
        const [ks, k, rs, r] = CASTLE_NEEDS[c.value]
        const possible = cells.length === 64 && pieceAt(cells, ks) === k && pieceAt(cells, rs) === r
        c.disabled = mode !== "edit" || !possible
        c.parentElement.title = possible ? "" : "킹·룩이 처음 자리에 있어야 고를 수 있습니다"
        if (!possible && c.checked) {
            c.checked = false
            changed = true
        }
    })
    if (changed) fenFromControls()
}

function afterPositionChange() {
    updateCastlingAvailability()
    renderChecks()
}

// 화면에 보여 줄 확인 사항: {level: "error" | "warn" | "uncertain", text}. error가 있으면 풀이를 시작하지 않는다.
function positionProblems(fen) {
    const out = []
    if (editor.uncertain.size) {
        const list = [...editor.uncertain].sort().join(", ")
        out.push({level: "uncertain", text: `주황 칸 ${editor.uncertain.size}개는 인식이 애매합니다 — 확인하세요 (${list})`})
    }
    if (!editor.turnChosen) out.push({level: "error", text: "차례(백/흑)를 고르세요 — 이미지에서 차례 표시를 읽지 못했습니다"})
    if (editor.turnFromImage === "b") out.push({level: "auto", text: "차례: 이미지의 흑 차례 표시(●)를 읽어 흑으로 골라 두었습니다 — 맞는지 확인하세요"})
    if (editor.turnFromImage === "w") out.push({level: "auto", text: "차례: 이미지에 흑 차례 표시(●)가 없어 백으로 골라 두었습니다 — 맞는지 확인하세요"})
    const f = splitFen(fen)
    const cells = expandPlacement(f.placement)
    if (cells.length !== 64) {
        out.push({level: "error", text: "배치가 8×8이 아닙니다 (FEN 첫 필드 확인)"})
        return out
    }
    // 인식 서버 경고(킹 개수 등)는 사용자가 배치를 바꾸기 전까지 그대로 보여 주고, 바꾼 뒤에는 현재 배치로 다시 검사
    // 인식 서버 안내(작은 책 판 등)는 풀이를 막지 않음 — 배치를 고친 뒤에도 원본 비교를 권하므로 계속 보임
    if (recog) (recog.boards[recog.selected].notices || []).forEach(n => out.push({level: "warn", text: "인식 안내: " + n}))
    const serverWarnings = recog && !editor.edited ? recog.boards[recog.selected].warnings : []
    serverWarnings.forEach(w => out.push({level: "error", text: "인식 결과: " + w}))
    if (!serverWarnings.length) {
        for (const [k, name] of [["K", "백 킹"], ["k", "흑 킹"]]) {
            const n = cells.filter(c => c === k).length
            if (n !== 1) out.push({level: "error", text: `${name}이 ${n}개입니다 (1개여야 함)`})
        }
        if ([...cells.slice(0, 8), ...cells.slice(56)].some(c => c === "P" || c === "p")) {
            out.push({level: "error", text: "1·8랭크에 폰이 있습니다"})
        }
    }
    if (out.some(p => p.level === "error")) return out
    if (f.ep !== "-") {
        const epProblem = enPassantProblem(cells, f.turn, f.ep)
        if (epProblem) out.push({level: "error", text: epProblem})
    }
    let g
    try {
        g = new Chess(fen)
    } catch (err) {
        out.push({level: "error", text: "FEN이 올바르지 않습니다: " + err.message})
        return out
    }
    const other = f.turn === "w" ? "b" : "w"
    try {
        if (new Chess(`${f.placement} ${other} - - 0 1`).isCheck()) {
            out.push({level: "error", text: `차례가 아닌 쪽(${other === "w" ? "백" : "흑"})이 체크 상태입니다 — 차례를 확인하세요`})
        }
    } catch { /* 위에서 이미 검사함 */ }
    if (g.moves().length === 0) {
        out.push({level: "error", text: "이 포지션에서 둘 수 있는 수가 없습니다 (메이트 또는 스테일메이트)"})
    }
    return out
}

function enPassantProblem(cells, turn, ep) {
    if (!/^[a-h][36]$/.test(ep)) return "앙파상 칸은 3랭크 또는 6랭크 칸이어야 합니다 (예: e6)"
    const rank = turn === "w" ? "6" : "3"
    if (ep[1] !== rank) return `${turn === "w" ? "백" : "흑"} 차례면 앙파상 칸은 ${rank}랭크입니다`
    const pawnSq = ep[0] + (turn === "w" ? "5" : "4")
    const fromSq = ep[0] + (turn === "w" ? "7" : "2")
    if (pieceAt(cells, ep) || pieceAt(cells, fromSq) || pieceAt(cells, pawnSq) !== (turn === "w" ? "p" : "P")) {
        return `앙파상 칸 ${ep}: 방금 두 칸 전진한 폰이 ${pawnSq}에 있어야 합니다`
    }
    return null
}

function renderChecks() {
    if (mode !== "edit") return
    els.turnAuto.hidden = !editor.turnFromImage
    const problems = positionProblems(els.fen.value)
    els.checks.hidden = problems.length === 0
    els.checks.replaceChildren(...problems.map(p => {
        const li = document.createElement("li")
        li.className = p.level
        li.textContent = p.text
        return li
    }))
}

// ---------- 이미지 인식 ----------
els.imageFile.addEventListener("change", () => {
    const file = els.imageFile.files[0]
    if (file) recognizeFile(file)
    els.imageFile.value = ""   // 같은 파일을 다시 골라도 change가 오도록
})

document.addEventListener("paste", (e) => {
    const item = [...(e.clipboardData?.items || [])].find(i => i.kind === "file" && i.type.startsWith("image/"))
    if (!item) return          // 글자 붙여넣기(FEN 등)는 그대로 둠
    e.preventDefault()
    recognizeFile(item.getAsFile())
})

for (const type of ["dragenter", "dragover"]) {
    els.dropZone.addEventListener(type, (e) => {
        e.preventDefault()
        els.dropZone.classList.add("over")
    })
}
els.dropZone.addEventListener("dragleave", () => els.dropZone.classList.remove("over"))
els.dropZone.addEventListener("drop", (e) => {
    e.preventDefault()
    els.dropZone.classList.remove("over")
    const file = [...(e.dataTransfer?.files || [])][0]
    if (file) recognizeFile(file)
})

function setRecogStatus(text, kind = "") {
    els.recogStatus.hidden = !text
    els.recogStatus.textContent = text || ""
    els.recogStatus.className = "recog-status " + kind
}

const RECOG_ERROR_TEXT = {
    BOARD_NOT_FOUND: "이미지에서 체스판을 찾지 못했습니다. 판 전체가 보이게 다시 캡쳐해 보세요.",
    INVALID_IMAGE: "이미지 파일을 읽을 수 없습니다.",
    IMAGE_TOO_LARGE: "이미지가 너무 큽니다 (10MB · 4096×4096 픽셀까지).",
    RECOGNIZER_UNAVAILABLE: "인식 서버에 연결할 수 없습니다. 잠시 후 다시 시도하거나 FEN을 직접 입력하세요.",
    RECOGNIZER_ERROR: "인식 서버에서 오류가 났습니다. FEN을 직접 입력할 수 있습니다.",
}

async function recognizeFile(file) {
    if (!/^image\/(png|jpeg|webp)$/.test(file.type)) {
        setRecogStatus("PNG·JPEG·WebP 이미지만 올릴 수 있습니다.", "error")
        return
    }
    if (file.size > MAX_IMAGE_BYTES) {
        setRecogStatus(RECOG_ERROR_TEXT.IMAGE_TOO_LARGE, "error")
        return
    }
    if (mode !== "edit") await backToEdit()
    const seq = ++recogSeq
    setRecogStatus("인식 중… (판이 여러 개인 페이지는 몇 초 걸립니다)", "busy")
    const form = new FormData()
    form.append("image", file, file.name || "pasted.png")
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), RECOGNIZE_TIMEOUT_MS)
    let res, data, img
    try {
        [res, img] = await Promise.all([
            fetch(RECOGNIZE_URL, {method: "POST", body: form, signal: controller.signal}),
            loadImage(file),
        ])
        data = await res.json().catch(() => null)
    } catch (err) {
        if (seq !== recogSeq) return
        setRecogStatus(err.name === "AbortError" ? "인식이 너무 오래 걸립니다." : "서버에 연결할 수 없습니다.", "error")
        return
    } finally {
        clearTimeout(timer)
    }
    if (seq !== recogSeq) return   // 그 사이 다른 이미지를 올림
    if (!res.ok || !data?.boards?.length) {
        const code = data?.error || "HTTP_" + res.status
        setRecogStatus(`${RECOG_ERROR_TEXT[code] || data?.message || "인식하지 못했습니다."} (${code})`, "error")
        return
    }
    // 서버가 본 이미지 크기와 브라우저가 그린 크기가 다를 때(EXIF 회전 등) 잘라 보이기 좌표를 맞춤
    const scale = data.image?.width ? img.naturalWidth / data.image.width : 1
    recog = {img, scale, boards: data.boards, selected: 0}
    renderBoardList()
    await selectBoard(0)
}

function loadImage(file) {
    return new Promise((resolve, reject) => {
        const url = URL.createObjectURL(file)
        const img = new Image()
        img.onload = () => resolve(img)          // URL은 잘라 그리기에 계속 쓰므로 바로 해제하지 않음
        img.onerror = () => reject(new Error("이미지를 읽을 수 없습니다"))
        img.src = url
    })
}

function drawCrop(canvas, b) {
    const ctx = canvas.getContext("2d")
    const k = recog.scale
    ctx.fillStyle = "#fff"
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(recog.img, b.board.x * k, b.board.y * k, b.board.size * k, b.board.size * k,
        0, 0, canvas.width, canvas.height)
}

function renderBoardList() {
    const n = recog.boards.length
    els.boardPicker.hidden = n < 2      // 판이 하나면 목록 없이 바로
    els.boardPickerLabel.textContent = `판 ${n}개를 찾았습니다. 풀 판을 고르세요 (다른 판을 고르면 수정한 내용은 사라집니다).`
    els.boardList.replaceChildren(...recog.boards.map((b, i) => {
        const btn = document.createElement("button")
        btn.type = "button"
        btn.dataset.index = String(i)
        const c = document.createElement("canvas")
        c.width = c.height = 144
        drawCrop(c, b)
        const label = document.createElement("span")
        label.textContent = `판 ${i + 1}` + (b.turn === "b" ? " ●흑" : b.turn === "w" ? " 백" : "") + (b.uncertain.length || b.warnings.length || b.notices?.length ? " ⚠" : "")
        btn.append(c, label)
        btn.addEventListener("click", () => selectBoard(i))
        return btn
    }))
}

async function selectBoard(i) {
    recog.selected = i
    const b = recog.boards[i]
    els.boardList.querySelectorAll("button").forEach(btn => btn.setAttribute("aria-pressed", String(Number(btn.dataset.index) === i)))
    els.cropBox.hidden = false
    drawCrop(els.cropView, b)
    els.resetRecog.hidden = false
    // 배치는 인식 결과로. 차례는 책 판 옆 ●를 읽었으면 흑, ●가 확실히 없으면 백으로 미리 고르고 "이미지에서 읽음"을 보여 주며,
    // 애매하거나(null) 화면 캡쳐면 사용자가 꼭 고르게 비워 둔다. 캐슬링·앙파상은 없음으로 시작
    const fromImage = b.turn === "b" || b.turn === "w" ? b.turn : null
    editor.bottom = b.flipped ? "b" : "w"
    editor.edited = false
    editor.turnChosen = fromImage !== null
    editor.turnFromImage = fromImage
    els.fen.value = `${b.placement} ${fromImage || "w"} - - 0 1`
    controlsFromFen()
    if (!fromImage) document.querySelectorAll("input[name=turn]").forEach(r => r.checked = false)
    setUncertain(b.uncertain)
    await showOnBoard(b.placement)
    afterPositionChange()
    const n = recog.boards.length
    const where = n > 1 ? `판 ${n}개 중 ${i + 1}번째를 불러왔습니다. ` : "판을 불러왔습니다. "
    const unsure = b.uncertain.length ? `주황 칸 ${b.uncertain.length}개를 확인하고, ` : ""
    setRecogStatus(where + `원본과 비교해 ${unsure}틀린 기물을 고친 뒤 ` +
        (fromImage === "b" ? "차례를 확인하세요 (이미지의 ● 표시로 흑 차례를 골라 두었습니다)."
            : fromImage === "w" ? "차례를 확인하세요 (이미지에 ● 표시가 없어 백 차례로 골라 두었습니다)." : "차례를 고르세요."))
}

// ---------- 테마 연습 (Lichess 퍼즐) ----------
let practiceSeq = 0
const recentIds = []

els.practiceNew.addEventListener("click", () => newPracticePuzzle())
els.practiceRetry.addEventListener("click", () => {
    if (puzzle?.lichess) startPuzzle()
})
els.practiceReveal.addEventListener("click", () => revealSolution())
els.practiceExit.addEventListener("click", () => backToEdit())
// 메이트 연습일 때만 "몇 수 메이트" 선택을 보임
const syncPracticeMateIn = () => els.practiceMateInBox.hidden = els.practiceTheme.value !== "MATE"
els.practiceTheme.addEventListener("change", syncPracticeMateIn)
syncPracticeMateIn()

function setPracticeStatus(text, kind = "") {
    els.practiceStatus.hidden = !text
    els.practiceStatus.textContent = text || ""
    els.practiceStatus.className = "recog-status " + kind
}

const uciMove = (u) => ({from: u.slice(0, 2), to: u.slice(2, 4), promotion: u[4]})

async function newPracticePuzzle() {
    const seq = ++practiceSeq
    const q = new URLSearchParams({theme: els.practiceTheme.value})
    const [min, max] = els.practiceLevel.value.split("-")
    if (min) q.set("minRating", min)
    if (max) q.set("maxRating", max)
    if (els.practiceTheme.value === "MATE" && els.practiceMateIn.value) q.set("mateIn", els.practiceMateIn.value)
    if (recentIds.length) q.set("exclude", recentIds.join(","))
    setPracticeStatus("퍼즐을 가져오는 중…", "busy")
    let res, data
    try {
        res = await fetch(PUZZLES_URL + "?" + q, {signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS)})
        data = await res.json().catch(() => null)
    } catch (err) {
        if (seq === practiceSeq) setPracticeStatus("서버에 연결할 수 없습니다.", "error")
        return
    }
    if (seq !== practiceSeq) return   // 그 사이 다시 누름
    if (!res.ok || !data?.fen) {
        setPracticeStatus(`퍼즐을 가져오지 못했습니다: ${data?.message || res.statusText} (${data?.error || "HTTP_" + res.status})`, "error")
        return
    }
    // 첫 채점 요청의 포지션 = Lichess FEN에 상대 첫 수를 둔 판 (chess.js로 둠)
    let start
    try {
        const g = new Chess(data.fen)
        g.move(uciMove(data.opponentFirstMove))
        start = g.fen()
    } catch {
        setPracticeStatus(`퍼즐 ${data.id}: 상대 첫 수 ${data.opponentFirstMove}를 둘 수 없습니다.`, "error")
        return
    }
    recentIds.push(data.id)
    if (recentIds.length > RECENT_LIMIT) recentIds.shift()
    setPracticeStatus(null)
    showSetupError(null)
    puzzle = {fen: start, goal: data.goal, mateIn: data.mateIn, theme: data.theme, lichess: data}
    renderPracticeDetails()
    await startPuzzle()
}

function renderPracticeDetails() {
    const p = puzzle.lichess
    const rows = [
        ["퍼즐", `Lichess ${p.id} · 레이팅 ${p.rating}`],
        // 메이트 연습(kind MATE)은 채점 theme 없음
        p.kind === "MATE" ? ["연습", `메이트 · ${p.mateIn}수`] : ["연습 전술", THEME_TEXT[p.theme]],
        ["목표", p.goal === "MATE" ? `메이트 (${p.mateIn}수 이내)` : GOAL_TEXT[p.goal]],
    ]
    els.practiceDetails.replaceChildren(...rows.flatMap(([k, v]) => {
        const dt = document.createElement("dt")
        dt.textContent = k
        const dd = document.createElement("dd")
        dd.textContent = v
        return [dt, dd]
    }))
}

// Lichess 정답 수순을 SAN으로: "24… Nf3+ 25. Kh1 Nxd2" (상대 첫 수 뒤 포지션부터)
function solutionText(fen, moves) {
    const g = new Chess(fen)
    const out = []
    for (const u of moves) {
        const n = g.moveNumber(), white = g.turn() === "w"
        let m
        try {
            m = g.move(uciMove(u))
        } catch {
            out.push(u)
            break
        }
        out.push(white ? `${n}. ${m.san}` : out.length === 0 ? `${n}… ${m.san}` : m.san)
    }
    return out.join(" ")
}

function showPracticeSolution() {
    const p = puzzle.lichess
    els.practiceSolutionMoves.textContent = solutionText(puzzle.fen, p.solution)
    els.practicePuzzleLink.href = p.puzzleUrl
    els.practiceGameLink.href = p.gameUrl
    els.practiceSolution.hidden = false
    els.practiceReveal.disabled = true
}

function revealSolution() {
    if (!puzzle?.lichess) return
    requestSeq++                 // 채점 중이던 응답은 무시
    board.disableMoveInput()
    if (history.length && history[history.length - 1].verdict === null) {   // 채점 중이던 수는 되돌림
        game.undo()
        history.pop()
        renderMoveList()
        board.setPosition(game.fen(), true)
    }
    showPracticeSolution()
    setStatus(`정답 수순을 표시했습니다. "다시 풀기"로 직접 둬 보거나 "새 퍼즐"로 넘어가세요.`)
}

// ---------- 대국 분석 (review.js) ----------
const review = initReview({
    board, Chess, COLOR, MARKER_TYPE, setStatus, turnBoard,
    // 복기 기록의 저장 (대시보드가 "내 기록" 문서 하나를 관리)
    recaps: {
        get ready() { return dashboard.ready },
        get: (key) => dashboard.recaps.get(key),
        put: (key, rec) => dashboard.recaps.put(key, rec),
        card: (item, passed) => dashboard.recaps.card(item, passed),
        focus: () => dashboard.recaps.focus(),
        setFocus: (f) => dashboard.recaps.setFocus(f),
        finished: () => dashboard.recaps.finished(),
    },
    // 분석 화면으로: 풀이·연습 중이었으면 먼저 정리(편집 상태로)한 뒤 판을 보기 전용으로 넘긴다
    async enter() {
        if (mode !== "review") {
            await backToEdit()
            board.removeMarkers()
            setMode("review")
        }
    },
    exit: () => backToEdit(),
    // 실수한 수 직전 포지션을 풀이 모드로 (목표는 엔진 추정). 돌아올 때는 review.resume()
    // convertMoves를 주면 마무리 연습: 그 수만큼 Stockfish를 상대로 우세를 지키는지 채점 (goal CONVERT)
    // singleMove·orientation·prompt: 상대의 위협 찾기 (상대 수 한 개만 채점, 판은 내 쪽에서)
    solve(fen, {convertMoves = null, singleMove = false, orientation = null, prompt = null} = {}) {
        const extra = {fromReview: true, singleMove, orientation, prompt}
        puzzle = convertMoves
            ? {fen, goal: "CONVERT", mateIn: null, theme: null, movesLeft: convertMoves, ...extra}
            : {fen, goal: null, mateIn: null, theme: null, ...extra}
        showSetupError(null)
        return startPuzzle()
    },
    retrySolve() {
        if (puzzle?.fromReview) return startPuzzle()
    },
    // 맞혀 보기 훈련 하나가 끝남 (대시보드 "오늘 10분"에서 한 개로 셈). passed: 내 수를 맞혔는지, null = 풀지 않고 답을 봄
    drillFinished: (passed) => dashboard.puzzleFinished(passed),
    // 충고의 "연습하기": 테마 연습으로 넘어감
    practice(kind) {
        els.practiceTheme.value = kind
        syncPracticeMateIn()
        return newPracticePuzzle()
    },
})

// ---------- 대시보드 "내 기록" (dashboard.js) ----------
const dashboard = initDashboard({
    review,
    practice(kind) {
        els.practiceTheme.value = kind
        syncPracticeMateIn()
        return newPracticePuzzle()
    },
})

// 초기 상태: 편집 모드, 기본 FEN
buildPalette()
controlsFromFen()
setMode("edit")
showOnBoard(splitFen(els.fen.value).placement || EMPTY_PLACEMENT).then(afterPositionChange)
