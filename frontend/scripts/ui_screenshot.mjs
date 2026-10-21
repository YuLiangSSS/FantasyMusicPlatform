/**
 * 幻乐前端截图巡检脚本（开发辅助，不参与构建）
 *
 * 用法：
 *   cd frontend && npm i --no-save playwright-core
 *   node ../scripts/ui_screenshot.mjs
 *
 * 需要本地已启动：后端网关 8080、前端 5173
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'
import { resolve } from 'node:path'

const CHROME = 'C:/Program Files/Google/Chrome/Application/chrome.exe'
const BASE = 'http://127.0.0.1:5173'
const OUT = resolve(process.cwd(), '../shots')
mkdirSync(OUT, { recursive: true })

const browser = await chromium.launch({
  executablePath: CHROME,
  headless: true,
  args: ['--force-color-profile=srgb', '--font-render-hinting=none']
})
const context = await browser.newContext({
  viewport: { width: 1440, height: 900 },
  deviceScaleFactor: 1.2,
  locale: 'zh-CN'
})
const page = await context.newPage()

const errors = []
page.on('console', (msg) => {
  if (msg.type() === 'error') errors.push(msg.text())
})
page.on('pageerror', (err) => errors.push('PAGEERROR: ' + err.message))

async function shot(name, { full = false, wait = 1200 } = {}) {
  await page.waitForTimeout(wait)
  await page.screenshot({ path: resolve(OUT, name + '.png'), fullPage: full })
  console.log('  截图:', name + '.png')
}

async function goto(path, wait = 1500) {
  await page.goto(BASE + path, { waitUntil: 'networkidle' })
  await page.waitForTimeout(wait)
}

// 1. 首页
await goto('/')
await shot('01-home', { full: true })

// 2. 登录
await goto('/login')
await shot('02-login')
await page.fill('input[placeholder="用户名 / 邮箱 / 手机号"]', 'fantasy')
await page.fill('input[placeholder="请输入密码"]', 'fantasy123')
await page.click('button[type="submit"]')
await page.waitForTimeout(2200)
console.log('  登录后 URL:', page.url())
await shot('03-home-logged-in', { full: true })

// 3. 播放：点击首页第一首热门歌曲
const playButtons = page.locator('.song-row .row-cover')
if (await playButtons.count()) {
  await playButtons.first().click()
  await page.waitForTimeout(2600)
  await shot('04-mini-player')
}

// 4. 全屏播放器
await page.locator('.mini-ctrl[title="歌词 / 全屏"]').click().catch(() => {})
await page.waitForTimeout(2400)
await shot('05-full-player')
await page.keyboard.press('Escape')
await page.waitForTimeout(600)

// 5. 搜索
await goto('/search?keyword=星海')
await shot('06-search', { full: true })
await goto('/search?keyword=古风&type=song')
await shot('07-search-genre', { full: true })

// 6. 我的音乐
await goto('/library')
await shot('08-library', { full: true })
await page.click('.tabs .tab:nth-child(2)')
await page.waitForTimeout(900)
await shot('08b-library-playlists', { full: true })

// 7. 歌单详情
const playlistLink = page.locator('.playlist-card:not(.create) .pl-cover').first()
if (await playlistLink.count()) {
  await playlistLink.click()
  await page.waitForTimeout(1800)
  await shot('09-playlist', { full: true })
}

// 8. 歌手页
await goto('/artist/1')
await shot('10-artist', { full: true })

// 9. 个人中心
await goto('/profile')
await shot('11-profile', { full: true })

// 10. 注册页
await goto('/register')
await shot('12-register')

// 11. 404
await goto('/this-page-does-not-exist')
await shot('13-404')

if (errors.length) {
  console.log('\n控制台错误：')
  errors.slice(0, 20).forEach((e) => console.log('  -', e))
} else {
  console.log('\n无控制台错误')
}

await browser.close()

