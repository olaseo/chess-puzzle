// 렌더 페이지(tools/render.html)를 Playwright로 열어 #target 요소를 PNG로 저장한다.
// 사용: node recognizer/tools/render.cjs jobs.json   (저장소 루트를 http://localhost:8765 로 서빙 중이어야 함)
// jobs.json: [{"out": "경로.png", "query": "fen=...&size=480", "transparent": false, "fullPage": false}]
const {chromium} = require("playwright")
const fs = require("fs")
const BASE = process.env.RENDER_BASE || "http://localhost:8765/recognizer/tools/render.html?"
;(async () => {
    const jobs = JSON.parse(fs.readFileSync(process.argv[2], "utf8"))
    const browser = await chromium.launch()
    const page = await browser.newPage({deviceScaleFactor: 1})
    page.on("console", m => { if (m.type() === "error") console.error("console:", m.text()) })
    for (const j of jobs) {
        await page.goto(BASE + j.query)
        await page.waitForFunction(() => window.ready === true)
        const el = await page.$("#target")
        await el.screenshot({path: j.out, omitBackground: !!j.transparent})
    }
    await browser.close()
    console.log(`rendered ${jobs.length}`)
})()
