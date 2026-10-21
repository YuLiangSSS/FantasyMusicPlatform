/**
 * 端到端功能校验（开发辅助）
 *
 * 前置：后端 8080 与前端 5173 已启动
 * 用法：
 *   cd frontend && npm i --no-save playwright-core
 *   node scripts/e2e_check.mjs
 */
import { chromium } from 'playwright-core'

const CHROME = 'C:/Program Files/Google/Chrome/Application/chrome.exe'
const BASE = 'http://127.0.0.1:5173'

const browser = await chromium.launch({
  executablePath: CHROME,
  headless: true,
  args: ['--autoplay-policy=no-user-gesture-required']
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })

const errors = []
page.on('console', (msg) => {
  if (msg.type() === 'error') errors.push(msg.text())
})
page.on('pageerror', (err) => errors.push('PAGEERROR: ' + err.message))

const results = []
function check(name, ok, detail = '') {
  results.push({ name, ok })
  console.log(`${ok ? '[PASS]' : '[FAIL]'} ${name} ${detail}`)
}

// 1. 登录
await page.goto(BASE + '/login', { waitUntil: 'networkidle' })
await page.fill('input[placeholder="用户名 / 邮箱 / 手机号"]', 'fantasy')
await page.fill('input[placeholder="请输入密码"]', 'fantasy123')
await page.click('button[type="submit"]')
await page.waitForTimeout(2000)
check('演示账号登录', page.url().endsWith('/'), page.url())

// 2. 搜索并播放“本地珍藏”真实音频
await page.fill('.search-input', '本地珍藏')
await page.press('.search-input', 'Enter')
await page.waitForTimeout(2000)
const rowCount = await page.locator('.song-row').count()
check('搜索返回歌曲', rowCount > 0, `${rowCount} 首`)

await page.locator('.song-row .row-cover').first().click()
await page.waitForTimeout(5000)
const miniTime = (await page.locator('.mini-progress .time').first().textContent())?.trim()
check('播放进度在推进（真实音频）', miniTime !== '00:00', `当前 ${miniTime}`)
const miniTitle = (await page.locator('.mini-title strong').textContent())?.trim()
check('迷你播放条展示歌曲', Boolean(miniTitle), miniTitle)

// 3. 全屏播放器 + 歌词
await page.locator('.mini-ctrl[title="歌词 / 全屏"]').click()
await page.waitForTimeout(2000)
const fullVisible = await page.locator('.full-player .fp-info h1').isVisible()
check('全屏播放器打开', fullVisible)
const progressWidth = await page.locator('.fp-bar-fill').evaluate((el) => el.style.width)
check('全屏进度条同步', /%/.test(progressWidth), progressWidth)

// 播放一首有歌词的歌，验证 LRC 渲染
await page.keyboard.press('Escape')
await page.waitForTimeout(600)
await page.goto(BASE + '/search?keyword=星海', { waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
await page.locator('.song-row .row-cover').first().click()
await page.waitForTimeout(2500)
await page.locator('.mini-ctrl[title="歌词 / 全屏"]').click()
await page.waitForTimeout(3000)
const lyricLines = await page.locator('.lyric-line').count()
const activeLines = await page.locator('.lyric-line.active').count()
check('歌词逐句渲染', lyricLines > 5, `${lyricLines} 行`)
check('歌词高亮当前句', activeLines === 1)
await page.keyboard.press('Escape')

// 4. 歌单：新建 -> 进入详情 -> 删除
await page.goto(BASE + '/library', { waitUntil: 'networkidle' })
await page.waitForTimeout(1200)
await page.click('.tabs .tab:nth-child(2)')
await page.waitForTimeout(600)
await page.click('.playlist-card.create')
await page.waitForTimeout(500)
await page.fill('.create-form .input', 'E2E 自动化歌单')
await page.click('.modal-foot .btn-primary')
await page.waitForTimeout(2000)
check('新建歌单并跳转详情', page.url().includes('/playlist/'), page.url())

const playlistTitle = (await page.locator('.pl-info h1').textContent())?.trim()
check('歌单详情标题正确', playlistTitle === 'E2E 自动化歌单', playlistTitle)

await page.click('.pl-actions .danger')
await page.waitForTimeout(600)
await page.click('.modal-foot .btn-danger')
await page.waitForTimeout(2000)
check('删除歌单后返回我的音乐', page.url().includes('/library'), page.url())

// 5. 收藏状态
await page.goto(BASE + '/library', { waitUntil: 'networkidle' })
await page.waitForTimeout(1200)
const favCount = await page.locator('.song-row').count()
check('收藏列表渲染', favCount > 0, `${favCount} 首`)

const failed = results.filter((r) => !r.ok)
console.log(`\n结果：通过 ${results.length - failed.length} / ${results.length}`)
if (errors.length) {
  console.log('控制台错误：')
  errors.slice(0, 10).forEach((e) => console.log('  -', e))
} else {
  console.log('无控制台错误')
}
await browser.close()
process.exit(failed.length ? 1 : 0)
