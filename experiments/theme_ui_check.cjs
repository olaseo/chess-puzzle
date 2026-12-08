/*
 * 연습 전술(theme) 화면 확인: FEN을 넣고 목표·전술을 골라 한 수를 끌어 두고, 판정·감지된 전술을 읽는다.
 * 서버를 먼저 띄울 것 (프론트 수정 후에는 bootJar/bootRun 재시작). 콘솔 오류도 센다.
 *
 * 사용: NODE_PATH=/usr/local/lib/node_modules_global node experiments/theme_ui_check.cjs \
 *         <FEN> <목표 MATE|WIN_MATERIAL|BEST> <THEME> <수 uci> [기대 verdict] [스크린샷.png] [base url]
 * 예:   ... "r3k3/8/8/3N4/8/8/8/4K2R w - - 0 1" WIN_MATERIAL SKEWER h1h8 CORRECT
 * 출력: 전술 옵션 문구, 라벨 문구, verdict 문구, 감지된 전술, feedback, 콘솔 오류 수. 기대 verdict와 다르면 exit 1
 */
const {chromium} = require("playwright")

const [fenArg, goal, theme, move, expect, shot, base = "http://localhost:8080/"] = process.argv.slice(2)

;(async () => {
    const browser = await chromium.launch()
    const page = await browser.newPage({viewport: {width: 1200, height: 1000}, deviceScaleFactor: shot ? 2 : 1})
    const problems = []
    page.on("console", m => { if (["error", "warning"].includes(m.type())) problems.push(m.text()) })
    page.on("pageerror", e => problems.push(e.message))
    await page.goto(base)
    await page.waitForSelector("#board rect[data-square=e4]")
    await page.fill("#fen", fenArg)
    await page.check(`input[name=turn][value=${fenArg.split(" ")[1]}]`)
    await page.selectOption("#goal", goal)
    await page.selectOption("#theme", theme)
    const option = await page.$eval(`#theme option[value=${theme}]`, o => o.textContent)
    const label = await page.$eval("label[for=theme]", l => l.textContent)
    await page.click("#apply")
    await page.waitForFunction(() => /차례입니다/.test(document.querySelector("#status").textContent))
    const box = (sq) => page.locator(`#board rect[data-square=${sq}]`).boundingBox()
    const a = await box(move.slice(0, 2)), b = await box(move.slice(2, 4))
    await page.mouse.move(a.x + a.width / 2, a.y + a.height / 2)
    await page.mouse.down()
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2, {steps: 5})
    await page.mouse.up()
    await page.waitForSelector("#result:not([hidden]) .verdict:not(:empty)", {timeout: 20000})
    const verdict = await page.textContent("#verdict")
    const feedback = await page.textContent("#feedback")
    const found = await page.$$eval("#result dt, #result th, #result td, #result dd", els => els.map(e => e.textContent))
    const i = found.indexOf("감지된 전술")
    if (shot) await page.screenshot({path: shot, fullPage: true})
    console.log(JSON.stringify({option, label, verdict, themesFound: i >= 0 ? found[i + 1] : found, feedback,
                                consoleProblems: problems.length}, null, 1))
    await browser.close()
    process.exit(expect && !verdict.includes(expect) ? 1 : 0)
})()
