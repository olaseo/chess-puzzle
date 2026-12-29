// 복기: 엔진 없이 내가 먼저 중요한 순간을 찍고 → 엔진이 고른 핵심 장면과 비교 → 장면마다 왜 그렇게 뒀는지·다음엔 어떻게 할지 적기.
// 근거와 단계 설계는 docs/DECISIONS.md "복기 화면". 판·분석·훈련은 review.js(api), 저장은 dashboard.js(store)가 한다.
// 기록(rec): {at, side, picks: [{ply, label, thought}], scenes: null | [장면], done}
//   장면: {ply, label, picked, thought, answered(답을 봄), passed, understood: null|true|false, cause, how, done}

export const SCENES = 3     // 한 판에서 보는 핵심 장면 수, 내가 찍을 수 있는 수
export const CAUSES = [
    {code: "MISSED_REPLY", text: "상대 수를 놓침", how: "두기 전에 상대의 체크·잡는 수·위협을 먼저 본다."},
    {code: "MISCALCULATED", text: "계산이 틀림", how: "계산한 수순의 끝에서 상대의 응수를 한 번 더 찾는다."},
    {code: "FIRST_MOVE", text: "떠오른 첫 수를 바로 둠", how: "떠오른 수를 두기 전에 후보 수를 하나 더 찾는다."},
    {code: "AMBITION", text: "욕심·낙관", how: "이기려고 무리하지 않고 지금 포지션에 맞는 수를 둔다."},
    {code: "RELAXED", text: "방심", how: "유리할 때도 상대가 마지막으로 노릴 수를 찾는다."},
]
export const causeText = (code) => CAUSES.find(c => c.code === code)?.text || ""

const isError = (m) => m.judgment === "MISTAKE" || m.judgment === "BLUNDER"

/** 핵심 장면: 그 쪽의 실수·블런더 중 손실이 큰 것부터 SCENES개, 대국 순서대로 */
export function keyScenes(moves, side) {
    return moves.filter(m => m.color === side && isError(m)).sort((a, b) => b.loss - a.loss).slice(0, SCENES).sort((a, b) => a.ply - b.ply)
}

const $ = (id) => document.getElementById(id)
const el = (tag, props = {}, ...children) => {
    const e = Object.assign(document.createElement(tag), props)
    e.append(...children.filter(c => c !== null && c !== undefined))
    return e
}
const button = (text, onClick, props = {}) => {
    const b = el("button", {type: "button", textContent: text, ...props})
    b.addEventListener("click", onClick)
    return b
}

