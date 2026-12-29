// 인식 결과 확인/수정 화면 자동 테스트 (Playwright, 실제 서버 사용)
// 준비: recognizer (cd recognizer && python3 -m uvicorn app.main:app --port 8001)
//       backend    (cd backend && ./gradlew bootRun)  — /api/recognize 중계 + /api/grade 채점(Stockfish)
// 실행: node frontend/e2e/recognize_flow.cjs [기본 URL, 생략 시 http://localhost:8080/] [스크린샷 폴더]
//       E2E_FAIL_DIR=<폴더> 를 주면 실패한 단계 화면을 fail-<단계 번호>.png로 저장 (CI)
// 입력 이미지는 recognizer/tests/fixtures/ 만 쓴다 (책 이미지는 저장소에 넣지 않음).
const {chromium} = require("playwright")
const fs = require("fs")
const path = require("path")
const assert = require("assert/strict")

const BASE = process.argv[2] || "http://localhost:8080/"
const SHOTS = process.argv[3] || null
const FIX = path.join(__dirname, "../../recognizer/tests/fixtures")
const expected = JSON.parse(fs.readFileSync(path.join(FIX, "expected.json"), "utf8"))
const b64 = (name) => fs.readFileSync(path.join(FIX, name)).toString("base64")

const results = []
let onFail = null   // 환경 변수 E2E_FAIL_DIR가 있으면 실패한 단계의 화면을 그 폴더에 저장 (CI artifact용)
let currentStep = ""   // 콘솔 오류·경고가 어느 단계에서 났는지 함께 남김
async function step(name, fn) {
    currentStep = name
    try {
        await fn()
        results.push(["PASS", name])
        console.log("PASS", name)
    } catch (e) {
        results.push(["FAIL", name])
        console.log("FAIL", name, "\n  ", e.message.split("\n").slice(0, 6).join("\n   "))
        if (onFail) await onFail(results.length).catch(() => {})
    }
}

