import { launchBrowser } from './_browser.mjs'

const browser = await launchBrowser({
  headless: true
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
await page.goto('http://127.0.0.1:5173/', { waitUntil: 'networkidle' })
await page.waitForTimeout(1500)

const info = await page.evaluate(() => {
  const pick = (sel) => {
    const el = document.querySelector(sel)
    if (!el) return null
    const r = el.getBoundingClientRect()
    const cs = getComputedStyle(el)
    return {
      sel,
      width: Math.round(r.width),
      height: Math.round(r.height),
      display: cs.display,
      grid: cs.gridTemplateColumns,
      gap: cs.columnGap
    }
  }
  return [
    pick('.container'),
    pick('.hot-grid'),
    pick('.hot-column'),
    pick('.song-row'),
    pick('.row-main'),
    pick('.row-album'),
    pick('.song-row .row-title strong')
  ]
})
console.log(JSON.stringify(info, null, 2))
console.log('overflow:', await page.evaluate(() => document.documentElement.scrollWidth + ' / ' + window.innerWidth))
await browser.close()
