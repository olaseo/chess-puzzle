// 대시보드 "내 기록": 최근 대국 여러 판의 점수·감점 내역·마무리, 전략 커리큘럼, "오늘 10분".
// 숫자는 서버(POST /api/review/summary의 dashboard)가 계산하고, 여기서는 그리기 + 오늘 할 일 진행 + 기록 저장(GET/PUT /api/profile)을 한다.
// 기록 문서: {v, platform, username, max, snapshot: {at, summary, games}, lessons: {단계: [읽은 카드 id]}, log: {날짜: {lesson, positions, drill, book}}, solved: [푼 포지션], book: 복습장(book.js),
//   recaps: {대국: 복기 기록(recap.js)}, focus: 지금 고칠 것 하나 {text, cause, label, game, at}}
import {STEPS, LESSONS_PER_STEP, stepOf} from "./curriculum.js"
import {INTERVALS, addDays, dueKeys, emptyBook, record, remove} from "./book.js"
import {CAUSES} from "./recap.js"

const PROFILE_URL = "api/profile"
const BOARD_SETTLE_MS = 80             // 판 화면이 다시 보인 뒤 체스판이 크기를 재고 그릴 때까지
const WEEK_GOAL = 4                    // 주 4일이 목표 (매일 연속 기록은 끊기면 의욕이 꺾임 — docs/DECISIONS.md)
const POSITIONS_PER_DAY = 3            // 오늘 다시 풀 내 실수 포지션
const POSITIONS_WITH_BOOK = 1          // 복습할 것이 있는 날의 새 실수 포지션 ("오늘 10분"이 길어지지 않게)
const BOOK_PER_DAY = 5                 // 오늘 할 일에 넣는 복습 수 (밀린 나머지는 복습장 카드에서)
const PUZZLES_PER_DAY = 5              // 오늘 풀 테마 퍼즐
const MINUTES = {lesson: 2, book: 4, positions: 4, drill: 4}
const OUTCOME_TEXT = {W: "승", D: "무", L: "패"}
const FLOW_TEXT = {FLOW_THROWN: "이기던 판을 놓침", FLOW_COMEBACK: "불리한 판을 뒤집음", FLOW_DOMINATED: "줄곧 주도",
    FLOW_OUTPLAYED: "줄곧 밀린 판", FLOW_SWINGS: "주도권이 여러 번 넘어감", FLOW_EVEN: "팽팽한 판"}
// "이것부터" 카드의 한 줄 안내 (감점 원인 → 무엇을 바꿀지)
const FIX_TEXT = {
    HANGING: "옮길 칸을 상대가 잡을 수 있는지, 떠나면 보호를 잃는 기물이 없는지 확인하세요.",
    ALLOWED_TACTIC: "수를 두기 전에 상대의 체크·잡는 수·위협을 먼저 찾아보세요.",
    ALLOWED_MATE: "내 킹 주변에 체크가 이어지는지, 킹이 달아날 칸이 있는지 먼저 보세요.",
    EXCHANGE: "한 칸에서 잡고 잡히는 순서를 끝까지 세어 보세요.",
    MISSED_MATE: "상대 킹이 몰려 있으면 체크가 되는 수를 모두 끝까지 읽어 보세요.",
    MISSED_TACTIC: "내 차례마다 체크·잡는 수·위협 순서로 후보 수를 살펴보세요.",
    MISSED_MATERIAL: "내 차례마다 체크·잡는 수·위협 순서로 후보 수를 살펴보세요.",
    WINNING: "이길 때는 가장 단순하고 안전한 수를 고르세요. 마무리 연습으로 직접 둬 볼 수 있습니다.",
    POSITION: "전술이 아닌 수에서 조금씩 잃습니다. 해당 수에서 엔진의 더 나은 수와 비교해 보세요.",
    STALEMATE: "상대에게 둘 수가 남는지 확인하세요.",
}
const PRACTICE_TEXT = {FORK: "포크", PIN: "핀", SKEWER: "스큐어", DISCOVERED_ATTACK: "디스커버드 어택", HANGING_PIECE: "공짜 기물", MATE: "메이트"}