;(async () => {
    const browser = await chromium.launch()
    const page = await browser.newPage({viewport: {width: 1200, height: 1000}, deviceScaleFactor: SHOTS ? 2 : 1})
    const consoleProblems = []
    page.on("console", m => {
        // 일부러 올린 판 없는 이미지의 422 응답은 브라우저가 콘솔에 남김 → 그것만 제외
        if (["error", "warning"].includes(m.type()) && !/status of 422/.test(m.text())) consoleProblems.push(`[${currentStep}] ${m.text()}`)
    })
    page.on("pageerror", e => consoleProblems.push(`[${currentStep}] ${e.message}`))
    const FAIL_DIR = process.env.E2E_FAIL_DIR
    if (FAIL_DIR) {
        fs.mkdirSync(FAIL_DIR, {recursive: true})
        onFail = (n) => page.screenshot({path: path.join(FAIL_DIR, `fail-${String(n).padStart(2, "0")}.png`), fullPage: true})
    }
    await page.goto(BASE)
    await page.waitForSelector("#board rect[data-square=e4]")

    const fen = () => page.inputValue("#fen")
    const placement = async () => (await fen()).split(" ")[0]
    const checks = () => page.$$eval("#checks li", lis => lis.map(l => l.className + ": " + l.textContent))
    const squareBox = (sq) => page.locator(`#board rect[data-square=${sq}]`).boundingBox()
    const clickSquare = async (sq) => {
        await page.locator(`#board rect[data-square=${sq}]`).scrollIntoViewIfNeeded()   // 아래 버튼을 누르며 스크롤됐을 수 있음
        const b = await squareBox(sq)
        await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2)
    }
    const tool = (t) => page.click(`#palette button[data-tool=${t}]`)
    const pieceAt = (sq) => page.evaluate((sq) =>
        document.querySelector(`#board g[data-square=${sq}]`)?.getAttribute("data-piece") || null, sq)
    // 판 그리기는 비동기(애니메이션 큐) → 기대한 기물이 그려질 때까지 기다림
    const expectPiece = async (sq, want) => {
        try {
            await page.waitForFunction(([sq, want]) =>
                (document.querySelector(`#board g[data-square=${sq}]`)?.getAttribute("data-piece") || null) === want,
                [sq, want], {timeout: 3000})
        } catch {
            assert.equal(await pieceAt(sq), want, `${sq}의 기물`)
        }
    }
    const upload = async (name) => {
        await page.setInputFiles("#imageFile", path.join(FIX, name))
        await page.waitForFunction(() => !document.querySelector("#recogStatus").classList.contains("busy"))
    }
    // 브라우저 안에서 이미지를 합성해 붙여넣기(Ctrl+V와 같은 paste 이벤트)로 올린다
    const pasteComposed = async (parts, edits = []) => {
        await page.evaluate(async ({parts, edits}) => {
            const imgs = await Promise.all(parts.map(p => new Promise(res => {
                const i = new Image()
                i.onload = () => res(i)
                i.src = "data:image/png;base64," + p
            })))
            const c = document.createElement("canvas")
            c.width = imgs.reduce((w, i) => w + i.width + 40, 40)
            c.height = Math.max(...imgs.map(i => i.height)) + 40
            const ctx = c.getContext("2d")
            ctx.fillStyle = "#fff"
            ctx.fillRect(0, 0, c.width, c.height)
            let x = 40
            for (const i of imgs) { ctx.drawImage(i, x, 20); x += i.width + 40 }
            for (const e of edits) ctx.drawImage(c, e.sx, e.sy, e.s, e.s, e.dx, e.dy, e.s, e.s)   // 칸 덮어쓰기
            const blob = await new Promise(res => c.toBlob(res, "image/png"))
            const dt = new DataTransfer()
            dt.items.add(new File([blob], "pasted.png", {type: "image/png"}))
            document.dispatchEvent(new ClipboardEvent("paste", {clipboardData: dt, bubbles: true}))
        }, {parts, edits})
        await page.waitForFunction(() => document.querySelector("#recogStatus").textContent !== ""
            && !document.querySelector("#recogStatus").classList.contains("busy"))
    }

    await step("초기 화면: 편집 모드, 팔레트 14개, 풀이 중 버튼 숨김", async () => {
        assert.equal(await page.locator("#palette button").count(), 14)
        assert.equal(await page.isVisible("#importSection"), true)
        assert.equal(await page.isVisible("#backToEdit"), false)
        assert.equal(await page.isVisible("#retry"), false)
    })

    await step("파일 업로드(흑 시점 사이트 화면) → 배치·방향·원본 미리보기", async () => {
        await upload("ui_page_black.png")
        assert.equal(await placement(), expected["ui_page_black.png"].placement)
        assert.equal(await page.isVisible("#boardPicker"), false, "판 하나면 목록 없음")
        assert.equal(await page.isVisible("#cropBox"), true)
        // 흑이 아래: a1 칸이 오른쪽 위
        const a1 = await squareBox("a1"), h8 = await squareBox("h8")
        assert.ok(a1.y < h8.y && a1.x > h8.x)
        assert.match(await page.textContent("#orientationLabel"), /아래쪽: 흑/)
        assert.match(await page.textContent("#recogStatus"), /불러왔습니다/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-1-loaded.png"), fullPage: true})
    })

    await step("차례는 비어 있고, 안 고르면 풀이 시작 막힘", async () => {
        assert.equal(await page.isChecked("input[name=turn][value=w]"), false)
        assert.equal(await page.isChecked("input[name=turn][value=b]"), false)
        assert.ok((await checks()).some(c => c.startsWith("error") && c.includes("차례")))
        await page.click("#apply")
        assert.equal(await page.isVisible("#setupError"), true)
        assert.match(await page.textContent("#setupError"), /차례/)
        assert.equal(await page.evaluate(() => document.body.classList.contains("solving")), false)
    })

    await step("캐슬링: 킹·룩이 제자리인 백만 고를 수 있음", async () => {
        // r1b2rk1/…/R3K2R: 백 e1·a1·h1 제자리, 흑 킹은 g8
        assert.equal(await page.isEnabled("input[name=castle][value=K]"), true)
        assert.equal(await page.isEnabled("input[name=castle][value=Q]"), true)
        assert.equal(await page.isEnabled("input[name=castle][value=k]"), false)
        assert.equal(await page.isEnabled("input[name=castle][value=q]"), false)
    })

    await step("기물 수정: 놓기 → 같은 기물 다시 누르면 지움 → 색 바꾸기 → 지우개", async () => {
        const before = await placement()
        await tool("wn"); await clickSquare("e4")
        await expectPiece("e4", "wn")
        assert.equal((await placement()).split("/")[4], "1bPPN3")
        await clickSquare("e4")
        await expectPiece("e4", null)
        await tool("toggle"); await clickSquare("d4")
        await expectPiece("d4", "bp")
        assert.equal((await placement()).split("/")[4], "1bPp4")
        await clickSquare("d4")
        await expectPiece("d4", "wp")
        await tool("erase"); await clickSquare("b4")
        assert.equal((await placement()).split("/")[4], "2PP4")
        await tool("bb"); await clickSquare("b4")
        assert.equal(await placement(), before)
    })

    await step("판 뒤집기: 배치 180° 회전, 화면 그림은 그대로", async () => {
        const before = await placement()
        const bottomRightBefore = await page.evaluate(() => {
            const rects = [...document.querySelectorAll("#board rect[data-square]")]
            const br = rects.reduce((a, r) => (+r.getAttribute("x") + +r.getAttribute("y") > +a.getAttribute("x") + +a.getAttribute("y") ? r : a))
            return br.getAttribute("data-square")
        })
        const pieceBefore = await pieceAt(bottomRightBefore)
        await page.click("#flipBoard")
        await page.waitForFunction(() => /아래쪽: 백/.test(document.querySelector("#orientationLabel").textContent))
        const after = await placement()
        assert.equal(after, before.split("/").reverse().map(r => [...r].reverse().join("")).join("/"))
        const a1 = await squareBox("a1"), h8 = await squareBox("h8")
        assert.ok(a1.y > h8.y && a1.x < h8.x, "백이 아래")
        await expectPiece("h1", pieceBefore)
        await page.click("#flipBoard")
        await page.waitForFunction(() => /아래쪽: 흑/.test(document.querySelector("#orientationLabel").textContent))
        assert.equal(await placement(), before)
    })

    await step("차례·캐슬링 입력 → 풀이 시작 → 수 두기 → 채점", async () => {
        await page.check("input[name=turn][value=w]")
        await page.check("input[name=castle][value=K]")
        await page.selectOption("#goal", "BEST")
        assert.equal(await fen(), expected["ui_page_black.png"].placement + " w K - 0 1")
        assert.equal((await checks()).filter(c => c.startsWith("error")).length, 0)
        await page.click("#apply")
        await page.waitForFunction(() => /차례입니다/.test(document.querySelector("#status").textContent))
        assert.equal(await page.isVisible("#importSection"), false)
        assert.equal(await page.isVisible("#backToEdit"), true)
        assert.equal(await page.isDisabled("#fen"), true)
        // 백 차례 → 백이 아래로. c4xd5 (클릭 두 번)
        await clickSquare("c4"); await clickSquare("d5")
        await page.waitForSelector("#result:not([hidden]) .verdict:not(:empty)", {timeout: 20000})
        const verdict = await page.textContent("#verdict")
        assert.match(verdict, /CORRECT|ACCEPTED|WRONG/, verdict)
        assert.equal(await page.locator("#moveList li").count(), 1)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-2-solving.png"), fullPage: true})
    })

    await step("판 수정으로 돌아가기 → 시작 포지션·편집 도구 복원", async () => {
        await page.click("#backToEdit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
        assert.equal(await fen(), expected["ui_page_black.png"].placement + " w K - 0 1")
        assert.equal(await page.isVisible("#palette"), true)
        assert.equal(await page.isVisible("#result"), false)
        assert.equal(await page.isEnabled("#fen"), true)
        await tool("wq"); await clickSquare("h4")
        await expectPiece("h4", "wq")
    })

    await step("uncertain 칸 강조 (gen_007 f5) → 고치면 강조 해제", async () => {
        await upload("gen_007_chess-club_200_s0.75_jpg70_white.jpg")
        assert.equal(await placement(), expected["gen_007_chess-club_200_s0.75_jpg70_white.jpg"].placement)
        const marks = await page.$$eval("#board .marker-uncertain, #board .marker-uncertain-frame", m => m.length)
        assert.equal(marks, 2)
        const f5 = await squareBox("f5")
        const mark = await page.locator("#board .marker-uncertain").boundingBox()
        assert.ok(Math.abs(mark.x - f5.x) < 2 && Math.abs(mark.y - f5.y) < 2, "f5에 표시")
        assert.ok((await checks()).some(c => c.startsWith("uncertain") && c.includes("f5")))
        if (SHOTS) await page.locator("#board").screenshot({path: path.join(SHOTS, "recognize-3-uncertain.png")})
        await tool("toggle"); await clickSquare("f5"); await clickSquare("f5")
        assert.equal(await page.$$eval("#board .marker-uncertain", m => m.length), 0)
        assert.ok(!(await checks()).some(c => c.startsWith("uncertain")))
    })

    await step("붙여넣기: 판 2개 페이지 → 목록에서 고르기", async () => {
        const names = ["gen_020_green_640_s0.75_black.png", "gen_092_black-and-white_200_black.png"]
        await pasteComposed(names.map(b64))
        assert.equal(await page.isVisible("#boardPicker"), true)
        assert.equal(await page.locator("#boardList button").count(), 2)
        assert.equal(await placement(), expected[names[0]].placement)
        assert.equal(await page.getAttribute("#boardList button[data-index='0']", "aria-pressed"), "true")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-4-multi.png"), fullPage: true})
        await page.click("#boardList button[data-index='1']")
        await page.waitForFunction(() => /판 2개 중 2번째/.test(document.querySelector("#recogStatus").textContent))
        assert.equal(await placement(), expected[names[1]].placement)
        assert.match(await page.textContent("#recogStatus"), /판 2개 중 2번째/)
        assert.match(await page.textContent("#orientationLabel"), /아래쪽: 흑/)
    })

    await step("책 페이지(합성): 판 옆 ● → 흑, ● 없는 판은 백으로 미리 고름 + '이미지에서 읽음' 표시", async () => {
        // book_synth_turn.png: 합성 책 판 3개, 가운데 판만 오른쪽 8랭크 옆에 ● (recognizer/tools/make_book_turn_fixture.py)
        await upload("book_synth_turn.png")
        assert.equal(await page.locator("#boardList button").count(), 3)
        const labels = await page.$$eval("#boardList button span", s => s.map(x => x.textContent))
        assert.deepEqual(labels.map(l => l.includes("●흑")), [false, true, false], labels.join(" | "))
        assert.deepEqual(labels.map(l => / 백/.test(l)), [true, false, true], labels.join(" | "))
        // 1번째 판(● 확실히 없음): 백 차례로 미리 고르고 자동임을 보여 줌 (사용자 결정: ● 없음 = 백)
        assert.equal(await page.isChecked("input[name=turn][value=w]"), true)
        assert.equal(await page.isChecked("input[name=turn][value=b]"), false)
        assert.equal(await page.isVisible("#turnAuto"), true)
        const c1 = await checks()
        assert.ok(c1.some(x => x.startsWith("auto") && x.includes("백으로")), c1.join(" | "))
        assert.equal(c1.filter(x => x.startsWith("error")).length, 0, c1.join(" | "))
        assert.match(await page.textContent("#recogStatus"), /● 표시가 없어 백 차례/)
        // 2번째 판(●): 흑 차례로 미리 고르고 자동임을 보여 줌
        await page.click("#boardList button[data-index='1']")
        await page.waitForFunction(() => /판 3개 중 2번째/.test(document.querySelector("#recogStatus").textContent))
        assert.equal(await placement(), "6k1/5ppp/8/8/8/8/5PPP/3R2K1")
        assert.equal(await page.isChecked("input[name=turn][value=b]"), true)
        assert.equal(await fen(), "6k1/5ppp/8/8/8/8/5PPP/3R2K1 b - - 0 1")
        assert.equal(await page.isVisible("#turnAuto"), true)
        assert.match(await page.textContent("#turnAuto"), /이미지에서 읽음/)
        const c = await checks()
        assert.ok(c.some(x => x.startsWith("auto") && x.includes("●")), c.join(" | "))
        assert.equal(c.filter(x => x.startsWith("error")).length, 0, c.join(" | "))
        assert.match(await page.textContent("#recogStatus"), /● 표시로 흑 차례/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-6-turn-marker.png"), fullPage: true})
        // 3번째 판(● 없음): 다시 백
        await page.click("#boardList button[data-index='2']")
        await page.waitForFunction(() => /판 3개 중 3번째/.test(document.querySelector("#recogStatus").textContent))
        assert.equal(await page.isChecked("input[name=turn][value=b]"), false)
        assert.equal(await page.isChecked("input[name=turn][value=w]"), true)
        assert.equal(await page.isVisible("#turnAuto"), true)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-7-turn-white.png"), fullPage: true})
    })

    await step("자동으로 고른 차례: 바꾸면 표시 사라짐, 판 뒤집기면 비움, 되돌리기로 복원, 흑 차례로 풀이", async () => {
        await page.click("#boardList button[data-index='1']")
        await page.waitForFunction(() => /판 3개 중 2번째/.test(document.querySelector("#recogStatus").textContent))
        await page.check("input[name=turn][value=w]")
        assert.equal(await page.isVisible("#turnAuto"), false)
        assert.ok(!(await checks()).some(x => x.startsWith("auto")))
        assert.equal(await fen(), "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1")
        await page.click("#resetRecog")
        await page.waitForFunction(() => !document.querySelector("#turnAuto").hidden)
        assert.equal(await page.isChecked("input[name=turn][value=b]"), true)
        // 방향을 바꾸면 ●의 뜻(위쪽 = 흑 진영)이 불확실 → 차례를 비워 다시 고르게
        await page.click("#flipBoard")
        await page.waitForFunction(() => /아래쪽: 흑/.test(document.querySelector("#orientationLabel").textContent))
        assert.equal(await page.isChecked("input[name=turn][value=b]"), false)
        assert.equal(await page.isChecked("input[name=turn][value=w]"), false)
        assert.equal(await page.isVisible("#turnAuto"), false)
        assert.ok((await checks()).some(c => c.startsWith("error") && c.includes("차례")))
        await page.click("#resetRecog")
        await page.waitForFunction(() => !document.querySelector("#turnAuto").hidden)
        assert.match(await page.textContent("#orientationLabel"), /아래쪽: 백/)
        await page.selectOption("#goal", "BEST")
        await page.click("#apply")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        await page.click("#backToEdit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
        assert.equal(await page.isChecked("input[name=turn][value=b]"), true)
    })

    await step("인식 경고(킹 개수) 표시 → 풀이 막힘 → 고치면 풀이 가능", async () => {
        // ui_page_mobile(판 x24 y152 크기372)의 g8 흑 킹 칸을 같은 색 빈 칸 e8로 덮음 → 흑 킹 0개
        const cell = 372 / 8, ox = 40 + 24, oy = 20 + 152
        await pasteComposed([b64("ui_page_mobile.png")],
            [{sx: ox + 4 * cell, sy: oy, s: cell, dx: ox + 6 * cell, dy: oy}])
        assert.equal(await placement(), "8/5ppp/8/8/8/8/1Q3PPP/3R2K1")
        const c = await checks()
        assert.ok(c.some(x => x.startsWith("error") && x.includes("인식 결과: 검은 킹이 0개입니다")), c.join(" | "))
        await page.check("input[name=turn][value=w]")
        await page.click("#apply")
        assert.match(await page.textContent("#setupError"), /검은 킹이 0개/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-5-warning.png"), fullPage: true})
        await tool("bk"); await clickSquare("g8")
        assert.equal(await placement(), "6k1/5ppp/8/8/8/8/1Q3PPP/3R2K1")
        assert.equal((await checks()).filter(x => x.startsWith("error")).length, 0)
        await page.selectOption("#goal", "MATE")
        await page.fill("#mateIn", "1")
        await page.click("#apply")
        await page.waitForFunction(() => /차례입니다/.test(document.querySelector("#status").textContent))
        await clickSquare("d1"); await clickSquare("d8")
        await page.waitForFunction(() => /CORRECT/.test(document.querySelector("#verdict").textContent), null, {timeout: 20000})
        await page.click("#backToEdit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
    })

    await step("FEN 검사: 차례 아닌 쪽 체크, 앙파상 칸 오류", async () => {
        await page.fill("#fen", "4k3/8/8/8/8/8/8/4RK2 w - - 0 1")   // 흑 킹이 체크인데 백 차례
        assert.ok((await checks()).some(x => x.includes("차례가 아닌 쪽(흑)이 체크")))
        await expectPiece("e1", "wr")
        await page.fill("#fen", "4k3/8/8/8/8/8/8/R3K3 w - e6 0 1")
        assert.ok((await checks()).some(x => x.includes("앙파상 칸 e6")))
        await page.fill("#fen", "4k3/8/8/3pP3/8/8/8/R3K3 w - d6 0 1")
        assert.equal((await checks()).filter(x => x.startsWith("error")).length, 0)
    })

    await step("풀이 중 불법 수 거부: 체크 칸으로 킹, 자기 기물 잡기, 핀 걸린 기물, 폰 뒤로 → 합법수만 받음", async () => {
        // 백 킹 e1, 흑 룩 d8(d파일)·e7(e2 비숍을 킹에 핀), 백 폰 f2. 백 킹의 합법수는 f1뿐
        await page.fill("#fen", "3rk3/4r3/8/8/8/8/4BP2/R3K3 w - - 0 1")
        await page.check("input[name=turn][value=w]")
        await page.selectOption("#goal", "BEST")
        const start = await fen()
        await page.click("#apply")
        await page.waitForFunction(() => /차례입니다/.test(document.querySelector("#status").textContent))
        const drag = async (from, to) => {
            const a = await squareBox(from), b = await squareBox(to)
            await page.mouse.move(a.x + a.width / 2, a.y + a.height / 2)
            await page.mouse.down()
            await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2, {steps: 5})
            await page.mouse.up()
        }
        const legalMarks = async (sq) => {
            const a = await squareBox(sq)
            await page.mouse.move(a.x + a.width / 2, a.y + a.height / 2)
            await page.mouse.down()
            const marks = await page.$$eval("#board .marker-dot, #board .marker-bevel", m => m.length)
            await page.mouse.up()
            return marks
        }
        assert.equal(await legalMarks("e1"), 1, "킹 e1: f1만 표시")   // d1·d2는 룩 d8이 공격, e2·f2는 자기 기물
        assert.equal(await legalMarks("e2"), 0, "핀 걸린 비숍 e2: 표시 없음")
        for (const [from, to, why] of [["e1", "d1", "체크 칸으로 킹"], ["e1", "d2", "체크 칸으로 킹"], ["a1", "e1", "자기 킹 잡기"],
                                       ["e1", "f2", "자기 폰 잡기"], ["e2", "d3", "핀 걸린 비숍"], ["f2", "f1", "폰 뒤로"]]) {
            await drag(from, to)
            await page.waitForTimeout(300)
            assert.equal(await page.locator("#moveList li").count(), 0, `${why} ${from}-${to}가 받아짐`)
            await expectPiece(from, from === "e1" ? "wk" : from === "a1" ? "wr" : from === "e2" ? "wb" : "wp")
        }
        assert.equal(await pieceAt("d1"), null)
        assert.equal(await page.inputValue("#fen"), start)
        // 합법수는 받음
        await drag("e1", "f1")
        await page.waitForFunction(() => document.querySelectorAll("#moveList li").length === 1)
        await page.waitForSelector("#result:not([hidden]) .verdict:not(:empty)", {timeout: 20000})
        await page.click("#backToEdit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
    })

    await step("작은 책 판(칸 12px): 인식 안내(풀이 막지 않음) + 판 목록 ⚠", async () => {
        // book_synth_turn.png를 0.5배로 줄여 붙여넣기 → 책 판 칸 12px < 14px (DECISIONS "작은 책 판 안내")
        await page.evaluate(async (b64png) => {
            const img = await new Promise(res => { const i = new Image(); i.onload = () => res(i); i.src = "data:image/png;base64," + b64png })
            const c = document.createElement("canvas")
            c.width = Math.round(img.width / 2); c.height = Math.round(img.height / 2)
            const ctx = c.getContext("2d")
            ctx.imageSmoothingQuality = "high"
            ctx.drawImage(img, 0, 0, c.width, c.height)
            const blob = await new Promise(res => c.toBlob(res, "image/png"))
            const dt = new DataTransfer()
            dt.items.add(new File([blob], "small.png", {type: "image/png"}))
            document.dispatchEvent(new ClipboardEvent("paste", {clipboardData: dt, bubbles: true}))
        }, b64("book_synth_turn.png"))
        await page.waitForFunction(() => /판 3개 중/.test(document.querySelector("#recogStatus").textContent)
            && !document.querySelector("#recogStatus").classList.contains("busy"))
        const labels = await page.$$eval("#boardList button span", s => s.map(x => x.textContent))
        assert.ok(labels.every(l => l.includes("⚠")), labels.join(" | "))
        const c = await checks()
        const notice = c.filter(x => x.startsWith("warn") && x.includes("인식 안내: 판이 작습니다"))
        assert.equal(notice.length, 1, c.join(" | "))
        assert.ok(!c.some(x => x.startsWith("error") && x.includes("판이 작습니다")), "안내는 오류(풀이 막음)가 아님")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recognize-8-small-book.png"), fullPage: true})
    })

    await step("판 없는 이미지 → BOARD_NOT_FOUND 안내, 기존 판 유지", async () => {
        const before = await fen()
        await upload("partial_board.png")
        assert.match(await page.textContent("#recogStatus"), /체스판을 찾지 못했습니다.*BOARD_NOT_FOUND/)
        assert.equal(await page.getAttribute("#recogStatus", "class"), "recog-status error")
        assert.equal(await fen(), before)
    })

    // ---------- 테마 연습 (Lichess 퍼즐) ----------
    // 무작위 API를 고정 퍼즐로 바꿔(같은 서버의 GET /api/puzzles/{id}) 결과를 정해 둔다. 마지막 단계는 실제 무작위.
    // PRACTICE: puzzles/fork.json의 4IENT(레이팅 862) — Lichess 정답 Ne7+ Kf8 Nxc8: 내 수 2개(정답 수순 끝까지).
    //   Ne7+ CORRECT(FORK). alt cxd3은 기물(+3)은 얻지만 둔 뒤 평가 -2.75 / 최선 +5.00 → WRONG (DECISIONS "WIN_MATERIAL 평가 붕괴", 2026-12-09.
    //   그 전에는 득실만 봐서 ACCEPTED였음). 4IENT의 합법수 26개 중 결과 OK는 Ne7+뿐 (VERIFICATION)
    const PRACTICE = {theme: "FORK", id: "4IENT", alt: "c2d3"}
    let practiceData = null, randomQuery = null
    const solveSquares = (uci) => [uci.slice(0, 2), uci.slice(2, 4)]
    const pieceOnFen = (f, sq) => {   // FEN 배치에서 칸의 기물 → "wn" 형식
        const rows = f.split(" ")[0].split("/").map(r => r.replace(/\d/g, d => ".".repeat(Number(d))))
        const ch = rows[8 - Number(sq[1])]["abcdefgh".indexOf(sq[0])]
        return (ch === ch.toUpperCase() ? "w" : "b") + ch.toLowerCase()
    }
    const waitPracticeReady = () => page.waitForFunction(() => /연습 전술/.test(document.querySelector("#status").textContent))
    const waitVerdict = (n) => page.waitForFunction((n) => document.querySelectorAll("#moveList .badge:not(.pending)").length === n,
        n, {timeout: 20000})
    let editFenBefore = null

    await step("테마 연습: 새 퍼즐 → 상대 첫 수 자동, 편집 폼 숨김", async () => {
        editFenBefore = await fen()
        await page.route("**/api/puzzles/random?*", async (route) => {
            randomQuery = new URL(route.request().url()).searchParams
            const res = await route.fetch({url: new URL(`api/puzzles/${PRACTICE.id}?theme=${PRACTICE.theme}`, BASE).href})
            practiceData = await res.json()
            await route.fulfill({response: res})
        })
        await page.selectOption("#practiceTheme", PRACTICE.theme)
        await page.selectOption("#practiceLevel", "0-1199")
        await page.click("#practiceNew")
        await waitPracticeReady()
        assert.equal(randomQuery.get("theme"), "FORK")
        assert.equal(randomQuery.get("minRating"), "0")
        assert.equal(randomQuery.get("maxRating"), "1199")
        assert.equal(await page.evaluate(() => document.body.classList.contains("practice")), true)
        assert.equal(await page.isVisible("#setup"), false, "연습 중 편집 폼 숨김")
        assert.equal(await page.isVisible("#practiceExit"), true)
        assert.match(await page.textContent("#practiceDetails"), new RegExp(`Lichess ${PRACTICE.id} · 레이팅 ${practiceData.rating}`))
        assert.match(await page.textContent("#practiceDetails"), /포크 \(FORK\)/)
        // 상대 첫 수가 판에 둬짐: 출발 칸 비고 도착 칸에 기물
        const [from, to] = solveSquares(practiceData.opponentFirstMove)
        // 이동 칸에는 테두리 표시(marker)도 g[data-square]로 생기므로 기물 g만 본다
        await page.waitForFunction(([from, to, want]) => !document.querySelector(`#board g[data-piece][data-square=${from}]`)
            && document.querySelector(`#board g[data-piece][data-square=${to}]`)?.getAttribute("data-piece") === want,
            [from, to, pieceOnFen(practiceData.fen, from)], {timeout: 3000})
        assert.match(await page.textContent("#status"), /상대 수: .+ 차례 — 목표: 기물 이득, 연습 전술: 포크/)
        assert.equal(await page.isVisible("#practiceSolution"), false, "풀기 전에는 정답 숨김")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "practice-1-start.png"), fullPage: true})
    })

    const waitPieceOn = (sq, want) => page.waitForFunction(([sq, want]) =>
        document.querySelector(`#board g[data-piece][data-square=${sq}]`)?.getAttribute("data-piece") === want, [sq, want], {timeout: 5000})

    await step("테마 연습: Lichess 정답 수순 끝까지(첫 수 CORRECT → Lichess 응수 → 둘째 수) → Lichess 정답 수순·링크", async () => {
        assert.equal(practiceData.solution.length, 3)
        assert.match(await page.textContent("#status"), /남은 내 수 2/)
        for (const sq of solveSquares(practiceData.solution[0])) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.match(await page.textContent("#details"), /감지된 전술.*FORK/s)
        assert.equal(await page.isVisible("#practiceSolution"), false, "수순이 남아 있으면 정답 숨김")
        // 상대 응수(Lichess 수순 Kf8)가 판에 둬지고 다음 내 수 차례
        await waitPieceOn(practiceData.solution[1].slice(2, 4), "bk")
        await page.waitForFunction(() => /남은 내 수 1/.test(document.querySelector("#status").textContent))
        for (const sq of solveSquares(practiceData.solution[2])) await clickSquare(sq)
        await waitVerdict(2)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        await page.waitForFunction(() => /퍼즐 완료/.test(document.querySelector("#status").textContent))
        assert.equal(await page.isVisible("#practiceSolution"), true)
        assert.ok((await page.textContent("#practiceSolutionMoves")).trim().length > 0)
        assert.equal(await page.getAttribute("#practicePuzzleLink", "href"), `https://lichess.org/training/${PRACTICE.id}`)
        assert.equal(await page.getAttribute("#practiceGameLink", "href"), practiceData.gameUrl)
        assert.equal(await page.isDisabled("#practiceReveal"), true)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "practice-2-correct.png"), fullPage: true})
    })

    await step("테마 연습: 다시 풀기 → 기물은 얻지만 형세가 무너지는 수 → WRONG, 퍼즐 종료·정답 수순", async () => {
        await page.click("#practiceRetry")
        await waitPracticeReady()
        assert.equal(await page.locator("#moveList li").count(), 0)
        assert.equal(await page.isVisible("#practiceSolution"), false)
        for (const sq of solveSquares(PRACTICE.alt)) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /WRONG/)
        assert.match(await page.textContent("#feedback"), /기물은 얻지만\(\+3\) 그 뒤 형세가 크게 나빠집니다.*최선수: Ne7\+/)
        await page.waitForFunction(() => /퍼즐 종료/.test(document.querySelector("#status").textContent))
        assert.equal(await page.isVisible("#practiceSolution"), true, "WRONG으로 끝나면 정답 수순 표시")
    })

    await step("테마 연습: 정답 보기 → 판 수정으로 → 연습 전 편집 상태 그대로, 출처 표기, 실제 무작위 퍼즐", async () => {
        await page.click("#practiceRetry")
        await waitPracticeReady()
        await page.click("#practiceReveal")
        assert.equal(await page.isVisible("#practiceSolution"), true)
        assert.match(await page.textContent("#status"), /정답 수순을 표시/)
        await page.click("#practiceExit")
        await page.waitForFunction(() => !document.body.classList.contains("solving") && !document.body.classList.contains("practice"))
        assert.equal(await page.isVisible("#setup"), true)
        assert.equal(await page.isVisible("#palette"), true)
        assert.equal(await page.isEnabled("#fen"), true)
        assert.equal(await fen(), editFenBefore, "편집 중이던 FEN 그대로")
        assert.equal(await placement(), editFenBefore.split(" ")[0])
        assert.match(await page.textContent("footer"), /Lichess 퍼즐 DB.*CC0/)
        // 실제 무작위 (고정 해제): 고급 2000~ 핀
        await page.unroute("**/api/puzzles/random?*")
        await page.selectOption("#practiceTheme", "PIN")
        await page.selectOption("#practiceLevel", "2000-")
        const [res] = await Promise.all([page.waitForResponse(r => r.url().includes("/api/puzzles/random")), page.click("#practiceNew")])
        const p = await res.json()
        assert.equal(p.theme, "PIN")
        assert.ok(p.rating >= 2000, "rating " + p.rating)
        await waitPracticeReady()
        assert.match(await page.textContent("#practiceDetails"), new RegExp(`Lichess ${p.id} · 레이팅 ${p.rating}`))
        await page.click("#practiceExit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
        assert.equal(await fen(), editFenBefore)
    })

    // ---------- 메이트 연습 (Lichess mateIn1~4, DECISIONS "메이트 연습 모드") ----------
    // MATE_PRACTICE: puzzles/mate.json의 4Lt5I(레이팅 1120, mateIn2) — Lichess 정답 Ne7+ Qxe7 Qxh7#. 채점 theme 없이 goal=MATE
    const MATE_PRACTICE = {id: "4Lt5I", mateIn: 2}
    let mateData = null, mateQuery = null
    const waitMateReady = () => page.waitForFunction(() => /목표: \d수 메이트\./.test(document.querySelector("#status").textContent))

    await step("메이트 연습: 메이트 고르면 '몇 수' 선택 → 새 퍼즐(theme 없음) → 정답 수순 끝까지 → 체크메이트·퍼즐 완료", async () => {
        assert.equal(await page.isVisible("#practiceMateIn"), false, "전술 연습에서는 '몇 수' 숨김")
        await page.selectOption("#practiceTheme", "MATE")
        assert.equal(await page.isVisible("#practiceMateIn"), true)
        await page.route("**/api/puzzles/random?*", async (route) => {
            mateQuery = new URL(route.request().url()).searchParams
            const res = await route.fetch({url: new URL(`api/puzzles/${MATE_PRACTICE.id}?theme=MATE`, BASE).href})
            mateData = await res.json()
            await route.fulfill({response: res})
        })
        const grades = []
        page.on("request", r => { if (r.url().endsWith("/api/grade")) grades.push(JSON.parse(r.postData())) })
        await page.selectOption("#practiceLevel", "0-1199")
        await page.selectOption("#practiceMateIn", String(MATE_PRACTICE.mateIn))
        await page.click("#practiceNew")
        await waitMateReady()
        assert.equal(mateQuery.get("theme"), "MATE")
        assert.equal(mateQuery.get("mateIn"), "2")
        assert.equal(mateQuery.get("maxRating"), "1199")
        assert.equal(mateData.kind, "MATE")
        assert.equal(mateData.theme, null)
        assert.equal(mateData.solution.length, 3)
        const details = await page.textContent("#practiceDetails")
        assert.match(details, new RegExp(`Lichess ${MATE_PRACTICE.id} · 레이팅 ${mateData.rating}`))
        assert.match(details, /연습메이트 · 2수/)
        assert.doesNotMatch(details, /연습 전술/)
        const status = await page.textContent("#status")
        assert.match(status, /목표: 2수 메이트\. 한 수를 두세요\./)
        assert.doesNotMatch(status, /연습 전술|undefined|null/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "practice-mate-1-start.png"), fullPage: true})
        // 첫 수: goal=MATE·mateIn 2, theme 없음
        for (const sq of solveSquares(mateData.solution[0])) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.deepEqual([grades[0].goal, grades[0].mateIn, grades[0].theme, grades[0].movesLeft], ["MATE", 2, undefined, undefined])
        // Lichess 응수 뒤 둘째 수 (1수 이내 메이트)
        await page.waitForFunction(() => /2번째 수를 두세요 \(1수 이내 메이트\)/.test(document.querySelector("#status").textContent))
        await waitPieceOn(mateData.solution[1].slice(2, 4), "bq")
        assert.equal(await page.isVisible("#practiceSolution"), false)
        for (const sq of solveSquares(mateData.solution[2])) await clickSquare(sq)
        await waitVerdict(2)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.deepEqual([grades[1].goal, grades[1].mateIn, grades[1].theme], ["MATE", 1, undefined])
        assert.doesNotMatch(await page.textContent("#details"), /감지된 전술/, "메이트 연습은 감지된 전술 숨김")
        await page.waitForFunction(() => /2수 만에 메이트했습니다/.test(document.querySelector("#status").textContent))
        assert.equal(await page.isVisible("#practiceSolution"), true)
        assert.equal(await page.getAttribute("#practicePuzzleLink", "href"), `https://lichess.org/training/${MATE_PRACTICE.id}`)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "practice-mate-2-checkmate.png"), fullPage: true})
        await page.unroute("**/api/puzzles/random?*")
        await page.click("#practiceExit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
        assert.equal(await fen(), editFenBefore)
        await page.selectOption("#practiceTheme", "FORK")
        assert.equal(await page.isVisible("#practiceMateIn"), false)
    })

    // ---------- 대국 분석 ----------
    // 판에 그려진 기물 → FEN 배치 (움직임이 끝난 뒤의 기물만: data-square가 붙은 g[data-piece])
    const placementOnBoard = () => page.evaluate(() => {
        const at = {}
        document.querySelectorAll("#board g[data-piece][data-square]").forEach(g => at[g.getAttribute("data-square")] = g.getAttribute("data-piece"))
        const rows = []
        for (let r = 8; r >= 1; r--) {
            let row = "", empty = 0
            for (const f of "abcdefgh") {
                const p = at[f + r]
                if (!p) { empty++; continue }
                row += (empty || "") + (p[0] === "w" ? p[1].toUpperCase() : p[1])
                empty = 0
            }
            rows.push(row + (empty || ""))
        }
        return rows.join("/")
    })
    // 판 그림은 조금 뒤에 바뀌므로(그리기 대기열) 기대한 배치가 될 때까지 기다린다
    const waitPlacement = async (want, why) => {
        let got
        for (let i = 0; i < 40; i++) {
            got = await placementOnBoard()
            if (got === want) return
            await page.waitForTimeout(50)
        }
        assert.equal(got, want, why)
    }
    // 대국 목록(GET /api/games)은 가짜 응답(외부 사이트에 의존하지 않게), 분석(POST /api/review)은 실제 서버·Stockfish
    const REVIEW_PGN = `[White "Rival"]\n[Black "Tester"]\n[Result "1-0"]\n\n1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7# 1-0`
    let gamesQuery = null
    // 대국을 열면 복기(엔진 가림)부터 나온다 → 건너뛰고 전체 분석으로
    const skipRecap = async () => {
        await page.waitForSelector("#recap:not([hidden]) #recapSkip")
        await page.click("#recapSkip")
        await page.waitForFunction(() => document.body.classList.contains("reviewing") && !document.body.classList.contains("recapping"), null, {timeout: 90000})
    }
    await step("대국 분석: 아이디로 불러오기 → 목록에서 고르기 → 진행률 → 결과(요약·충고·그래프·수순)", async () => {
        await page.route("**/api/games?*", async (route) => {
            gamesQuery = new URL(route.request().url()).searchParams
            await route.fulfill({json: {platform: "CHESSCOM", username: "Tester", games: [
                {id: "1", url: "https://www.chess.com/game/live/1", white: "Rival", black: "Tester", whiteRating: 1500,
                    blackRating: 1490, result: "1-0", speed: "blitz", playedAt: "2026-12-11T03:18:25Z", userColor: "black", pgn: REVIEW_PGN},
                {id: "2", url: "https://www.chess.com/game/live/2", white: "Tester", black: "Other", whiteRating: 1492,
                    blackRating: 1510, result: "0-1", speed: "rapid", playedAt: "2026-12-10T03:18:25Z", userColor: "white", pgn: "1. f3 e5 2. g4 Qh4# 0-1"},
            ]}})
        })
        await page.click("#reviewLoad")
        assert.match(await page.textContent("#reviewStatus"), /아이디를 입력/)
        await page.selectOption("#reviewPlatform", "CHESSCOM")
        await page.fill("#reviewUser", "Tester")
        await page.click("#reviewLoad")
        await page.waitForSelector("#reviewGames button")
        assert.deepEqual([gamesQuery.get("platform"), gamesQuery.get("username")], ["CHESSCOM", "Tester"])
        const items = await page.$$eval("#reviewGames button", bs => bs.map(b => b.textContent))
        assert.equal(items.length, 2)
        assert.match(items[0], /Rival \(1500\) – Tester \(1490\)/)
        assert.match(items[0], /1-0 · blitz · 2026-12-11 · 내가 흑/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-1-games.png"), fullPage: true})
        await page.click("#reviewGames button")
        await skipRecap()
        assert.equal(await page.evaluate(() => document.body.classList.contains("reviewing")), true)
        assert.equal(await page.isVisible("#setup"), false, "분석 중에는 편집 폼 숨김")
        assert.equal(await page.isVisible("#practice"), false)
        assert.match(await page.textContent("#reviewGameTitle"), /Rival \(1500\) – Tester \(1490\) · 1-0/)
        assert.equal(await page.getAttribute("#reviewGameTitle a", "href"), "https://www.chess.com/game/live/1")
        // 내가 흑인 대국 → 흑 쪽 요약·흑 시점 판
        assert.equal(await page.getAttribute("#reviewSideBlack", "aria-pressed"), "true")
        assert.match(await page.textContent("#reviewSummary"), /3수/)
        assert.match(await page.textContent("#reviewSummary"), /블런더 1/)
        assert.match(await page.textContent("#reviewAdvice"), /메이트를 허용한 수가 1번/)
        assert.match(await page.textContent("#reviewAdvice"), /3… Nf6/)
        // 판 전체 총평 (흑): 줄곧 밀린 판 + 최선수 일치율
        const overview = await page.$$eval("#reviewOverview li", ls => ls.map(l => l.className + "|" + l.textContent))
        assert.ok(overview.some(t => /^bad\|아쉬움줄곧 밀린 판입니다.*처음으로 크게 기운 수는 3… Nf6입니다/.test(t)), overview.join("\n"))
        assert.ok(overview.some(t => /^info\|참고둔 3수 중 \d수\(\d+%\)가 엔진 최선수와 같았습니다/.test(t)), overview.join("\n"))
        assert.equal(await page.locator("#reviewMoves button").count(), 7)
        assert.equal(await page.textContent("#reviewMoves button.blunder .san"), "Nf6??")
        assert.equal(await page.locator("#reviewGraph svg .g-mark.blunder").count(), 1)
        await waitPlacement("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR", "시작 포지션부터")
    })

    await step("대국 분석: 다음 실수 → 이유·추천 수·판 표시, 방향키·그래프·수순 눌러 이동, 백/흑 전환", async () => {
        await page.click("#reviewNextError")
        await page.waitForFunction(() => /Nf6/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.match(await page.textContent("#reviewMoveTitle"), /3… Nf6\?\? 블런더/)
        assert.equal(await page.textContent("#reviewReasons"), "이 수 뒤에 상대가 Qxf7#부터 1수 안에 메이트시킬 수 있습니다.")
        assert.match(await page.textContent("#reviewLines"), /상대의 응수\s*Qxf7#/)
        assert.match(await page.textContent("#reviewLines"), /추천 수순/)
        assert.match(await page.textContent("#status"), /흑의 블런더: 3… Nf6\?\?/)
        await waitPlacement("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "3… Nf6 뒤 포지션")
        // 둔 수(g8→f6)는 빨강, 추천 수는 초록
        const marked = (cls) => page.$$eval(`#board .markers .${cls}`, ms => ms.map(m => m.parentElement.getAttribute("data-square")).sort())
        assert.deepEqual(await marked("marker-review-bad"), ["f6", "g8"])
        assert.equal((await marked("marker-review-best")).length, 2)
        assert.equal(await page.isVisible("#reviewLegend"), true)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-2-blunder.png"), fullPage: true})
        // 화살표: 추천 수(초록)·상대의 최선 응수(주황)
        const arrows = (cls) => page.locator(`#board .arrow.arrow-review-${cls}`).count()
        assert.deepEqual([await arrows("best"), await arrows("reply"), await arrows("line")], [1, 1, 0])

        // 수순을 누르면 그 포지션이 판에 놓이고, Esc·"대국으로 돌아가기"로 돌아온다 (대국에서의 위치는 그대로)
        const reviewed = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR"
        await page.click("#reviewLines dd:last-child .line-move")
        await waitPlacement("r1bqkb1r/pppp1Qpp/2n2n2/4p3/2B1P3/8/PPPP1PPP/RNB1K1NR", "상대의 응수 Qxf7#")
        assert.match(await page.textContent("#reviewLineText"), /상대의 응수 1\/1 — Qxf7#/)
        assert.match(await page.textContent("#reviewMoveTitle"), /3… Nf6/)
        await page.waitForFunction(() => document.querySelectorAll("#board .arrow.arrow-review-line").length === 1)
        await page.keyboard.press("Escape")
        await waitPlacement(reviewed, "Esc로 대국 포지션")
        assert.equal(await page.isVisible("#reviewLineBar"), false)
        const best = page.locator("#reviewLines dd").nth(2)
        const count = await best.locator(".line-move").count()
        assert.ok(count >= 3, "추천 수순 길이")
        await best.locator(".line-play").click()          // 재생: 1수 → 2수 …
        await page.waitForFunction(() => /추천 수순 2\//.test(document.querySelector("#reviewLineText").textContent))
        await page.keyboard.press("ArrowLeft")            // 재생을 멈추고 수순 안에서 앞으로
        assert.match(await page.textContent("#reviewLineText"), /추천 수순 1\//)
        await page.waitForTimeout(1300)
        assert.match(await page.textContent("#reviewLineText"), /추천 수순 1\//, "재생이 멈춤")
        await page.click("#reviewLineBack")
        await waitPlacement(reviewed, "대국으로 돌아가기")
        await page.waitForFunction(() => document.querySelectorAll("#board .arrow.arrow-review-best").length === 1)

        await page.keyboard.press("ArrowRight")
        await page.waitForFunction(() => /Qxf7#/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.equal(await page.isDisabled("#reviewNext"), true, "마지막 수")
        // 좋은 수: 메이트를 찾은 4. Qxf7# — 제목·설명·수순 목록(!)·그래프(▲)
        assert.match(await page.textContent("#reviewMoveTitle"), /4\. Qxf7#! 좋은 수/)
        assert.equal(await page.textContent("#reviewReasons"), "메이트를 찾았습니다.")
        assert.match(await page.textContent("#status"), /백의 좋은 수: 4\. Qxf7#!/)
        assert.equal(await page.textContent("#reviewMoves button.good .san"), "Qxf7#!")
        assert.equal(await page.locator("#reviewGraph svg .g-mark.good").count(), 1)
        assert.equal(await page.isVisible("#reviewSolve"), false, "좋은 수에는 '다시 풀어 보기' 없음")
        assert.deepEqual(await marked("marker-review-bad"), [])
        await page.keyboard.press("Home")
        await page.waitForFunction(() => /시작 포지션/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.equal(await page.isDisabled("#reviewPrev"), true)
        await page.click("#reviewMoves button[data-ply='3']")
        await page.waitForFunction(() => /2\. Bc4/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.equal(await page.getAttribute("#reviewMoves button[data-ply='3']", "aria-current"), "true")
        // 그래프: 올리면 그 수의 승률, 누르면 이동
        const g = await page.locator("#reviewGraph svg").boundingBox()
        await page.mouse.move(g.x + g.width - 10, g.y + g.height / 2)
        assert.match(await page.textContent("#reviewTip"), /4\. Qxf7#! 좋은 수 · 백 승률 100% \(M1\)/)
        await page.mouse.click(g.x + g.width - 10, g.y + g.height / 2)
        await page.waitForFunction(() => /Qxf7#/.test(document.querySelector("#reviewMoveTitle").textContent))
        // 백 쪽: 실수 없음 → "다음 실수" 꺼짐, 판은 백 시점
        await page.click("#reviewSideWhite")
        await page.waitForFunction(() => /눈에 띄는 실수가 없습니다/.test(document.querySelector("#reviewAdvice").textContent))
        // 백의 총평: 줄곧 주도 + 좋았던 수(메이트 발견), 예시를 누르면 그 수로
        const whiteOverview = await page.textContent("#reviewOverview")
        assert.match(whiteOverview, /처음부터 끝까지 주도한 판입니다/)
        assert.match(whiteOverview, /좋았던 수 1개: 메이트 발견 1\./)
        await page.keyboard.press("Home")
        await page.click("#reviewOverview li.good .examples button")
        await page.waitForFunction(() => /4\. Qxf7#!/.test(document.querySelector("#reviewMoveTitle").textContent))
        await page.waitForFunction(() => document.querySelector("#reviewNextError").disabled)
        assert.match(await page.textContent("#reviewSummary"), /4수/)
        await page.click("#reviewSideBlack")
        await page.waitForFunction(() => !document.querySelector("#reviewNextError").disabled)
    })

    await step("대국 분석: 충고의 '연습하기' → 테마 연습으로, 분석 끝내기 → 편집 상태 그대로, PGN 붙여넣기", async () => {
        await page.click("#reviewAdvice .practice-link")
        await page.waitForFunction(() => document.body.classList.contains("practice"))
        assert.equal(await page.inputValue("#practiceTheme"), "MATE")
        assert.equal(await page.evaluate(() => document.body.classList.contains("reviewing")), false)
        assert.equal(await page.isVisible("#reviewResult"), false)
        assert.equal(await page.isVisible("#reviewDetail"), false)
        assert.match(await page.textContent("#practiceDetails"), /메이트/)
        await page.waitForFunction(() => /한 수를 두세요/.test(document.querySelector("#status").textContent))
        await page.click("#practiceExit")
        await page.waitForFunction(() => !document.body.classList.contains("solving"))
        assert.equal(await fen(), editFenBefore)
        assert.equal(await page.locator("#reviewGames button").count(), 2, "불러온 목록은 남음")
        await page.selectOption("#practiceTheme", "FORK")

        // PGN 붙여넣기: 읽을 수 없는 글 → 안내, 같은 대국 → 같은 결과(서버가 같은 작업을 돌려줌)
        await page.click("#reviewPgnBox summary")
        await page.fill("#reviewPgn", "1. e4 e5 2. Ke3")
        await page.click("#reviewPgnStart")
        await page.waitForFunction(() => /PGN을 읽을 수 없습니다/.test(document.querySelector("#reviewStatus").textContent))
        assert.equal(await page.isVisible("#reviewResult"), false)
        await page.fill("#reviewPgn", "1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7#")
        await page.click("#reviewPgnStart")
        await skipRecap()
        assert.match(await page.textContent("#reviewGameTitle"), /백 – 흑/)
        assert.equal(await page.getAttribute("#reviewSideWhite", "aria-pressed"), "true", "누구 대국인지 모르면 백부터")
        assert.equal(await page.textContent("#reviewMoves button.blunder .san"), "Nf6??")
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        assert.equal(await page.isVisible("#setup"), true)
        assert.equal(await fen(), editFenBefore)
        await waitPlacement(editFenBefore.split(" ")[0], "판도 편집하던 배치로")
        assert.equal(await page.locator("#board .markers .marker-review-bad").count(), 0)
    })

    await step("대국 분석: 불러온 판 모두 분석 → 여러 판 요약(되풀이된 실수·대국별 표) → 예시 눌러 그 대국 그 수로", async () => {
        assert.match(await page.textContent("#reviewAll"), /불러온 2판 모두 분석/)
        // 여러 판은 기본이 빠른 분석: 요청에 quick=true (한 판을 고를 때는 보통 분석)
        assert.equal(await page.isChecked("#reviewQuick"), true)
        const reviewPosts = []
        const onPost = r => { if (r.method() === "POST" && r.url().endsWith("/api/review")) reviewPosts.push(JSON.parse(r.postData())) }
        page.on("request", onPost)
        await page.click("#reviewAll")
        await page.waitForSelector("#reviewStats:not([hidden])", {timeout: 60000})
        page.off("request", onPost)
        // 1번째 판은 앞에서 보통 분석으로 봤지만, 빠른 분석은 따로 요청한다
        assert.deepEqual(reviewPosts.map(p => p.quick), [true, true])
        assert.match(await page.textContent("#reviewStatsTitle"), /Tester의 최근 2판 요약 \(Chess\.com · 빠른 분석\)/)
        const totals = await page.textContent("#reviewStatsTotals")
        assert.match(totals, /5수 \(2판\)/)            // 흑으로 3수 + 백으로 2수 (상대 수는 세지 않음)
        // 블런더 2개(3… Nf6, 2. g4)는 분명. 2번째 판의 1. f3는 경계선(빠른 분석: 부정확, 보통 분석: 실수)이라 기대하지 않음
        assert.match(totals, /블런더 2/)
        assert.match(totals, /실수·블런더 1\.[05]개/)
        // 두 판 모두 메이트를 허용 → 한 유형으로 묶임, 예시는 어느 판인지 함께
        const advice = await page.textContent("#reviewStatsAdvice li")
        assert.match(advice, /메이트를 허용한 수가 2번/)
        assert.deepEqual(await page.$$eval("#reviewStatsAdvice li:first-child .examples button", bs => bs.map(b => b.textContent)),
            ["1번째 판 3… Nf6", "2번째 판 2. g4"])
        const rows = await page.$$eval("#reviewStatsGames tbody tr", trs => trs.map(tr => [...tr.cells].map(c => c.textContent)))
        assert.equal(rows.length, 2)
        assert.deepEqual([rows[0][0], rows[0][1], rows[0][4]], ["1. 흑 vs Rival", "패", "1"])
        assert.deepEqual([rows[1][0], rows[1][1], rows[1][4]], ["2. 백 vs Other", "패", "1"])
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-3-stats.png"), fullPage: true})

        await page.click("#reviewStatsAdvice li:first-child .examples button:nth-of-type(2)")
        await page.waitForFunction(() => /2\. g4\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.match(await page.textContent("#reviewGameTitle"), /Tester \(1492\) – Other \(1510\).*빠른 분석 결과/)
        assert.equal(await page.getAttribute("#reviewSideWhite", "aria-pressed"), "true")
        assert.equal(await page.isVisible("#reviewStats"), false)
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        assert.equal(await page.isVisible("#reviewStats"), true, "요약은 남음")
        await page.click("#reviewStatsGames tbody tr:first-child button")
        await page.waitForFunction(() => /시작 포지션/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.match(await page.textContent("#reviewGameTitle"), /Rival \(1500\) – Tester \(1490\)/)
    })

    await step("대국 분석: 실수한 수 직전 포지션 다시 풀기 → 채점 → 다시 풀기 → 분석으로 돌아가면 그 수 그대로", async () => {
        // 서버가 추천한 수(같은 대국은 같은 작업을 돌려줌)를 판에서 둔다
        const st = await page.evaluate(async () => (await fetch("api/review", {method: "POST", headers: {"Content-Type": "application/json"},
            body: JSON.stringify({fen: "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", moves: ["e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6", "h5f7"]})})).json())
        assert.equal(st.status, "DONE")
        const best = st.result.moves[5].bestUci
        assert.equal(await page.isVisible("#reviewSolve"), false, "실수가 아닌 수에서는 숨김")
        await page.click("#reviewNextError")
        await page.waitForFunction(() => /Nf6/.test(document.querySelector("#reviewMoveTitle").textContent))
        await page.click("#reviewSolve")
        await page.waitForFunction(() => document.body.classList.contains("review-solve"))
        assert.match(await page.textContent("#reviewSolveText"), /3… Nf6 직전 포지션 \(흑 차례\)\. 대국에서는 Nf6\?\?를 뒀습니다/)
        assert.equal(await page.isVisible("#setup"), false)
        assert.equal(await page.isVisible("#practice"), false)
        assert.equal(await page.isVisible("#reviewResult"), false)
        await waitPlacement("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "Nf6을 두기 전 포지션")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        for (const sq of solveSquares(best)) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.match(await page.textContent("#status"), /분석으로 돌아가기/)
        await page.click("#reviewSolveRetry")
        await page.waitForFunction(() => document.querySelectorAll("#moveList li").length === 0)
        await waitPlacement("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "다시 풀기")
        // 대국에서 둔 수를 그대로 두면 오답
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        for (const sq of ["g8", "f6"]) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /WRONG/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-4-solve.png"), fullPage: true})
        await page.click("#reviewSolveBack")
        await page.waitForFunction(() => document.body.classList.contains("reviewing"))
        await page.waitForFunction(() => /3… Nf6\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        await waitPlacement("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "돌아오면 그 수 뒤 포지션")
        assert.equal(await page.isVisible("#reviewSolveBox"), false)
        assert.equal(await page.isVisible("#result"), false)
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        assert.equal(await fen(), editFenBefore)
        await page.unroute("**/api/games?*")
    })

    await step("대국 분석: 긴 대국에서 수를 넘겨도 페이지가 내려가지 않음 (수순 목록 안에서만 스크롤)", async () => {
        // 수순 목록이 화면 아래로 넘어가는 낮은 창 — 예전에는 수를 넘길 때마다 페이지가 목록 쪽으로 끌려 내려갔음
        await page.setViewportSize({width: 1200, height: 600})
        await page.fill("#reviewPgn", "1. e4 e5 2. Nf3 d6 3. d4 Bg4 4. dxe5 Bxf3 5. Qxf3 dxe5 6. Bc4 Nf6 7. Qb3 Qe7 8. Nc3 c6 9. Bg5 b5 "
            + "10. Nxb5 cxb5 11. Bxb5+ Nbd7 12. O-O-O Rd8 13. Rxd7 Rxd7 14. Rd1 Qe6 15. Bxd7+ Nxd7 16. Qb8+ Nxb8 17. Rd8#")
        await page.click("#reviewPgnStart")
        await skipRecap()
        await page.evaluate(() => window.scrollTo(0, 0))
        for (let i = 0; i < 33; i++) await page.keyboard.press("ArrowRight")
        await page.waitForFunction(() => /17\. Rd8#/.test(document.querySelector("#reviewMoveTitle").textContent))
        const pos = await page.evaluate(() => {
            const list = document.querySelector("#reviewMoves"), cur = list.querySelector("button[aria-current=true]")
            const l = list.getBoundingClientRect(), c = cur.getBoundingClientRect()
            return {scrollY: window.scrollY, listScroll: list.scrollTop, inList: c.top >= l.top - 1 && c.bottom <= l.bottom + 1,
                belowFold: c.bottom > window.innerHeight}
        })
        assert.equal(pos.scrollY, 0, "페이지는 그대로")
        assert.ok(pos.listScroll > 0, "목록 안에서는 스크롤됨")
        assert.equal(pos.inList, true, "현재 수가 목록 안에 보임")
        assert.equal(pos.belowFold, true, "현재 수가 화면 아래에 있어도 페이지를 끌어내리지 않음")
        for (let i = 0; i < 33; i++) await page.keyboard.press("ArrowLeft")
        await page.waitForFunction(() => /시작 포지션/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.deepEqual(await page.evaluate(() => [window.scrollY, document.querySelector("#reviewMoves").scrollTop]), [0, 0])
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        await page.setViewportSize({width: 1200, height: 1000})
    })

    await step("대국 분석: 마무리 연습 — 이기던 포지션에서 Stockfish를 상대로 우세 지키기 (안전한 수 정답·응수 이어짐, 스테일메이트는 오답)", async () => {
        // 퀸 하나 더 많은 끝내기를 스테일메이트로 비긴 대국
        await page.fill("#reviewPgn", '[SetUp "1"]\n[FEN "7k/8/8/8/8/8/6Q1/6K1 w - - 0 1"]\n\n1. Qg6 1/2-1/2')
        await page.click("#reviewPgnStart")
        await skipRecap()
        assert.equal(await page.isVisible("#reviewConvert"), false, "시작 포지션에서는 숨김")
        await page.click("#reviewNextError")
        await page.waitForFunction(() => /1\. Qg6\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        assert.match(await page.textContent("#reviewReasons"), /스테일메이트/)
        assert.equal(await page.isVisible("#reviewConvert"), true, "이기던 포지션에서 흔들린 수 → 마무리 연습")
        const grades = []
        const onGrade = r => { if (r.url().endsWith("/api/grade")) grades.push(JSON.parse(r.postData())) }
        page.on("request", onGrade)
        await page.click("#reviewConvert")
        await page.waitForFunction(() => document.body.classList.contains("review-solve"))
        assert.match(await page.textContent("#reviewSolveText"), /마무리 연습 — 1\. Qg6 직전 포지션 \(백 차례, 기대 승률 100%\)/)
        await page.waitForFunction(() => /6수 동안 우세를 지키세요/.test(document.querySelector("#status").textContent))
        await waitPlacement("7k/8/8/8/8/8/6Q1/6K1", "스테일메이트 수를 두기 전 포지션")
        // 안전한 수(최선수가 아니어도 됨): 정답 + Stockfish 응수 → 다음 수로 이어짐
        for (const sq of ["g1", "f2"]) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.deepEqual([grades[0].goal, grades[0].movesLeft], ["CONVERT", 6])
        assert.match(await page.textContent("#details"), /우세 지키기/)
        await page.waitForFunction(() => /상대 응수: .* 2번째 수를 두세요 \(남은 내 수 5\)/.test(document.querySelector("#status").textContent))
        assert.match(await page.textContent("#moveList li"), /상대 K/)
        // 다시 풀기 → 대국에서 둔 스테일메이트 수 → 오답, 연습 끝
        await page.click("#reviewSolveRetry")
        await page.waitForFunction(() => document.querySelectorAll("#moveList li").length === 0)
        await page.waitForFunction(() => /6수 동안 우세를 지키세요/.test(document.querySelector("#status").textContent))
        for (const sq of ["g2", "g6"]) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /WRONG/)
        assert.match(await page.textContent("#feedback"), /우세가 크게 줄었습니다 \(기대 승률 100% → 50%\)/)
        page.off("request", onGrade)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-5-convert.png"), fullPage: true})
        await page.click("#reviewSolveBack")
        await page.waitForFunction(() => document.body.classList.contains("reviewing"))
        await page.waitForFunction(() => /1\. Qg6\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
    })

    await step("대국 분석: 먼저 맞혀 보기 — 답 가림 → 내 수 맞혀 보기 → 상대의 위협 찾기(상대 기물로, 판은 내 쪽) → 답 보기, 껐다 켜도 기억", async () => {
        await page.fill("#reviewPgn", "1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7#")
        await page.click("#reviewPgnStart")
        await skipRecap()
        await page.click("#reviewSideBlack")
        await page.check("#reviewGuess")
        await page.click("#reviewNextError")
        await page.waitForFunction(() => /3… Nf6\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        // 답(이유·추천 수·초록 표시)은 가리고, 둔 수(빨강)와 판정만
        assert.match(await page.textContent("#reviewReasons"), /답을 가렸습니다.*상대가 노리던 수도/)
        assert.equal(await page.textContent("#reviewLines"), "")
        assert.equal(await page.locator("#board .markers .marker-review-best").count(), 0)
        assert.ok(await page.locator("#board .markers .marker-review-bad").count() > 0)
        assert.equal(await page.isVisible("#reviewSolve"), false)
        assert.equal(await page.isVisible("#reviewGuessStart"), true)
        assert.equal(await page.isVisible("#reviewReveal"), true)
        // 새로 열어도 켜 둔 것을 기억 (브라우저 저장소)
        assert.equal(await page.evaluate(() => localStorage.getItem("chess-puzzle.guessFirst")), "1")

        // 1단계: 내 수 맞혀 보기 — 대국에서 둔 수는 알려 주지 않음
        await page.click("#reviewGuessStart")
        await page.waitForFunction(() => document.body.classList.contains("review-solve"))
        const ask = await page.textContent("#reviewSolveText")
        assert.match(ask, /1\/2 · 먼저 맞혀 보기 — 3… 흑 차례/)
        assert.doesNotMatch(ask, /Nf6/)
        assert.equal(await page.textContent("#reviewSolveBack"), "답 보기")
        assert.equal(await page.isVisible("#reviewSolveNext"), false)
        await waitPlacement("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "Nf6을 두기 전 포지션")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        for (const sq of ["g8", "f6"]) await clickSquare(sq)   // 대국과 같은 수
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /WRONG/)
        assert.match(await page.textContent("#status"), /대국에서 둔 Nf6와 같은 수입니다.*다음: 상대의 위협 찾기/)
        assert.equal(await page.isVisible("#reviewSolveNext"), true)

        // 2단계: 상대의 위협 찾기 — Nf6 뒤 포지션, 백(상대) 기물을 두고, 판은 흑 쪽에서 봄
        await page.click("#reviewSolveNext")
        await page.waitForFunction(() => /2\/2 · 상대의 위협 찾기 — 대국에서는 Nf6\?\?를 뒀습니다/.test(document.querySelector("#reviewSolveText").textContent))
        await waitPlacement("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR", "Nf6 뒤 포지션")
        await page.waitForFunction(() => /백\(상대\) 차례 — 상대가 노리는 수/.test(document.querySelector("#status").textContent))
        const [a1, h8] = [await squareBox("a1"), await squareBox("h8")]
        assert.ok(a1.y < h8.y, "흑 쪽에서 본 판 (a1이 위)")
        assert.equal(await page.isVisible("#reviewSolveNext"), false)
        for (const sq of ["h5", "f7"]) await clickSquare(sq)
        await waitVerdict(1)
        assert.match(await page.textContent("#verdict"), /CORRECT/)
        assert.match(await page.textContent("#status"), /상대가 노리던 수는 Qxf7#였습니다\. "답 보기"/)
        assert.equal(await page.isVisible("#reviewSolveNext"), false)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "review-6-threat.png"), fullPage: true})

        // 답 보기 → 그 수의 이유·추천 수가 펼쳐진 채로
        await page.click("#reviewSolveBack")
        await page.waitForFunction(() => document.body.classList.contains("reviewing"))
        await page.waitForFunction(() => /3… Nf6\?\?/.test(document.querySelector("#reviewMoveTitle").textContent))
        await page.waitForFunction(() => /메이트/.test(document.querySelector("#reviewReasons").textContent), null, {timeout: 5000})
        assert.match(await page.textContent("#reviewLines"), /추천 수순/)
        assert.equal(await page.isVisible("#reviewSolve"), true)
        assert.equal(await page.isVisible("#reviewGuessStart"), false)
        await page.waitForFunction(() => document.querySelectorAll("#board .markers .marker-review-best").length > 0)
        // 끄면 바로 모두 보임 (다음 단계들이 기대하는 기본값으로)
        await page.uncheck("#reviewGuess")
        assert.equal(await page.evaluate(() => localStorage.getItem("chess-puzzle.guessFirst")), "0")
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        assert.equal(await fen(), editFenBefore)
    })

    // ---------- 대시보드 "내 기록" + 전략 커리큘럼 ----------
    const profileDoc = () => page.evaluate(async () => (await fetch("api/profile")).json())
    const BOOK_KEY = "https://www.chess.com/game/live/1#6"
    await step("내 기록: 아이디로 갱신 → 점수·감점 내역(합계 일치)·커리큘럼 7단계·오늘 10분·대국 표, 새로 열어도 남음", async () => {
        await page.evaluate(() => fetch("api/profile", {method: "PUT", headers: {"Content-Type": "application/json"}, body: "{}"}))   // 앞선 실행의 기록 지우기
        await page.reload()
        await page.waitForSelector("#board rect[data-square=e4]")
        await page.route("**/api/games?*", route => route.fulfill({json: {platform: "CHESSCOM", username: "Tester", games: [
            {id: "1", url: "https://www.chess.com/game/live/1", white: "Rival", black: "Tester", whiteRating: 1500, blackRating: 1490,
                result: "1-0", speed: "blitz", playedAt: "2026-12-11T03:18:25Z", userColor: "black", pgn: REVIEW_PGN},
            {id: "2", url: "https://www.chess.com/game/live/2", white: "Tester", black: "Other", whiteRating: 1492, blackRating: 1510,
                result: "0-1", speed: "rapid", playedAt: "2026-12-10T03:18:25Z", userColor: "white", pgn: "1. f3 e5 2. g4 Qh4# 0-1"},
        ]}}))
        await page.click("#navDash")
        await page.waitForSelector("#dash:not([hidden])")
        assert.equal(await page.isVisible("#dashEmpty"), true, "기록이 없으면 안내")
        assert.equal(await page.isVisible("main"), false, "내 기록을 보는 동안 판 화면은 숨김")
        await page.click("#dashRefresh")
        assert.match(await page.textContent("#dashStatus"), /아이디를 입력/)
        await page.selectOption("#dashPlatform", "CHESSCOM")
        await page.fill("#dashUser", "Tester")
        await page.click("#dashRefresh")
        await page.waitForSelector("#dashBody:not([hidden])", {timeout: 60000})
        assert.match(await page.textContent("#dashSub"), /Tester · Chess\.com · 최근 2판\(5수\) 기준/)
        // 감점 내역: 1순위는 메이트 허용, 원인별 감점의 합 = 합계 = 100 − 점수
        const ded = await page.$$eval("#dashDeductions .dash-ded", rs => rs.map(r => [r.querySelector(".name").firstChild.textContent, Number(r.querySelector(".pts").textContent.replace("−", ""))]))
        assert.equal(ded[0][0], "메이트 허용")
        const total = Number((await page.textContent(".dash-ded.total .pts")).replace("−", ""))
        assert.ok(Math.abs(ded.reduce((a, d) => a + d[1], 0) - total) < 0.25, `감점 합 ${JSON.stringify(ded)} ≠ 합계 ${total}`)
        const score = Number(await page.textContent("#dashScore"))
        assert.equal(score, Math.max(0, Math.round(100 - total)))
        // 커리큘럼: 7단계, 처음에는 1단계를 읽는 중
        assert.equal(await page.locator("#dashSteps .dash-step").count(), 7)
        assert.match(await page.textContent("#dashSteps .dash-step.study"), /1단계.*안전.*카드 0\/3/)
        // 오늘 10분: 개념 카드 + 내 실수 포지션 + 연습
        const tasks = await page.$$eval("#dashTasks .dash-task", ts => ts.map(t => t.dataset.task + "|" + t.textContent))
        assert.equal(tasks.length, 3)
        assert.match(tasks[0], /^lesson\|개념 카드: 수를 두기 전 세 가지/)
        assert.match(tasks[1], /^positions\|내 실수 포지션 \d개 다시 풀기.*3… Nf6/)
        assert.match(tasks[2], /^drill\|메이트 퍼즐 5개/)
        assert.match(await page.textContent("#dashTodayCount"), /0 \/ 3 완료/)
        // 대국 표: 2판, 결과·한 줄 총평
        const rows = await page.$$eval("#dashGames tbody tr", trs => trs.map(tr => [...tr.cells].map(c => c.textContent)))
        assert.equal(rows.length, 2)
        assert.deepEqual([rows[0][1], rows[0][2], rows[0][7]], ["흑 · Rival", "패", "줄곧 밀린 판"])
        assert.equal(rows[1][1], "백 · Other")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "dash-1.png"), fullPage: true})
        // 새로 열어도 기록이 남아 있음 (서버에 저장)
        await page.reload()
        await page.waitForSelector("#board rect[data-square=e4]")
        await page.click("#navDash")
        await page.waitForSelector("#dashBody:not([hidden])")
        assert.equal(Number(await page.textContent("#dashScore")), score)
        assert.equal(await page.inputValue("#dashUser"), "Tester")
    })

    await step("내 기록: 개념 카드 읽기 → 오늘 1/3·이번 주 1일·카드 1/3, 단계를 눌러 다른 카드 보기", async () => {
        await page.click("#dashTasks .dash-task[data-task=lesson]")
        await page.waitForSelector("#lessonDialog[open]")
        assert.match(await page.textContent("#lessonStep"), /1단계 · 안전 — 상대의 위협부터 · 카드 1 \/ 3/)
        assert.equal(await page.textContent("#lessonTitle"), "수를 두기 전 세 가지")
        assert.match(await page.textContent("#lessonAsk"), /체크·잡는 수·위협/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "dash-2-lesson.png")})
        await page.click("#lessonDone")
        await page.waitForFunction(() => /1 \/ 3 완료/.test(document.querySelector("#dashTodayCount").textContent))
        assert.equal(await page.isVisible("#lessonDialog"), false)
        assert.match(await page.textContent("#dashWeekDays"), /이번 주 1일/)
        assert.match(await page.textContent("#dashSteps .dash-step.study"), /카드 1\/3/)
        assert.match(await page.textContent("#dashTasks .dash-task[data-task=lesson]"), /개념 카드 읽음.*다음 카드: 보호받지 않는 기물.*완료/, "오늘 몫은 완료, 다음 카드를 알려 줌")
        const doc = await profileDoc()
        assert.deepEqual(doc.lessons["1"], ["1a"])
        assert.equal(Object.values(doc.log)[0].lesson, 1)
        // 단계 칩을 누르면 그 단계의 카드 (읽지 않아도 미리 볼 수 있음)
        await page.click("#dashSteps .dash-step:nth-child(6)")
        await page.waitForSelector("#lessonDialog[open]")
        assert.match(await page.textContent("#lessonStep"), /6단계 · 우세 전환/)
        assert.equal(await page.textContent("#lessonTitle"), "앞설 때는 단순하게")
        await page.click("#lessonClose")
        assert.equal((await profileDoc()).lessons["6"], undefined, "닫기만 하면 읽은 것으로 세지 않음")
    })

    await step("내 기록: 오늘 10분의 실수 포지션 → 풀이 화면에서 진행 표시·다음 → 내 기록으로 돌아오면 진행 반영", async () => {
        const editFen = await fen()   // 앞 단계에서 새로 열었으므로 기본 포지션
        await page.click("#dashTasks .dash-task[data-task=positions]")
        await page.waitForFunction(() => document.body.classList.contains("review-solve"), null, {timeout: 60000})
        assert.equal(await page.isVisible("#dash"), false)
        assert.equal(await page.isVisible("#taskBar"), true)
        const need = Number(/내 실수 포지션 1\/(\d)/.exec(await page.textContent("#taskText"))[1])
        assert.ok(need >= 2, "두 판의 블런더 2개 이상")
        // 오늘 10분의 실수 포지션은 맞혀 보기 훈련: 내 수 → 상대의 위협 (메이트를 허용한 실수라 2단계)
        assert.match(await page.textContent("#reviewSolveText"), /1\/2 · 먼저 맞혀 보기 — 3… 흑 차례/, "손실이 가장 큰 실수부터")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        assert.equal(await page.isVisible("#taskNext"), false, "풀기 전에는 '다음' 없음")
        for (const sq of ["g8", "f6"]) await clickSquare(sq)   // 대국에서 둔 수 그대로 → 오답이어도 이어 감
        await waitVerdict(1)
        await page.waitForSelector("#reviewSolveNext:not([hidden])")
        assert.equal(await page.isVisible("#taskNext"), false, "훈련 중간에는 아직 '다음' 없음")
        await page.click("#reviewSolveNext")
        await page.waitForFunction(() => /백\(상대\) 차례/.test(document.querySelector("#status").textContent))
        for (const sq of ["h5", "f7"]) await clickSquare(sq)
        await waitVerdict(1)
        await page.waitForFunction(() => /다음으로 넘어가세요/.test(document.querySelector("#taskText").textContent))
        await page.click("#taskNext")
        await page.waitForFunction(() => /내 실수 포지션 2\//.test(document.querySelector("#taskText").textContent))
        await page.waitForFunction(() => /먼저 맞혀 보기 — 2\. 백 차례/.test(document.querySelector("#reviewSolveText").textContent), null, {timeout: 60000})
        await page.waitForFunction(() => /백 차례입니다/.test(document.querySelector("#status").textContent))
        await waitPlacement("rnbqkbnr/pppp1ppp/8/4p3/8/5P2/PPPPP1PP/RNBQKBNR", "2번째 판의 g4 직전 포지션")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "dash-3-task.png"), fullPage: true})
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        assert.equal(await page.isVisible("#taskBar"), false)
        const positionsTask = await page.textContent("#dashTasks .dash-task[data-task=positions]")
        assert.match(positionsTask, new RegExp(`내 실수 포지션 ${need}개 다시 풀기.*1/${need}`), "한 개 푼 것이 반영 (오늘 몫의 개수는 그대로)")
        assert.doesNotMatch(positionsTask, /3… Nf6/, "푼 포지션은 남은 목록에서 빠짐")
        const doc = await profileDoc()
        // 틀린 실수는 복습장에 들어가 내일 다시 (오늘 할 일에는 아직 안 나옴)
        assert.match(await page.textContent("#dashBookCount"), /오늘 0 · 예정 1 · 익힘 0/)
        assert.equal(await page.locator("#dashTasks .dash-task[data-task=book]").count(), 0)
        assert.equal(doc.book.cards[BOOK_KEY].step, 0)
        assert.equal(Object.values(doc.log)[0].positions, 1)
        assert.deepEqual(doc.solved, ["https://www.chess.com/game/live/1#6"])
        // 판 화면으로 돌아가면 편집하던 상태 그대로
        await page.click("#navMain")
        await page.waitForSelector("#board rect[data-square=e4]")
        assert.equal(await page.evaluate(() => document.body.classList.contains("solving") || document.body.classList.contains("reviewing")), false)
        assert.equal(await fen(), editFen)
        await waitPlacement(editFen.split(" ")[0], "판도 편집하던 배치로")
    })

    await step("내 기록: 대국 표의 '분석 보기' → 그 대국의 분석 화면", async () => {
        await page.click("#navDash")
        await page.waitForSelector("#dashBody:not([hidden])")
        await page.click("#dashGames tbody tr:nth-child(2) button")
        await page.waitForSelector("#reviewResult:not([hidden])", {timeout: 60000})
        assert.equal(await page.isVisible("#dash"), false)
        assert.match(await page.textContent("#reviewGameTitle"), /Tester \(1492\) – Other \(1510\)/)
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        await page.unroute("**/api/games?*")
    })

    await step("복습장 일정: 틀림 → 내일, 맞힘 → 3·7·21일, 미리 맞힘은 그대로, 마지막까지 맞히면 익힘", async () => {
        const out = await page.evaluate(async () => {
            const b = await import("/book.js")
            const book = b.emptyBook()
            const item = {key: "g#6", game: "g", ply: 6, label: "3… Nf6", meta: {pgn: "x"}}
            const log = []
            const go = (passed, today) => {
                const r = b.record(book, item, passed, today)
                log.push([r.kind, book.cards["g#6"]?.due ?? null])
            }
            go(false, "2026-12-31")
            go(true, "2026-12-31")     // 예정일 전
            go(true, "2027-01-01")
            go(true, "2027-01-04")
            go(false, "2027-01-11")    // 도중에 틀리면 처음부터
            go(true, "2027-01-12")
            go(true, "2027-01-15")
            go(true, "2027-01-22")
            go(true, "2027-02-12")
            const mastered = [...book.mastered], games = Object.keys(book.games).length
            go(true, "2027-03-01")
            go(false, "2027-03-01")
            return {log, mastered, games, after: book.mastered.length}
        })
        assert.deepEqual(out.log, [["again", "2027-01-01"], ["early", "2027-01-01"], ["later", "2027-01-04"], ["later", "2027-01-11"], ["again", "2027-01-12"],
            ["later", "2027-01-15"], ["later", "2027-01-22"], ["later", "2027-02-12"], ["mastered", null], ["mastered", null], ["again", "2027-03-02"]])
        assert.deepEqual([out.mastered, out.games, out.after], [["g#6"], 0, 0], "익힌 카드의 대국은 지움, 다시 틀리면 익힘에서 빠짐")
    })

    // 날짜가 된 것처럼 카드의 예정일을 과거로 바꾸고 새로 연다
    const openBookDue = async () => {
        const doc = await profileDoc()
        doc.book.cards[BOOK_KEY].due = "2020-01-01"
        await page.evaluate(d => fetch("api/profile", {method: "PUT", headers: {"Content-Type": "application/json"}, body: JSON.stringify(d)}), doc)
        await page.reload()
        await page.waitForSelector("#board rect[data-square=e4]")
        await page.click("#navDash")
        await page.waitForSelector("#dashBody:not([hidden])")
    }
    const startBook = async () => {
        await page.click("#dashTasks .dash-task[data-task=book]")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent), null, {timeout: 60000})
    }
    const finishThreat = async () => {
        await page.click("#reviewSolveNext")
        await page.waitForFunction(() => /백\(상대\) 차례/.test(document.querySelector("#status").textContent))
        for (const sq of ["h5", "f7"]) await clickSquare(sq)
        await page.waitForFunction(() => /맞힘|틀림/.test(document.querySelector("#taskText").textContent), null, {timeout: 30000})
        return page.textContent("#taskText")
    }

    await step("복습장: 최근 대국이 바뀌어도 날짜가 된 실수가 오늘 할 일에 나오고, 맞히면 3일 뒤", async () => {
        await page.route("**/api/games?*", route => route.fulfill({json: {platform: "CHESSCOM", username: "Tester", games: [
            {id: "3", url: "https://www.chess.com/game/live/3", white: "Tester", black: "Newer", whiteRating: 1492, blackRating: 1510,
                result: "0-1", speed: "rapid", playedAt: "2026-12-20T03:18:25Z", userColor: "white", pgn: "1. f3 e5 2. g4 Qh4# 0-1"}]}}))
        await page.click("#navDash")
        await page.click("#dashRefresh")
        await page.waitForFunction(() => /최근 1판/.test(document.querySelector("#dashSub").textContent), null, {timeout: 60000})
        await page.unroute("**/api/games?*")
        await openBookDue()
        assert.match(await page.textContent("#dashTasks .dash-task[data-task=book]"), /복습 1개.*3… Nf6/)
        assert.match(await page.textContent("#dashBookCount"), /오늘 1 · 예정 0/)
        await page.click(".dash-book summary")
        assert.match(await page.textContent("#dashBook tbody tr"), /오늘3… Nf6Rival1\/40\/1/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "dash-4-book.png"), fullPage: true})
        await startBook()
        for (const sq of ["g7", "g6"]) await clickSquare(sq)
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        assert.match(await finishThreat(), /맞힘: 3일 뒤 다시/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "dash-5-book-task.png"), fullPage: true})
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        assert.match(await page.textContent("#dashTasks .dash-task[data-task=book]"), /복습 1개.*완료/)
        assert.match(await page.textContent("#dashBookCount"), /오늘 0 · 예정 1/)
        assert.equal((await profileDoc()).book.cards[BOOK_KEY].step, 1)
    })

    await step("복습장: 틀린 뒤 '다시 풀기'로 맞혀도 내일 다시, 풀지 않고 답을 봐도 틀림, 빼기", async () => {
        await openBookDue()
        await startBook()
        for (const sq of ["g8", "f6"]) await clickSquare(sq)   // 대국에서 둔 수 그대로
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        await page.click("#reviewSolveRetry")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        for (const sq of ["g7", "g6"]) await clickSquare(sq)
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        assert.match(await finishThreat(), /틀림: 내일/)
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        assert.equal((await profileDoc()).book.cards[BOOK_KEY].step, 0)
        // 1단계를 틀리고 위협 찾기 전에 나가도 틀린 것으로 기록 (추천 수를 이미 봄)
        await openBookDue()
        await startBook()
        for (const sq of ["g8", "f6"]) await clickSquare(sq)
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        assert.match(await page.textContent("#dashBookCount"), /오늘 0 · 예정 1/)
        assert.equal((await profileDoc()).book.cards[BOOK_KEY].step, 0)
        // 손대지 않고 나가면 그대로 오늘 할 일
        await openBookDue()
        await startBook()
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        assert.match(await page.textContent("#dashBookCount"), /오늘 1 · 예정 0/)
        await startBook()
        await page.click("#reviewSolveBack")   // 답 보기
        await page.waitForFunction(() => /틀림: 내일/.test(document.querySelector("#taskText").textContent))
        await page.waitForSelector("#reviewResult:not([hidden])")
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        await page.click(".dash-book summary")
        await page.click("#dashBook tbody button")
        await page.waitForFunction(() => /아직 비어/.test(document.querySelector("#dashBookCount").textContent))
        const doc = await profileDoc()
        assert.deepEqual([doc.book.cards, doc.book.games], [{}, {}])
    })

    // ---------- 복기 (recap.js) ----------
    const RECAP_KEY = "https://www.chess.com/game/live/1"
    const title = (re) => page.waitForFunction(r => new RegExp(r).test(document.querySelector("#reviewMoveTitle").textContent), re)
    const openGame1 = async () => {
        await page.route("**/api/games?*", route => route.fulfill({json: {platform: "CHESSCOM", username: "Tester", games: [
            {id: "1", url: RECAP_KEY, white: "Rival", black: "Tester", whiteRating: 1500, blackRating: 1490,
                result: "1-0", speed: "blitz", playedAt: "2026-12-11T03:18:25Z", userColor: "black", pgn: REVIEW_PGN}]}}))
        await page.click("#navMain")
        await page.selectOption("#reviewPlatform", "CHESSCOM")
        await page.fill("#reviewUser", "Tester")
        await page.click("#reviewLoad")
        await page.waitForSelector("#reviewGames button")
        await page.unroute("**/api/games?*")
        await page.click("#reviewGames button")
        await page.waitForSelector("#recap:not([hidden])")
    }

    // 분석을 끝내고 편집하던 판이 다 그려질 때까지 (그리는 도중에 "내 기록"으로 숨기면 판 라이브러리가 경고를 남김)
    const exitReview = async () => {
        await page.click("#reviewExit")
        await page.waitForFunction(() => !document.body.classList.contains("reviewing"))
        await waitPlacement(await placement(), "편집하던 배치로")
    }

    await step("복기: 엔진 판정을 가리고 내 수 찍기 → 엔진과 비교(알아챔·사각지대) → 새로 열어도 이어서", async () => {
        await openGame1()
        await page.waitForSelector("#recapCompare")
        for (const sel of ["#reviewGraphBox", "#reviewAdvice", "#reviewOverview", "#reviewSummary", "#reviewNextError", "#reviewSideWhite"])
            assert.equal(await page.isVisible(sel), false, `${sel} 숨김`)
        assert.equal(await page.locator("#reviewMoves button.blunder, #reviewMoves button.good").count(), 0, "수순에 판정 표시 없음")
        assert.doesNotMatch(await page.textContent("#reviewMoves"), /[?!]/)
        await page.click("#reviewMoves button[data-ply='3']")
        await title("2\\. Bc4")
        assert.equal(await page.isDisabled("#recapPick"), true, "상대 수는 찍을 수 없음")
        assert.equal(await page.textContent("#reviewReasons") + await page.textContent("#reviewLines"), "")
        await page.click("#reviewMoves button[data-ply='4']")
        await title("2… Nc6")
        await page.click("#recapPick")
        await page.fill("#recapPicks input", "e5 폰을 지키려고")
        await page.click("#reviewMoves button[data-ply='2']")
        await title("1… e5")
        await page.click("#recapPick")
        assert.equal(await page.locator("#recapPicks li").count(), 2)
        await page.click("#recapPick")   // 다시 누르면 빠짐
        assert.equal(await page.locator("#recapPicks li").count(), 1)
        assert.equal(await page.inputValue("#recapPicks input"), "e5 폰을 지키려고")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-1-pick.png"), fullPage: true})
        await page.waitForTimeout(200)
        assert.deepEqual((await profileDoc()).recaps[RECAP_KEY].picks.map(p => [p.ply, p.thought]), [[4, "e5 폰을 지키려고"]])
        await page.click("#recapCompare")
        await page.waitForSelector("#recapCompareList", {timeout: 60000})
        const rows = await page.$$eval("#recapCompareList li", ls => ls.map(l => l.className + "|" + l.textContent))
        assert.match(rows[0], /^blind\|3… Nf6사각지대블런더, 잃은 승률 [\d.]+%p$/)
        assert.match(rows[1], /^other\|2… Nc6/)
        assert.equal(rows.length, 2)
        // 핵심 장면으로 가도 답은 아직 가려져 있음
        await page.click("#recapCompareList li:first-child button")
        await title("3… Nf6")
        assert.match(await page.textContent("#reviewReasons"), /다시 둬 본 뒤/)
        assert.equal(await page.locator("#board .markers .marker-review-best").count(), 0)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-2-compare.png"), fullPage: true})
        await page.waitForTimeout(200)
        await page.reload()
        await page.waitForSelector("#board rect[data-square=e4]")
        await openGame1()
        await page.waitForSelector("#recapCompareList", {timeout: 60000})
    })

    await step("복기: 왜 뒀는지 적기 → 다시 둬 보기·위협 찾기 → 이해됨·원인·다짐 → 고칠 것 하나 → 저장", async () => {
        await page.click("#recapStart")
        await page.waitForSelector("#recapThought")
        await title("3… Nf6")
        await page.fill("#recapThought", "퀸을 쫓으려고")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-3-why.png"), fullPage: true})
        await page.click("#recapDrill")
        await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
        for (const sq of ["g8", "f6"]) await clickSquare(sq)
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        await page.click("#reviewSolveNext")
        await page.waitForFunction(() => /백\(상대\) 차례/.test(document.querySelector("#status").textContent))
        for (const sq of ["h5", "f7"]) await clickSquare(sq)
        await waitVerdict(1)
        await page.click("#reviewSolveBack")
        await page.waitForSelector("#recapYes")
        assert.match(await page.textContent("#recap"), /그때 생각: 퀸을 쫓으려고/)
        assert.match(await page.textContent("#reviewReasons"), /메이트/)
        assert.equal(await page.isDisabled("#recapNext"), true)
        await page.click("#recapYes")
        assert.equal(await page.isDisabled("#recapNext"), true, "원인을 골라야 다음으로")
        await page.click("#recapCauses button:nth-child(5)")
        assert.match(await page.inputValue("#recapHow"), /유리할 때도/)
        await page.click("#recapCauses button:nth-child(1)")
        assert.match(await page.inputValue("#recapHow"), /체크·잡는 수·위협/, "원인을 바꾸면 제안 문장도 바뀜")
        await page.fill("#recapHow", "퀸이 나오면 f7부터 본다")
        await page.click("#recapCauses button:nth-child(2)")
        assert.equal(await page.inputValue("#recapHow"), "퀸이 나오면 f7부터 본다", "직접 쓴 문장은 그대로")
        await page.click("#recapCauses button:nth-child(1)")
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-4-answer.png"), fullPage: true})
        await page.click("#recapNext")
        await page.waitForSelector("#recapDone")
        assert.match(await page.textContent("#recapFocus"), /퀸이 나오면 f7부터 본다/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-5-finish.png"), fullPage: true})
        await page.click("#recapDone")
        await page.waitForFunction(() => /이 판의 복기/.test(document.querySelector("#recap").textContent))
        await page.waitForTimeout(200)
        const doc = await profileDoc()
        const {scenes, done} = doc.recaps[RECAP_KEY]
        assert.equal(done, true)
        assert.deepEqual(scenes.map(s => [s.ply, s.picked, s.thought, s.passed, s.understood, s.cause, s.how]),
            [[6, false, "퀸을 쫓으려고", false, true, "MISSED_REPLY", "퀸이 나오면 f7부터 본다"]])
        assert.equal(doc.focus.text, "퀸이 나오면 f7부터 본다")
        const c = doc.book.cards[BOOK_KEY]
        assert.deepEqual([c.step, c.full], [0, true], "틀린 장면은 복습장에 (내일 다시)")
        // 전체 분석: 그 수에 내가 적은 것이 함께 보이고, 다시 열 수 있음
        await page.click("#recapSkip")
        await page.waitForFunction(() => !document.body.classList.contains("recapping"))
        assert.equal(await page.isVisible("#reviewGraphBox"), true)
        await page.click("#reviewNextError")
        await title("3… Nf6")
        assert.match(await page.textContent("#reviewNote"), /내 복기 · 그때 생각: 퀸을 쫓으려고 · 원인: 상대 수를 놓침 · 다음엔: 퀸이 나오면/)
        assert.equal(await page.textContent("#reviewRecap"), "내 복기 보기")
        await page.click("#reviewRecap")
        await page.waitForSelector("#recapSummary")
        await exitReview()
        assert.equal(await page.isVisible("#recap"), false)
        await page.click("#navDash")
        assert.equal(await page.textContent("#dashFocus"), "퀸이 나오면 f7부터 본다")
        assert.match(await page.textContent("#dashCauses"), /상대 수를 놓침1번/)
        if (SHOTS) await page.screenshot({path: path.join(SHOTS, "recap-6-dash.png"), fullPage: true})
        // 복습장에서 다시 풀면 끝에 그때의 다짐이 나옴
        await openBookDue()
        await startBook()
        for (const sq of ["g7", "g6"]) await clickSquare(sq)
        await page.waitForSelector("#reviewSolveNext:not([hidden])", {timeout: 30000})
        assert.match(await finishThreat(), /맞힘: 3일 뒤/)
        assert.match(await page.textContent("#status"), /지난 복기의 다짐: 퀸이 나오면 f7부터 본다/)
        await page.click("#taskBack")
        await page.waitForSelector("#dash:not([hidden])")
        await page.click("#navMain")
        assert.equal(await page.isVisible("#reviewSetup"), true, "오늘 할 일을 하고 와도 대국 분석 입력칸이 보임")
        await page.click("#navDash")
    })

    await step("복기: PGN은 내 색부터 묻기 → 3개까지만 찍기 → 풀지 않고 답 보기 → 모르겠음 → 궁금한 수", async () => {
        await page.click("#navMain")
        if (!await page.isVisible("#reviewPgn")) await page.click("#reviewPgnBox summary")
        await page.fill("#reviewPgn", "1. e4 e5 2. Nf3 d6 3. d4 Bg4 4. dxe5 Bxf3 5. Qxf3 dxe5 6. Bc4 Nf6 7. Qb3 Qe7 8. Nc3 c6 9. Bg5 b5 "
            + "10. Nxb5 cxb5 11. Bxb5+ Nbd7 12. O-O-O Rd8 13. Rxd7 Rxd7 14. Rd1 Qe6 15. Bxd7+ Nxd7 16. Qb8+ Nxb8 17. Rd8#")
        await page.click("#reviewPgnStart")
        await page.click("#recapBlack")
        await page.waitForSelector("#recapNone")
        for (const ply of [6, 18, 28]) {
            await page.click(`#reviewMoves button[data-ply='${ply}']`)
            await page.waitForFunction(() => !document.querySelector("#recapPick").disabled)
            await page.click("#recapPick")
        }
        assert.equal(await page.locator("#recapPicks li").count(), 3)
        await page.click("#reviewMoves button[data-ply='20']")
        await page.waitForFunction(() => /3개를 모두/.test(document.querySelector("#recapPick").textContent))
        assert.equal(await page.isDisabled("#recapPick"), true)
        await page.click("#recapCompare")
        await page.waitForSelector("#recapStart", {timeout: 90000})
        const n = await page.locator("#recapCompareList .found, #recapCompareList .blind").count()
        assert.ok(n >= 1 && n <= 3, `핵심 장면 ${n}개`)
        await page.click("#recapStart")
        for (let i = 0; i < n; i++) {
            await page.waitForFunction(k => document.querySelector("#recapDrill") && document.querySelector("#recap h3").textContent.startsWith(`장면 ${k}/`), i + 1)
            await page.click("#recapDrill")
            await page.waitForFunction(() => /흑 차례입니다/.test(document.querySelector("#status").textContent))
            await page.click("#reviewSolveBack")
            await page.click("#recapNo")
            await page.click("#recapNext")
        }
        await page.click("#recapDone")
        await exitReview()
        await page.click("#navDash")
        assert.match(await page.textContent("#dashCurious summary"), new RegExp(`궁금한 수 ${n}개`))
        assert.equal(await page.textContent("#dashFocus"), "퀸이 나오면 f7부터 본다", "고칠 것은 그대로")
        await page.click("#dashCurious summary")
        await page.click("#dashCurious li:first-child button:first-child")
        await page.waitForFunction(() => /이해하지 못한 수/.test(document.querySelector("#reviewNote").textContent), null, {timeout: 60000})
        await exitReview()
        await page.click("#navDash")
        await page.click("#dashCurious summary")
        await page.click("#dashCurious li:first-child button:last-child")
        await page.waitForFunction(k => (document.querySelector("#dashCurious summary")?.textContent ?? "궁금한 수 0개") === `궁금한 수 ${k}개`, n - 1)
    })

    await step("콘솔 오류·경고 0건", async () => {
        assert.deepEqual(consoleProblems, [])
    })

    await browser.close()
    const failed = results.filter(r => r[0] === "FAIL").length
    console.log(`\n${results.length - failed}/${results.length} 통과`)
    process.exit(failed ? 1 : 0)
})()