export function initRecap(api, store) {
    const els = {panel: $("recap"), pick: $("recapPick"), moves: $("reviewMoves")}
    let R = null    // 진행 중인 복기: {key, game, rec, data(엔진 분석, 끝나기 전 null), running, stage, index}

    const sceneAt = (ply) => R?.rec.scenes?.find(s => s.ply === ply)
    const moveAt = (ply) => (R.data || R.game).result.moves[ply - 1]

    // ---------- 열기·닫기 ----------
    // game: 엔진 없이 볼 수 있는 대국 {key, pgn, meta, fens, result: {moves: 판정 없는 수}}, data: 이미 끝난 분석(없으면 null)
    async function open(game, data, side) {
        await store.ready
        const old = store.get(game.key)
        const rec = old ? structuredClone(old) : {at: null, side: side || null, picks: [], scenes: null, done: false}
        const mine = R = {key: game.key, game, rec, data, running: null, stage: "pick", index: 0, waiting: false, error: null}
        if (!data) analyse()
        await api.show({...game, blind: true}, 0, rec.side || "w")
        if (R !== mine) return
        if (!rec.scenes) return go(rec.side ? "pick" : "side")
        go("wait")                                  // 하다 만 복기 이어서 하기 · 지난 복기 보기
        if (await withData(mine)) await proceed()
    }

    // 엔진 분석을 뒤에서 돌린다. 실패·취소하면 running을 비워 다시 누를 수 있게
    function analyse() {
        const mine = R
        const run = mine.running = api.run(mine.game).then(data => {
            mine.data ||= data
            if (mine.running === run) mine.running = null
        })
        return run
    }

    // 분석이 끝나기를 기다렸다가 판을 엔진 결과가 있는 것으로 바꾼다. 그 사이 복기를 떠났거나 실패하면 false
    async function withData(mine) {
        mine.error = null
        if (!mine.data) {
            mine.waiting = true
            render()
            await (mine.running || analyse())
            mine.waiting = false
        }
        if (R !== mine) return false
        if (!mine.data) {
            mine.error = "엔진 분석이 끝나지 않았습니다. 다시 누르면 이어서 분석합니다."
            render()
            return false
        }
        return true
    }

    function close() {
        R = null
        els.panel.hidden = true
        els.pick.hidden = true
        document.body.classList.remove("recapping")
    }

    // 복기를 접고 지금까지의 분석 화면(그래프·총평·충고)으로. 적은 것은 저장돼 있어 나중에 이어서 할 수 있음
    async function openFull(ply = null) {
        const mine = R
        if (!await withData(mine)) return
        const {data, rec} = mine
        const answered = new Set((rec.scenes || []).filter(s => s.answered).map(s => s.ply))
        const at = ply ?? api.ply()
        close()
        await api.show({...data, revealed: answered}, at, rec.side)
    }

    async function save() {
        const {key, rec} = R
        rec.at = new Date().toISOString()
        const ok = await store.put(key, structuredClone(rec))
        if (R?.key === key) R.error = ok ? null : "복기를 저장하지 못했습니다. 서버가 켜져 있는지 확인하세요."
        const p = $("recapError")
        if (p && R) {
            p.textContent = R.error || ""
            p.hidden = !R.error
        }
    }

    // ---------- 단계 이동 ----------
    function go(stage) {
        R.stage = stage
        render()
    }

    // 남은 장면으로. 모두 끝났으면 마무리
    async function proceed() {
        const {rec, data} = R, mine = R
        // 저장된 장면이 새 분석에서 실수가 아니게 됐으면(엔진 버전이 바뀐 경우) 아직 안 본 것만 뺀다
        rec.scenes = rec.scenes.filter(s => s.done || isError(data.result.moves[s.ply - 1]))
        const next = rec.scenes.findIndex(s => !s.done)
        R.index = Math.max(0, next)
        const s = rec.scenes[next]
        R.stage = !s ? "finish" : rec.scenes.some(x => x.answered) || R.started ? "scene" : "compare"
        await api.show(data, s && R.stage === "scene" ? s.ply : 0, rec.side)
        if (R === mine) render()
    }

    async function compare() {
        const mine = R
        if (!await withData(mine)) return
        const {rec, data} = mine
        const picked = (ply) => rec.picks.find(p => p.ply === ply)
        rec.scenes = keyScenes(data.result.moves, rec.side).map(m => ({ply: m.ply, label: api.label(m), picked: !!picked(m.ply),
            thought: picked(m.ply)?.thought || "", answered: false, passed: null, understood: null, cause: null, how: "", done: false}))
        R.stage = "compare"
        await api.show(data, 0, rec.side)
        if (R !== mine) return
        render()
        await save()
    }

    // ---------- 그리기 ----------
    const STEPS = [["pick", "먼저 찍기"], ["compare", "엔진과 비교"], ["scene", "장면 복기"], ["finish", "고칠 것 하나"]]
    function render() {
        if (!R) return
        document.body.classList.add("recapping")
        const at = STEPS.findIndex(([k]) => k === (R.stage === "side" || R.stage === "wait" ? "pick" : R.stage))
        const steps = el("ol", {className: "recap-steps"}, ...STEPS.map(([, text], i) => {
            const li = el("li", {className: i < at ? "past" : "", textContent: text})
            if (i === at) li.setAttribute("aria-current", "step")
            return li
        }))
        const views = {side: sideView, wait: waitView, pick: pickView, compare: compareView, scene: sceneView, finish: finishView}
        const full = button(R.stage === "pick" || R.stage === "side" ? "건너뛰고 전체 분석" : "전체 분석 보기", () => openFull(),
            {className: "secondary", id: "recapSkip", disabled: R.waiting})
        els.panel.replaceChildren(steps, ...views[R.stage](),
            el("p", {className: "error", id: "recapError", role: "alert", textContent: R.error || "", hidden: !R.error}),
            el("div", {className: "recap-foot"}, full))
        els.panel.hidden = false
        markPicks()
        onMove(api.move())
    }

    const waitView = () => [el("p", {textContent: R.waiting ? "지난 복기를 여는 중입니다. 엔진 분석이 끝나면 이어집니다." : ""}),
        R.waiting ? null : button("다시 열기", async () => { if (await withData(R)) await proceed() })].filter(Boolean)

    function sideView() {
        const choose = (side) => async () => {
            const mine = R
            R.rec.side = side
            await api.setSide(side)
            if (R === mine) go("pick")
        }
        return [el("h3", {textContent: "어느 쪽을 뒀나요?"}),
            el("div", {className: "buttons tight"}, button(`백 ${R.game.meta.white}`, choose("w"), {id: "recapWhite"}),
                button(`흑 ${R.game.meta.black}`, choose("b"), {id: "recapBlack"}))]
    }

    function pickView() {
        const {picks} = R.rec
        const items = picks.map(p => {
            const thought = el("input", {type: "text", value: p.thought, maxLength: 200, placeholder: "그때 한 생각 (선택)"})
            thought.setAttribute("aria-label", `${p.label}에서 한 생각`)
            thought.addEventListener("input", () => p.thought = thought.value)
            thought.addEventListener("change", save)
            return el("li", {}, button(p.label, () => api.goto(p.ply), {className: "link"}), thought,
                button("빼기", () => toggle(p.ply), {className: "link"}))
        })
        return [el("h3", {textContent: "중요했던 순간을 먼저 찍어 보세요"}),
            el("p", {textContent: `수를 넘기며, 고민했거나 흐름이 바뀐 것 같은 내 수를 ${SCENES}개까지 찍습니다. 엔진의 판정은 다 찍은 뒤에 보입니다.`}),
            items.length ? el("ul", {className: "recap-picks", id: "recapPicks"}, ...items)
                : el("p", {className: "hint", id: "recapNone", textContent: "아직 찍은 수가 없습니다. 판 아래의 \"여기가 중요했다\"를 누르세요."}),
            el("div", {className: "buttons tight"}, button(R.waiting ? "엔진 분석이 끝나기를 기다리는 중…" : picks.length ? "엔진과 비교하기" : "찍을 곳 없음, 엔진과 비교하기",
                compare, {id: "recapCompare", disabled: R.waiting}))]
    }

    async function toggle(ply) {
        const {rec} = R
        if (rec.picks.some(p => p.ply === ply)) rec.picks = rec.picks.filter(p => p.ply !== ply)
        else if (rec.picks.length < SCENES) rec.picks = [...rec.picks, {ply, label: api.label(moveAt(ply)), thought: ""}].sort((a, b) => a.ply - b.ply)
        render()
        await save()
    }

    function compareView() {
        const {rec, data} = R
        const row = (ply, label, tag, cls, note) => el("li", {className: cls},
            button(label, () => api.goto(ply), {className: "link"}), el("span", {className: "tag", textContent: tag}), el("span", {className: "note", textContent: note}))
        const found = rec.scenes.filter(s => s.picked).length
        const others = rec.picks.filter(p => !rec.scenes.some(s => s.ply === p.ply)).map(p => {
            const m = data.result.moves[p.ply - 1]
            return row(p.ply, p.label, m.judgment ? api.judgment(m) : "괜찮은 수", "other", `잃은 승률 ${m.loss}%p`)
        })
        return [el("h3", {textContent: rec.scenes.length ? `핵심 장면 ${rec.scenes.length}개 중 ${found}개를 알아챘습니다` : "실수나 블런더가 없는 판입니다"}),
            el("ul", {className: "recap-compare", id: "recapCompareList"},
                ...rec.scenes.map(s => {
                    const m = data.result.moves[s.ply - 1]
                    return row(s.ply, s.label, s.picked ? "알아챔" : "사각지대", s.picked ? "found" : "blind", `${api.judgment(m)}, 잃은 승률 ${m.loss}%p`)
                }), ...others),
            rec.scenes.some(s => !s.picked) ? el("p", {className: "hint", textContent: "사각지대는 엔진이 크게 본 실수인데 찍지 않은 수입니다."}) : null,
            el("div", {className: "buttons tight"}, button(rec.scenes.length ? "첫 장면부터 복기하기" : "마무리로", () => {
                R.started = true
                return proceed()
            }, {id: "recapStart"}))].filter(Boolean)
    }

    function sceneView() {
        const s = R.rec.scenes[R.index], m = moveAt(s.ply)
        const head = el("h3", {textContent: `장면 ${R.index + 1}/${R.rec.scenes.length}: ${s.label}${s.picked ? "" : " (사각지대)"}`})
        return [head, ...(s.answered ? answerView(s) : whyView(s, m))]
    }

    // 답을 보기 전: 그때의 생각부터 (답을 알면 기억이 바뀜)
    function whyView(s) {
        const text = el("textarea", {id: "recapThought", rows: 2, maxLength: 300, value: s.thought, placeholder: "무엇을 노렸나요? 무엇이 걱정됐나요?"})
        text.addEventListener("input", () => s.thought = text.value)
        text.addEventListener("change", save)
        return [el("label", {htmlFor: "recapThought", textContent: "나는 왜 이 수를 뒀나요?"}), text,
            el("p", {className: "hint", textContent: "답을 보기 전에 떠오르는 대로 적습니다. 기억나지 않으면 비워 둬도 됩니다."}),
            el("div", {className: "buttons tight"}, button("이 포지션에서 다시 둬 보기", async () => {
                const mine = R
                await save()
                if (R !== mine) return
                await api.goto(s.ply)
                api.drill()
            }, {id: "recapDrill"}))]
    }

    function answerView(s) {
        const out = []
        if (s.thought) out.push(el("p", {className: "recap-thought"}, el("span", {className: "hint", textContent: "그때 생각: "}), s.thought))
        const pressed = (b, on) => { b.setAttribute("aria-pressed", String(on)); return b }
        out.push(el("p", {id: "recapAsk", textContent: "판 아래의 설명과 추천 수순을 보세요. 내 수가 왜 나쁘고 추천 수가 왜 더 좋은지 이해되나요?"}),
            el("div", {className: "recap-choices"},
                pressed(button("이해됨", () => { s.understood = true; render(); return save() }, {id: "recapYes", className: "secondary"}), s.understood === true),
                pressed(button("모르겠음", () => { Object.assign(s, {understood: false, cause: null, how: ""}); render(); return save() }, {id: "recapNo", className: "secondary"}), s.understood === false)))
        if (s.understood === true) {
            const how = el("textarea", {id: "recapHow", rows: 2, value: s.how, maxLength: 200})
            how.addEventListener("input", () => { s.how = how.value; next.disabled = !ready() })
            how.addEventListener("change", save)
            out.push(el("p", {textContent: "그런데 왜 그렇게 뒀나요?"}),
                el("div", {className: "recap-choices", id: "recapCauses"}, ...CAUSES.map(c => pressed(button(c.text, () => {
                    // 직접 고쳐 쓴 문장은 원인을 바꿔도 그대로 둔다
                    if (!s.how.trim() || CAUSES.some(x => x.how === s.how)) s.how = c.how
                    s.cause = c.code
                    render()
                    return save()
                }, {className: "secondary"}), s.cause === c.code))))
            if (s.cause) out.push(el("label", {htmlFor: "recapHow", textContent: "다음엔 이렇게 하겠다"}), how)
        } else if (s.understood === false) {
            out.push(el("p", {className: "hint", textContent: "괜찮습니다. \"내 기록\"의 궁금한 수에 모아 둡니다. 나중에 잘 두는 사람에게 물어보세요."}))
        }
        const ready = () => s.understood === false || (s.understood && s.cause && s.how.trim().length > 0)
        const last = R.rec.scenes.filter(x => !x.done).length <= 1
        const next = button(last ? "마무리로" : "다음 장면", async () => {
            s.done = true
            await proceed()
            if (R) await save()
        }, {id: "recapNext", disabled: !ready()})
        out.push(el("div", {className: "buttons tight"}, next))
        return out
    }

    function finishView() {
        const {rec} = R
        const rows = rec.scenes.map(s => el("li", {}, button(s.label, () => api.goto(s.ply), {className: "link"}),
            el("span", {className: "tag", textContent: s.understood ? causeText(s.cause) : "궁금한 수"}), el("span", {className: "note", textContent: s.how})))
        const out = [el("h3", {textContent: rec.done ? "이 판의 복기" : "다음 대국에서 고칠 것 하나만 고르세요"})]
        if (rows.length) out.push(el("ul", {className: "recap-compare", id: "recapSummary"}, ...rows))
        else out.push(el("p", {textContent: "큰 실수가 없어 돌아볼 장면이 없습니다."}))
        const focus = store.focus()
        if (rec.done) {
            if (focus) out.push(el("p", {className: "recap-focus"}, el("span", {className: "hint", textContent: "지금 고칠 것: "}), focus.text))
            return out
        }
        // 이미 고치던 것이 있으면 그것을 먼저 둔다 (한 번에 하나)
        const options = []
        const add = (o) => { if (o.text && !options.some(x => x.text === o.text)) options.push(o) }
        if (focus) add({...focus, kept: true})
        rec.scenes.filter(s => s.understood).forEach(s => add({text: s.how.trim(), cause: s.cause, label: s.label, game: R.key}))
        if (options.length) {
            out.push(el("div", {className: "recap-focus-list", id: "recapFocus", role: "radiogroup"}, ...options.map((o, i) =>
                el("label", {}, el("input", {type: "radio", name: "recapFocus", value: String(i), checked: i === 0}),
                    el("span", {}, o.text, o.kept ? el("span", {className: "hint", textContent: " (지금 고치는 중)"}) : null)))))
            out[out.length - 1].setAttribute("aria-label", "고칠 것")
        }
        out.push(el("div", {className: "buttons tight"}, button("복기 마치기", async () => {
            const chosen = options[Number(els.panel.querySelector("input[name=recapFocus]:checked")?.value ?? -1)]
            if (chosen && !chosen.kept) store.setFocus(chosen)
            rec.done = true
            store.finished()
            render()
            await save()
        }, {id: "recapDone"})))
        return out
    }

    // ---------- 판 아래: 찍기 버튼 ----------
    function onMove(m) {
        if (!R || R.stage !== "pick") {
            els.pick.hidden = true
            return
        }
        const mine = !!m && m.color === R.rec.side, on = mine && R.rec.picks.some(p => p.ply === m.ply)
        const fullUp = !on && R.rec.picks.length >= SCENES
        els.pick.hidden = false
        els.pick.disabled = !mine || fullUp
        els.pick.textContent = on ? "찍은 것 빼기" : mine && fullUp ? `${SCENES}개를 모두 찍었습니다` : "여기가 중요했다"
        els.pick.setAttribute("aria-pressed", String(on))
    }
    els.pick.addEventListener("click", () => {
        const m = api.move()
        if (R && m) toggle(m.ply)
    })

    function markPicks() {
        els.moves.querySelectorAll("button").forEach(b => b.classList.toggle("picked", !!R && R.rec.picks.some(p => p.ply === Number(b.dataset.ply))))
    }

    return {
        open, close, onMove,
        // 분석 취소 버튼: 다음에 누르면 멈춘 분석을 기다리지 않고 새로 시작
        cancelled() { if (R) R.running = null },
        get active() { return !!R },
        // 엔진 답을 가릴 장면인가 (아직 답을 보지 않은 핵심 장면)
        hides: (ply) => !!sceneAt(ply) && !sceneAt(ply).answered,
        // review.js가 판을 다시 그린 뒤 (훈련에서 돌아왔을 때)
        shown() { if (R && R.stage === "scene") render() },
        // 훈련(내 수 → 상대의 위협)이 끝남. 답을 본 것이므로 바로 복습장에 넣는다. passed: null = 두지 않고 답을 봄
        drillDone(ply, passed) {
            const s = sceneAt(ply)
            if (!s || s.answered) return
            Object.assign(s, {answered: true, passed: !!passed})
            const {pgn, meta} = R.game
            store.card({key: `${R.key}#${ply}`, ply, label: s.label, full: !R.data.quick,
                meta: {...meta, userColor: R.rec.side === "b" ? "black" : "white", pgn}}, !!passed)
            save()
        },
        // 지난 복기에서 그 수에 적은 것 (분석 화면·복습에서 함께 보여 줌), 없으면 null
        note(key, ply) {
            const s = store.get(key)?.scenes?.find(x => x.ply === ply)
            return s?.answered ? s : null
        },
        state(key) {
            const rec = store.get(key)
            return !rec ? "none" : rec.done ? "done" : "partial"
        },
    }
}