const $ = (id) => document.getElementById(id)
const el = (tag, props = {}, ...children) => {
    const e = Object.assign(document.createElement(tag), props)
    e.append(...children.filter(c => c !== null && c !== undefined))
    return e
}
const svg = (tag, attrs = {}) => {
    const e = document.createElementNS("http://www.w3.org/2000/svg", tag)
    for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v)
    return e
}
const fmt = (n) => Number(n).toFixed(1)
const dateKey = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`

export function initDashboard(ctx) {
    const {review} = ctx
    const els = {
        navMain: $("navMain"), navDash: $("navDash"), dash: $("dash"), body: $("dashBody"), empty: $("dashEmpty"),
        form: $("dashForm"), platform: $("dashPlatform"), user: $("dashUser"), max: $("dashMax"), refresh: $("dashRefresh"),
        status: $("dashStatus"), sub: $("dashSub"), recap: $("dashRecap"),
        taskBar: $("taskBar"), taskText: $("taskText"), taskNext: $("taskNext"), taskBack: $("taskBack"),
        lesson: $("lessonDialog"), lessonStep: $("lessonStep"), lessonTitle: $("lessonTitle"), lessonBody: $("lessonBody"),
        lessonAsk: $("lessonAsk"), lessonDone: $("lessonDone"), lessonClose: $("lessonClose"),
    }
    let profile = {v: 1, lessons: {}, log: {}, solved: [], recaps: {}, book: emptyBook()}
    let loaded = false     // 저장된 기록을 읽었는가 — 못 읽었으면 저장하지 않는다 (빈 기록으로 덮어쓰지 않게)
    let saving = Promise.resolve()
    let active = null      // 진행 중인 오늘 할 일: {id, kind: "solve"|"convert"|"practice", refs, index, need, got, practice, title, waiting}
    let busy = false
    let running = Promise.resolve()   // 진행 중인 포지션 열기 (runItem)

    // ---------- 기록 저장 ----------
    async function loadProfile() {
        try {
            const res = await fetch(PROFILE_URL)
            if (!res.ok) return
            const doc = await res.json()
            loaded = true
            profile = {v: 1, lessons: {}, log: {}, solved: [], recaps: {}, ...doc, book: {...emptyBook(), ...doc.book}}
            if (!doc.book) seedBook()
        } catch {
            // 서버에 닿지 않으면 빈 기록으로 (화면은 그대로 쓸 수 있음)
        }
    }

    // 복습장이 생기기 전에 푼 실수: 맞혔는지 기록이 없으므로 오늘 복습할 것으로 넣는다 (최근 대국에 남아 있는 것만)
    function seedBook() {
        const snap = profile.snapshot
        if (!snap) return
        for (const r of Object.values(snap.summary.dashboard.positions).flat()) {
            if (!profile.solved.includes(refKey(r)) || profile.book.cards[refKey(r)]) continue
            record(profile.book, bookItem(r), false, dateKey())
            Object.assign(profile.book.cards[refKey(r)], {due: dateKey(), seen: 0})   // 결과를 모르므로 횟수는 0부터
        }
    }

    // 성공하면 true. 저장이 겹치면 차례로 보낸다 (늦게 도착한 옛 기록이 새 기록을 덮지 않게)
    function saveProfile() {
        return saving = saving.then(putProfile)
    }

    async function putProfile() {
        if (!loaded) {
            setStatus("저장된 기록을 읽지 못해 저장하지 않았습니다. 서버를 확인하고 페이지를 새로 여세요.", "error")
            return false
        }
        try {
            const res = await fetch(PROFILE_URL, {method: "PUT", headers: {"Content-Type": "application/json"}, body: JSON.stringify(profile)})
            if (!res.ok) setStatus("기록을 저장하지 못했습니다 (서버 응답 " + res.status + ").", "error")
            return res.ok
        } catch {
            setStatus("기록을 저장하지 못했습니다 (서버에 연결할 수 없음).", "error")
            return false
        }
    }

    function setStatus(text, kind = "") {
        els.status.hidden = !text
        els.status.textContent = text || ""
        els.status.className = "recog-status " + kind
    }

    // ---------- 화면 전환 ----------
    // 판 화면으로 돌아올 때는 체스판이 크기를 다시 재고 그린다(ResizeObserver → 잠깐 뒤 redraw).
    // 그 전에 포지션을 바꾸면 그리기가 겹치므로, 판이 자리를 잡을 때까지 기다렸다가 끝난다.
    async function showView(dash) {
        const wasDash = document.body.classList.contains("dash-view")
        document.body.classList.toggle("dash-view", dash)
        els.dash.hidden = !dash
        els.navDash.setAttribute("aria-pressed", String(dash))
        els.navMain.setAttribute("aria-pressed", String(!dash))
        if (wasDash && !dash) await new Promise(r => requestAnimationFrame(() => setTimeout(r, BOARD_SETTLE_MS)))
    }

    els.navMain.addEventListener("click", () => showView(false))
    els.navDash.addEventListener("click", () => openDash())

    async function openDash() {
        await ready
        if (active) await endTask()
        showView(true)
        render()
    }

    // ---------- 갱신 (대국 불러오기 + 분석 + 요약) ----------
    els.form.addEventListener("submit", async (e) => {
        e.preventDefault()
        if (busy) return
        const user = els.user.value.trim()
        if (!user) {
            setStatus("아이디를 입력하세요.", "error")
            return
        }
        busy = true
        els.refresh.disabled = true
        const out = await review.batch({platform: els.platform.value, user, max: Number(els.max.value), quick: true,
            lessonsDone: lessonsDone(), onStatus: setStatus})
        busy = false
        els.refresh.disabled = false
        if (!out) return
        profile.platform = out.platform
        profile.username = out.user
        profile.max = Number(els.max.value)
        profile.snapshot = {
            at: new Date().toISOString(), summary: out.summary,
            games: out.games.map(g => ({white: g.white, black: g.black, whiteRating: g.whiteRating, blackRating: g.blackRating,
                result: g.result, url: g.url, playedAt: g.playedAt, userColor: g.userColor, speed: g.speed, pgn: g.pgn})),
        }
        await saveProfile()
        setStatus(out.failed ? `${out.games.length}판을 묶었습니다 (${out.failed}판은 분석하지 못함).` : null)
        render()
    })

    const lessonsDone = () => Object.fromEntries(STEPS.map(s => [String(s.step), (profile.lessons[s.step] || []).length]))
    const studyStep = () => (STEPS.find(s => (profile.lessons[s.step] || []).length < LESSONS_PER_STEP) || STEPS[STEPS.length - 1]).step

    // ---------- 그리기 ----------
    function render() {
        const snap = profile.snapshot
        if (profile.username && !els.user.value) els.user.value = profile.username
        if (profile.platform) els.platform.value = profile.platform
        if (profile.max) els.max.value = String(profile.max)
        renderRecap()
        els.empty.hidden = !!snap
        els.body.hidden = !snap
        if (!snap) {
            els.sub.textContent = "아이디를 넣고 최근 대국을 분석하면 기록이 만들어집니다."
            return
        }
        const s = snap.summary, d = s.dashboard
        els.sub.textContent = `${profile.username} · ${review.siteName(profile.platform)} · 최근 ${s.games}판(${s.moves}수) 기준 · ${snap.at.slice(0, 10)} 갱신 · 빠른 분석`
        els.body.replaceChildren(
            el("div", {className: "dash-row"}, scoreCard(s, d), deductionCard(s, d)),
            curriculumCard(d),
            el("div", {className: "dash-row"}, fixCards(d), todayCard(s, d)),
            bookCard(),
            el("div", {className: "dash-row"}, phaseCard(d), conversionCard(d), averageCard(s)),
            gamesCard(snap, d),
            el("p", {className: "hint", textContent: `점수 = 100 − (수마다 잃은 기대 승률 평균 × 10). 감점은 수마다 원인 하나로만 세어 합계가 점수와 맞습니다. 여러 판은 빠른 분석이라 한 판을 따로 볼 때와 판정이 조금 다를 수 있습니다.`}),
        )
    }

    const card = (cls, ...children) => el("section", {className: "panel dash-card " + cls}, ...children)
    const h = (text, sub) => el("h3", {}, text, sub ? el("span", {className: "hint", textContent: " " + sub}) : null)

    function scoreCard(s, d) {
        const games = [...d.games].reverse()   // 오래된 판 → 최근 판
        // 판이 적어도 막대가 커지지 않게 최소 MIN_SLOTS칸 너비로 그림 (viewBox가 좁으면 카드가 세로로 늘어남)
        const W = 14, GAP = 4, H = 64, MIN_SLOTS = 20, width = Math.max(MIN_SLOTS, games.length) * (W + GAP) - GAP
        const chart = svg("svg", {viewBox: `0 0 ${width} ${H}`, role: "img", class: "dash-spark",
            "aria-label": `최근 ${games.length}판의 판별 점수. 같은 숫자는 아래 최근 대국 표에 있습니다.`})
        games.forEach((g, i) => chart.append(svg("rect", {x: i * (W + GAP), y: H - H * g.score / 100, width: W, height: Math.max(2, H * g.score / 100), rx: 2,
            class: i >= games.length - 5 ? "recent" : ""})))
        const avgY = H - H * d.score / 100
        chart.append(svg("line", {x1: 0, x2: Math.max(1, games.length) * (W + GAP) - GAP, y1: avgY, y2: avgY, class: "avg"}))
        const mean = (list) => list.length ? Math.round(list.reduce((a, g) => a + g.score, 0) / list.length) : null
        const recent = mean(d.games.slice(0, 5)), older = mean(d.games.slice(5))
        return card("dash-score", h("점수"),
            el("div", {className: "dash-big"}, el("span", {id: "dashScore", textContent: String(Math.round(d.score))}), el("small", {textContent: " / 100"})),
            el("p", {className: "hint", textContent: `100 − (수마다 잃은 기대 승률 ${d.avgLoss}%p × 10)`}),
            older === null ? null : el("p", {className: "dash-compare", textContent: `최근 5판 ${recent} · 그 전 ${d.games.length - 5}판 ${older}`}),
            chart,
            el("p", {className: "hint dash-spark-legend", textContent: "왼쪽이 오래된 판 · 점선: 평균 · 진한 막대: 최근 5판"}))
    }

    // 이 원인의 감점을 절반으로 줄였을 때의 점수. 감점 합계가 100을 넘어 점수가 그대로 0이면 줄어드는 감점만 말한다
    function gainText(d, x) {
        const now = Math.round(d.score), then = Math.round(Math.max(0, 100 - (d.totalPoints - x.points / 2)))
        return then > now ? `절반으로 줄이면 ${now} → ${then}점` : `절반으로 줄이면 감점 ${fmt(x.points / 2)} 감소`
    }

    function deductionCard(s, d) {
        const max = Math.max(...d.deductions.map(x => x.points), 0.1)
        const rows = d.deductions.map((x, i) => el("div", {className: "dash-ded" + (i < 3 && x.key !== "SMALL" ? " top" : "")},
            el("span", {className: "name"}, x.label, x.key === "SMALL" ? el("small", {textContent: "실수로 판정되지 않은 수"}) : null),
            el("span", {className: "bar"}, el("i", {style: `width: ${(100 * x.points / max).toFixed(1)}%`})),
            el("span", {className: "pts", textContent: "−" + fmt(x.points)}),
            el("span", {className: "cnt", textContent: `${x.count}수`})))
        return card("dash-deductions", h("100점에서 무엇이 깎였나", "잃은 기대 승률을 원인별로 합산"),
            el("div", {id: "dashDeductions"}, ...rows),
            el("div", {className: "dash-ded total"}, el("span", {className: "name", textContent: "합계"}),
                el("span", {className: "hint", textContent: d.totalPoints > 100 ? `100 − ${fmt(d.totalPoints)} → 0점 (0 아래로는 내려가지 않음)` : `100 − ${fmt(d.totalPoints)} = ${Math.round(d.score)}점`}),
                el("span", {className: "pts", textContent: "−" + fmt(d.totalPoints)}), el("span", {className: "cnt", textContent: `${s.moves}수`})))
    }

    function curriculumCard(d) {
        const study = studyStep(), weak = d.curriculum.weakStep
        const chips = d.curriculum.steps.map(st => {
            const read = (profile.lessons[st.step] || []).length
            const learned = read >= LESSONS_PER_STEP
            const metric = st.metric === null ? "실전 지표 없음"
                : st.value === null ? "표본 부족"
                : `${st.metric} ${st.value}${st.unit} (목표 ${st.lowerIsBetter ? "≤" : "≥"} ${st.target}${st.unit})`
            const b = el("button", {type: "button", className: "dash-step" + (st.step === study ? " study" : "") + (st.step === weak ? " weak" : "") + (learned ? " learned" : ""),
                    title: metric},
                el("span", {className: "n", textContent: `${st.step}단계`}),
                el("span", {className: "t", textContent: st.title.split(" — ")[0]}),
                el("span", {className: "m", textContent: `카드 ${read}/${LESSONS_PER_STEP}` + (st.metric === null ? "" : st.value === null ? " · 표본 부족" : st.metricMet ? " · 실전 통과" : " · 실전 미달")}))
            b.addEventListener("click", () => openLesson(st.step, null))
            return b
        })
        const w = d.curriculum.steps.find(st => st.step === weak)
        const weakLine = w && w.value !== null && !w.metricMet
            ? `연습할 단계: ${weak}단계 ${w.title.split(" — ")[0]} — ${w.metric} ${w.value}${w.unit}, 목표는 ${w.target}${w.unit} ${w.lowerIsBetter ? "이하" : "이상"}`
            : `연습할 단계: ${weak}단계 (실전 지표가 목표에 못 미친 단계가 없어 읽는 단계를 따름)`
        return card("dash-curriculum", h("전략 커리큘럼", `읽는 단계 ${study} / ${STEPS.length} · 단계를 누르면 카드를 볼 수 있습니다`),
            el("div", {className: "dash-steps", id: "dashSteps"}, ...chips),
            el("p", {className: "hint", id: "dashWeak", textContent: weakLine}))
    }

    function fixCards(d) {
        const top = d.deductions.filter(x => x.key !== "SMALL").slice(0, 3)
        const cards = top.map((x, i) => {
            const b = el("button", {type: "button", className: "secondary", textContent: x.examples.length ? `해당 포지션 다시 풀기 (${x.examples.length})` : "해당 수 없음", disabled: !x.examples.length})
            b.addEventListener("click", () => startTask({id: "extra", kind: x.key === "WINNING" ? "convert" : "solve", refs: x.examples, need: x.examples.length, got: 0, title: x.label}))
            return el("div", {className: "dash-fix"},
                el("div", {className: "head"}, el("span", {className: "hint", textContent: `${i + 1}순위 · ${x.count}수`}), el("b", {textContent: "−" + fmt(x.points)})),
                el("strong", {textContent: x.label}),
                el("span", {className: "why", textContent: FIX_TEXT[x.key] || ""}),
                el("span", {className: "gain", textContent: gainText(d, x)}),
                b)
        })
        return el("div", {className: "dash-fixes"}, h("이것부터", "가장 많이 깎는 세 가지"), el("div", {className: "dash-fix-row", id: "dashFixes"}, ...cards))
    }

    // ---------- 오늘 10분 ----------
    // 개념 카드(읽는 단계) + 내 실수 포지션 다시 풀기(연습할 단계의 영역) + 연습(마무리 연습 또는 테마 퍼즐)
    function todayTasks(s, d) {
        const today = profile.log[dateKey()] || {}
        const study = studyStep(), weak = d.curriculum.weakStep
        const unread = stepOf(study).lessons.find(l => !(profile.lessons[study] || []).includes(l.id))
        const lessonCard = unread || stepOf(weak).lessons[0]   // 다 읽었으면 약한 단계의 첫 카드를 다시
        const lessonStepNo = unread ? study : weak
        const domain = stepOf(weak).domain
        const unsolved = (refs) => refs.filter(r => !profile.solved.includes(refKey(r)))
        const due = dueRefs(), gotBook = today.book || 0
        const needBook = Math.max(gotBook, Math.min(BOOK_PER_DAY, gotBook + due.length))
        const limit = needBook ? POSITIONS_WITH_BOOK : POSITIONS_PER_DAY
        // 오늘 풀 포지션 수는 하루 동안 고정: 이미 푼 수 + 아직 안 푼 실수 (최대 limit). 푼 포지션은 목록에서 빠진다
        const gotPositions = today.positions || 0
        let refs = unsolved(d.positions[domain] || [])
        if (refs.length < limit) refs = [...refs, ...unsolved(d.positions.ANY || []).filter(r => !refs.some(x => refKey(x) === refKey(r)))]
        const needPositions = Math.max(gotPositions, Math.min(limit, gotPositions + refs.length))
        refs = refs.slice(0, Math.max(0, needPositions - gotPositions))
        const slips = unsolved(d.conversion.slips || [])
        const gotDrill = today.drill || 0
        const convert = weak === 6 && (slips.length > 0 || gotDrill > 0)
        const practice = (s.advice.find(a => a.practice) || {}).practice || "FORK"
        const readToday = (today.lesson || 0) > 0
        return [
            readToday
                // 오늘 카드를 읽었으면 완료로 보이고, 더 읽고 싶으면 눌러서 다음 카드를 연다
                ? {id: "lesson", title: "개념 카드 읽음", sub: `다음 카드: ${lessonCard.title} (더 읽으려면 누르세요)`, need: 1, got: 1, run: () => openLesson(lessonStepNo, lessonCard.id)}
                : {id: "lesson", title: `개념 카드: ${lessonCard.title}`, sub: `${lessonStepNo}단계 ${stepOf(lessonStepNo).title.split(" — ")[0]}${unread ? "" : " · 다시 읽기"}`,
                    need: 1, got: 0, run: () => openLesson(lessonStepNo, lessonCard.id)},
            ...(needBook ? [{id: "book", title: `복습 ${needBook}개`,
                sub: gotBook >= needBook ? "오늘 몫을 다 했습니다" : `전에 푼 내 실수를 다시: ${due.slice(0, needBook - gotBook).map(r => r.label).join(" · ")}`,
                need: needBook, got: gotBook,
                run: () => startTask({id: "book", kind: "solve", refs: due.slice(0, needBook - gotBook), need: needBook, got: gotBook, title: "복습"})}] : []),
            {id: "positions", title: `내 실수 포지션 ${needPositions || limit}개 다시 풀기`,
                sub: refs.length ? refs.map(r => r.label).join(" · ") : needPositions ? "오늘 몫을 다 풀었습니다" : "아직 안 푼 실수 포지션이 없습니다",
                need: needPositions, got: gotPositions,
                run: () => startTask({id: "positions", kind: "solve", refs, need: needPositions, got: gotPositions, title: "내 실수 포지션"})},
            convert
                ? {id: "drill", title: "마무리 연습 1회", sub: slips.length ? `놓친 판의 ${slips[0].label}에서 6수 동안 우세 지키기` : "오늘 몫을 했습니다", need: 1, got: gotDrill,
                    run: () => startTask({id: "drill", kind: "convert", refs: slips.slice(0, 1), need: 1, got: 0, title: "마무리 연습"})}
                : {id: "drill", title: `${PRACTICE_TEXT[practice] || practice} 퍼즐 ${PUZZLES_PER_DAY}개`, sub: "가장 잦은 전술 실수에 맞춘 테마 연습", need: PUZZLES_PER_DAY, got: gotDrill,
                    run: () => startTask({id: "drill", kind: "practice", practice, need: PUZZLES_PER_DAY, got: Math.min(gotDrill, PUZZLES_PER_DAY - 1), title: `${PRACTICE_TEXT[practice] || practice} 퍼즐`})},
        ]
    }

    // ref: 최근 대국의 수 {game: 대국 번호, ply, label} 또는 복습장 카드 {key, meta, ply, label}
    const refKey = (r) => r.key || `${(profile.snapshot.games[r.game] || {}).url || r.game}#${r.ply}`
    const refMeta = (r) => r.meta || (profile.snapshot.games[r.game] && metaOf(profile.snapshot.games[r.game]))

    // ---------- 복기에서 온 것: 지금 고칠 것 하나 · 원인별 횟수 · 궁금한 수 (복기 화면은 recap.js) ----------
    function renderRecap() {
        const recaps = Object.entries(profile.recaps)
        const scenes = recaps.flatMap(([key, r]) => (r.scenes || []).filter(s => s.done).map(s => ({...s, game: key, rec: r})))
        const done = recaps.filter(([, r]) => r.done).length
        els.recap.hidden = !scenes.length && !done
        if (els.recap.hidden) return
        const counts = CAUSES.map(c => ({...c, n: scenes.filter(s => s.cause === c.code).length})).filter(c => c.n).sort((a, b) => b.n - a.n)
        const max = counts[0]?.n || 1
        const f = profile.focus
        const curious = scenes.filter(s => s.understood === false && !s.solved)
        els.recap.replaceChildren(card("dash-focus", h("지금 고칠 것 하나", `복기 ${done}판에서`),
            el("p", {className: "dash-focus-text", id: "dashFocus", textContent: f ? f.text : "아직 고르지 않았습니다. 대국을 복기하면 마지막에 하나를 고릅니다."}),
            counts.length ? el("div", {id: "dashCauses"}, ...counts.map(c => el("div", {className: "dash-bar cause"}, el("span", {textContent: c.text}),
                el("span", {className: "bar"}, el("i", {style: `width: ${(100 * c.n / max).toFixed(0)}%`})), el("b", {textContent: `${c.n}번`})))) : null,
            curious.length ? el("details", {id: "dashCurious"}, el("summary", {textContent: `궁금한 수 ${curious.length}개`}), el("ul", {}, ...curious.map(curiousItem))) : null))
    }

    function curiousItem(s) {
        const meta = profile.book.games[s.game] || (profile.snapshot?.games.filter(g => g.url === s.game).map(metaOf)[0])
        const open = el("button", {type: "button", className: "link", textContent: s.label, disabled: !meta})
        open.addEventListener("click", async () => {
            await showView(false)
            await review.openPgn(meta.pgn, meta, s.ply, false)
        })
        const solved = el("button", {type: "button", className: "link", textContent: "이제 이해함"})
        solved.addEventListener("click", async () => {
            s.rec.scenes.find(x => x.ply === s.ply).solved = true
            await saveProfile()
            render()
        })
        return el("li", {}, open, meta ? ` (${meta.userColor === "black" ? meta.white : meta.black} 상대) ` : " ", solved)
    }

    // ---------- 내 실수 복습장 (일정 계산은 book.js) ----------
    function bookItem(r) {
        const key = refKey(r), meta = refMeta(r)
        // 시계 등 PGN 주석은 다시 풀 때 필요 없으므로 빼고 저장 (Chess.com PGN은 대부분이 시계 주석)
        return {key, game: key.slice(0, key.lastIndexOf("#")), ply: r.ply, label: r.label, full: r.full, meta: {...meta, pgn: meta.pgn.replace(/\{[^}]*\}/g, "")}}
    }

    const cardRef = (key) => {
        const c = profile.book.cards[key]
        return {key, ply: c.ply, label: c.label, full: c.full, meta: profile.book.games[c.game]}
    }
    const dueRefs = () => dueKeys(profile.book, dateKey()).map(cardRef)

    function dueText(due) {
        const today = dateKey()
        return due <= today ? "오늘" : due === addDays(today, 1) ? "내일" : `${Number(due.slice(5, 7))}월 ${Number(due.slice(8))}일`
    }

    const RESULT_TEXT = {
        again: () => "틀림: 내일 다시 나옵니다", later: (days) => `맞힘: ${days}일 뒤 다시 나옵니다`,
        early: () => "맞힘: 복습 날짜는 그대로입니다", mastered: () => "맞힘: 익힌 실수입니다",
    }

    function bookCard() {
        const {cards, mastered} = profile.book
        const keys = Object.keys(cards).sort((a, b) => cards[a].due < cards[b].due ? -1 : cards[a].due > cards[b].due ? 1 : 0)
        const due = dueRefs()
        const head = h("내 실수 복습장", `맞히면 ${INTERVALS.slice(1).map(d => d + "일").join(" → ")} 뒤로 미루고, 틀리면 다음 날 다시`)
        if (!keys.length && !mastered.length) {
            return card("dash-book", head, el("p", {className: "hint", id: "dashBookCount", textContent: "아직 비어 있습니다. 위의 \"내 실수 포지션\"을 풀면 여기에 쌓이고, 날짜가 되면 오늘 할 일에 나옵니다."}))
        }
        const start = el("button", {type: "button", id: "dashBookStart", textContent: `지금 복습하기 (${due.length})`, hidden: !due.length})
        start.addEventListener("click", () => startTask({id: "book", kind: "solve", refs: due, need: due.length, got: 0, title: "복습"}))
        const rows = keys.map(key => {
            const c = cards[key], g = profile.book.games[c.game]
            const drop = el("button", {type: "button", className: "link", textContent: "빼기", title: "복습장에서 뺍니다. 새 실수로 다시 나오지 않습니다"})
            drop.addEventListener("click", async () => {
                remove(profile.book, key)
                await saveProfile()
                render()
            })
            return el("tr", {},
                el("td", {className: c.due <= dateKey() ? "strong" : "", textContent: dueText(c.due)}),
                el("td", {textContent: c.label}),
                el("td", {textContent: g.userColor === "black" ? g.white : g.black}),
                el("td", {className: "num", textContent: `${c.step + 1}/${INTERVALS.length}`}),
                el("td", {className: "num", textContent: `${c.passed}/${c.seen}`}),
                el("td", {className: "num"}, drop))
        })
        const columns = el("tr", {}, ...["다음 복습", "수", "상대", "단계", "맞힘", ""].map((t, i) => el("th", {className: i === 3 || i === 4 ? "num" : "", textContent: t})))
        return card("dash-book", head,
            el("div", {className: "dash-book-head"},
                el("p", {id: "dashBookCount", textContent: `오늘 ${due.length} · 예정 ${keys.length - due.length} · 익힘 ${mastered.length}`}), start),
            keys.length ? el("details", {}, el("summary", {textContent: `복습할 실수 ${keys.length}개 보기`}),
                el("div", {className: "dash-scroll"}, el("table", {className: "review-table", id: "dashBook"}, el("thead", {}, columns), el("tbody", {}, ...rows)))) : null)
    }

    function todayCard(s, d) {
        const tasks = todayTasks(s, d)
        const isDone = (t) => t.need === 0 || t.got >= t.need
        const rows = tasks.map(t => {
            const done = isDone(t)
            const b = el("button", {type: "button", className: "dash-task" + (done ? " done" : ""), disabled: t.need === 0},
                el("span", {className: "check", textContent: done ? "✓" : ""}),
                el("span", {className: "what"}, el("strong", {textContent: t.title}), el("small", {textContent: t.sub})),
                el("span", {className: "min", textContent: done ? "완료" : t.got ? `${t.got}/${t.need}` : `${MINUTES[t.id]}분`}))
            b.dataset.task = t.id
            b.addEventListener("click", () => t.run())
            return b
        })
        // 이번 주(월~일): 하나라도 한 날
        const now = new Date(), monday = new Date(now)
        monday.setDate(now.getDate() - ((now.getDay() + 6) % 7))
        let days = 0
        const dots = [..."월화수목금토일"].map((name, i) => {
            const day = new Date(monday)
            day.setDate(monday.getDate() + i)
            const log = profile.log[dateKey(day)]
            const on = !!log && Object.values(log).some(v => v > 0)
            if (on) days++
            return el("span", {className: "dash-day" + (on ? " on" : ""), title: dateKey(day)}, el("i", {textContent: on ? "✓" : ""}), el("small", {textContent: name}))
        })
        return card("dash-today", el("div", {className: "dash-today-head"}, h("오늘 10분"), el("span", {className: "hint", id: "dashTodayCount", textContent: `${tasks.filter(isDone).length} / ${tasks.length} 완료`})),
            el("div", {id: "dashTasks"}, ...rows),
            el("div", {className: "dash-week"}, el("div", {className: "dash-week-text"}, el("strong", {id: "dashWeekDays", textContent: `이번 주 ${days}일`}), el("small", {className: "hint", textContent: `주 ${WEEK_GOAL}일이 목표`})), el("div", {className: "dash-days"}, ...dots)))
    }

    function phaseCard(d) {
        const NAME = {OPENING: "오프닝", MIDDLEGAME: "미들게임", ENDGAME: "엔드게임"}
        const max = Math.max(...d.phases.map(p => p.avgLoss), 0.1)
        const worst = d.phases.reduce((a, p) => !a || p.avgLoss > a.avgLoss ? p : a, null)
        return card("dash-phase", h("단계별 평균 손실", "짧을수록 좋음"),
            ...d.phases.map(p => el("div", {className: "dash-bar" + (p === worst && d.phases.length > 1 ? " worst" : "")},
                el("span", {textContent: NAME[p.phase]}), el("span", {className: "bar"}, el("i", {style: `width: ${(100 * p.avgLoss / max).toFixed(0)}%`})),
                el("b", {textContent: `${p.avgLoss.toFixed(1)}%p`}))),
            worst && d.phases.length > 1 ? el("p", {className: "hint", textContent: `${NAME[worst.phase]}이 가장 약합니다 (${worst.moves}수)`}) : null)
    }

    function conversionCard(d) {
        const c = d.conversion, known = c.reached - c.unknown
        const squares = [...Array(c.won).fill("won"), ...Array(c.drawn).fill("drawn"), ...Array(c.lost).fill("lost")]
            .map(k => el("i", {className: k, title: {won: "승", drawn: "무", lost: "패"}[k]}))
        const retry = el("button", {type: "button", className: "link", id: "dashConvert", textContent: `놓친 ${c.slips.length}판 다시 두기 (마무리 연습) →`})
        retry.addEventListener("click", () => startTask({id: "extra", kind: "convert", refs: c.slips, need: c.slips.length, got: 0, title: "마무리 연습"}))
        return card("dash-conversion", h("마무리", "이기는 형세(기대 승률 85% 이상)를 만든 판"),
            known ? el("div", {className: "dash-mid"}, el("span", {textContent: `${c.won} / ${known}`}), el("small", {textContent: ` 판 승리 (${Math.round(100 * c.won / known)}%)`}))
                : el("p", {className: "hint", textContent: "이기는 형세를 만든 판이 없습니다."}),
            known ? el("div", {className: "dash-squares"}, ...squares) : null,
            c.slips.length ? retry : null)
    }

    function averageCard(s) {
        const per = (n) => (n / s.games).toFixed(1)
        return card("dash-avg", h("한 판에 평균", `${s.games}판 기준`),
            el("div", {className: "dash-three"},
                el("div", {}, el("b", {className: "blunder", textContent: per(s.blunders)}), el("small", {textContent: "블런더"})),
                el("div", {}, el("b", {className: "mistake", textContent: per(s.mistakes)}), el("small", {textContent: "실수"})),
                el("div", {}, el("b", {textContent: per(s.inaccuracies)}), el("small", {textContent: "부정확"}))),
            el("p", {className: "hint", textContent: `블런더 ${s.blunders} · 실수 ${s.mistakes} · 부정확 ${s.inaccuracies}`}))
    }

    const metaOf = (g) => ({...g, site: review.siteName(profile.platform)})

    function gamesCard(snap, d) {
        const rows = d.games.map(g => {
            const meta = snap.games[g.game], row = snap.summary.perGame[g.game]
            const mine = meta.userColor === "black" ? "흑" : "백", opp = meta.userColor === "black" ? meta.white : meta.black
            const open = el("button", {type: "button", className: "link", textContent: "분석 보기"})
            open.addEventListener("click", async () => {
                await showView(false)
                await review.openPgn(meta.pgn, metaOf(meta), 0, true)
            })
            return el("tr", {},
                el("td", {className: "muted", textContent: (meta.playedAt || "").slice(5, 10)}),
                el("td", {textContent: `${mine} · ${opp}`}),
                el("td", {className: "outcome " + (g.outcome || ""), textContent: OUTCOME_TEXT[g.outcome] || "-"}),
                el("td", {className: "num strong", textContent: String(Math.round(g.score))}),
                el("td", {className: "num", textContent: String(row.blunders)}),
                el("td", {className: "num", textContent: String(row.mistakes)}),
                el("td", {className: "num", textContent: String(g.goodMoves)}),
                el("td", {textContent: FLOW_TEXT[g.flowKey] || ""}),
                el("td", {className: "num"}, open))
        })
        const head = el("tr", {}, ...["날짜", "상대", "결과", "점수", "??", "?", "!", "한 줄 총평", ""].map((t, i) => el("th", {className: i >= 3 && i <= 6 ? "num" : "", textContent: t})))
        return card("dash-games", h("최근 대국", `${d.games.length}판`),
            el("div", {className: "dash-scroll"}, el("table", {className: "review-table", id: "dashGames"}, el("thead", {}, head), el("tbody", {}, ...rows))))
    }

    // ---------- 개념 카드 ----------
    let shown = null   // {step, id}
    function openLesson(step, id) {
        const st = stepOf(step)
        const read = profile.lessons[step] || []
        const lesson = st.lessons.find(l => l.id === id) || st.lessons.find(l => !read.includes(l.id)) || st.lessons[0]
        shown = {step, id: lesson.id}
        els.lessonStep.textContent = `${step}단계 · ${st.title} · 카드 ${st.lessons.indexOf(lesson) + 1} / ${st.lessons.length}`
        els.lessonTitle.textContent = lesson.title
        els.lessonBody.textContent = lesson.body
        els.lessonAsk.textContent = lesson.ask
        els.lessonDone.textContent = read.includes(lesson.id) ? "다음 카드" : "읽었습니다"
        if (!els.lesson.open) els.lesson.showModal()
    }

    els.lessonDone.addEventListener("click", async () => {
        const {step, id} = shown
        const st = stepOf(step)
        const read = profile.lessons[step] || (profile.lessons[step] = [])
        if (!read.includes(id)) {
            read.push(id)
            bump("lesson", 1)
            await saveProfile()
            els.lesson.close()
            render()
            return
        }
        const next = st.lessons[(st.lessons.findIndex(l => l.id === id) + 1) % st.lessons.length]   // 이미 읽은 카드: 다음 카드로 넘김
        openLesson(step, next.id)
    })
    els.lessonClose.addEventListener("click", () => els.lesson.close())

    function bump(id, n) {
        const key = dateKey()
        const log = profile.log[key] || (profile.log[key] = {})
        log[id] = (log[id] || 0) + n
    }

    // ---------- 오늘 할 일 진행 (풀이 화면에서) ----------
    // task.got: 오늘 이미 한 수 (이어서 셈). refs: 이번에 열 포지션들 (practice는 없음)
    async function startTask(task) {
        if (!task.need || (task.kind !== "practice" && !task.refs.length)) return
        active = {...task, index: 0, got: task.got || 0, waiting: true, note: ""}
        await showView(false)
        els.taskBar.hidden = false
        await (running = runItem())
    }

    async function runItem() {
        active.waiting = true
        active.note = ""
        updateBar()
        if (active.kind === "practice") {
            await ctx.practice(active.practice)
            return
        }
        const ref = active.refs[active.index]
        const meta = refMeta(ref)
        const ok = meta && await review.startSolve(meta.pgn, meta, ref.ply, active.kind === "convert", !ref.full)
        if (!active) return
        if (!ok) {   // 그 수를 풀이로 열 수 없음 (분석 실패 등): 건너뜀
            active.waiting = false
            const dropped = ok === null && !!profile.book.cards[refKey(ref)]
            els.taskText.textContent = `${active.title}: ${ref.label}` + (dropped ? " — 이제 실수로 판정되지 않아 복습장에서 뺐습니다." : "을(를) 열지 못했습니다.")
                + (active.index + 1 < active.refs.length ? " 다음으로 넘어가세요." : "")
            if (dropped) {   // 날마다 다시 나오지 않게
                remove(profile.book, refKey(ref))
                await saveProfile()
            }
            els.taskNext.hidden = active.index + 1 >= active.refs.length
        }
    }

    function updateBar() {
        const a = active
        const finished = a.got >= a.need
        els.taskText.textContent = finished ? `${a.title} ${a.got}/${a.need} — 끝났습니다.`
            : `오늘 10분 · ${a.title} ${Math.min(a.got + 1, a.need)}/${a.need}${a.waiting ? "" : " — 다음으로 넘어가세요."}`
        if (a.note) els.taskText.textContent += ` (${a.note})`
        els.taskNext.hidden = finished || a.waiting
        els.taskBack.textContent = finished ? "내 기록으로" : "그만하고 내 기록으로"
    }

    els.taskNext.addEventListener("click", async () => {
        if (!active) return
        if (active.kind !== "practice") {
            active.index++
            if (active.index >= active.refs.length) return
        }
        await (running = runItem())
    })
    els.taskBack.addEventListener("click", () => openDash())

    async function endTask() {
        review.settleDrill()   // active를 비우기 전에 (puzzleFinished가 기록)
        active = null
        els.taskBar.hidden = true
        await running.catch(() => {})   // 판을 놓는 중이면 끝난 뒤 정리 (겹치면 판 그림이 꼬임)
        await review.abandon()
    }

    const ready = loadProfile()   // 저장된 기록 읽기 (끝나기 전에 "내 기록"을 열어도 openDash가 기다림)

    return {
        ready,
        // 복기 화면(recap.js)이 쓰는 저장소
        recaps: {
            get: (key) => profile.recaps[key] || null,
            put(key, rec) {
                if (rec.picks.length || rec.scenes) profile.recaps[key] = rec
                else delete profile.recaps[key]      // 아무것도 안 찍은 복기는 남기지 않음
                return saveProfile()
            },
            // 복기한 장면을 복습장에 (저장은 이어지는 put에서). 맞히면 3일 뒤, 틀리면 다음 날
            card(ref, passed) {
                record(profile.book, bookItem(ref), passed, dateKey())
                if (!profile.solved.includes(ref.key)) profile.solved.push(ref.key)
            },
            focus: () => profile.focus || null,
            setFocus(f) { profile.focus = {...f, at: dateKey()} },
            finished: () => bump("recap", 1),
        },
        // app.js가 퍼즐 하나(풀이·연습·마무리 연습)가 끝날 때 부름.
        // passed: 맞혀 보기에서 내 수를 맞혔는지 (null = 풀지 않고 답을 봄, undefined = 맞혀 보기가 아님)
        async puzzleFinished(passed) {
            if (!active || !active.waiting) return
            if (passed === null && active.id !== "book") return   // 복습에서는 답을 바로 본 것도 틀린 것으로 한 번
            active.waiting = false
            active.got++
            bump(active.id, 1)   // "extra"(이것부터·놓친 판 다시 두기)도 오늘 한 것으로 센다
            if (active.kind !== "practice") {
                const ref = active.refs[active.index], key = refKey(ref)
                if (!profile.solved.includes(key)) profile.solved.push(key)
                if (active.kind === "solve") {
                    const next = record(profile.book, bookItem(ref), !!passed, dateKey())
                    active.note = RESULT_TEXT[next.kind](next.days)
                }
            }
            updateBar()
            await saveProfile()
        },
    }
}
