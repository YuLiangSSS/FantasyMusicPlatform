import { chromium } from 'playwright-core'

const browser = await chromium.launch({
  executablePath: 'C:/Program Files/Google/Chrome/Application/chrome.exe',
  headless: true
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1.2 })
await page.goto('http://127.0.0.1:5173/', { waitUntil: 'networkidle' })
await page.waitForTimeout(1800)
for (const [sel, name] of [
  ['.hero-inner', 'el-hero-inner'],
  ['.artist-row', 'el-artist-row'],
  ['.genre-row', 'el-genre-row']
]) {
  const el = page.locator(sel).first()
  if (await el.count()) {
    await el.scrollIntoViewIfNeeded()
    await page.waitForTimeout(600)
    await el.screenshot({ path: `../shots/${name}.png` })
    console.log('element shot:', name)
  }
}
await browser.close()
