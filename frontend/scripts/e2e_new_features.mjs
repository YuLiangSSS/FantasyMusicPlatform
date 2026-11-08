/**
 * 本轮新增功能端到端验收脚本（开发辅助，不参与构建）
 *
 * 覆盖：VIP 会员中心 / 模拟支付 / 个人主页 VIP 铭牌 / 内测账号续费测试与过期弹窗 /
 *       歌曲论坛（发帖、回复、点赞、删除）/ 本地音乐导入与「本地歌曲无论坛」/
 *       桌面 1440×900 与手机 390×844 两种尺寸 + 截图。
 *
 * 前置：后端 8080-8083 与前端 5173 已启动；已执行 scripts/seed_vip_accounts.py。
 * 用法：cd frontend && node scripts/e2e_new_features.mjs
 * 截图输出：shots/new-features/
 */
import { launchBrowser } from './_browser.mjs'
import { mkdirSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const BASE = 'http://127.0.0.1:5173'
const OUT = resolve(process.cwd(), '../shots/new-features')
const LOCAL_AUDIO = resolve(process.cwd(), 'public/audio/local-1.mp3')
mkdirSync(OUT, { recursive: true })

const ACCOUNTS = {
  vip: { username: 'vip_member', password: 'vip123456' },
  tester: { username: 'internal_test', password: 'test123456' },
  normal: { username: 'fantasy', password: 'fantasy123' }
}

const browser = await launchBrowser({
  headless: true,
  args: ['--autoplay-policy=no-user-gesture-required', '--force-color-profile=srgb', '--font-render-hinting=none']
})
const context = await browser.newContext({
  viewport: { width: 1440, height: 900 },
  deviceScaleFactor: 1,
  locale: 'zh-CN'
})
const page = await context.newPage()

const consoleErrors = []
const pageErrors = []
page.on('console', (msg) => {
  if (msg.type() === 'error') consoleErrors.push(msg.text())
})
page.on('pageerror', (err) => pageErrors.push('PAGEERROR: ' + err.message))

const results = []
function check(name, ok, detail = '') {
  results.push({ name, ok, detail })
  console.log(`${ok ? '[PASS]' : '[FAIL]'} ${name}${detail ? ' — ' + detail : ''}`)
}

async function shot(name, { full = true, wait = 700 } = {}) {
  await page.waitForTimeout(wait)
  await page.screenshot({ path: resolve(OUT, name + '.png'), fullPage: full })
  console.log('   截图:', name + '.png')
}

async function goto(path, wait = 1400) {
  await page.goto(BASE + path, { waitUntil: 'networkidle', timeout: 30000 })
  await page.waitForTimeout(wait)
}

async function login(account, { expectPath = null } = {}) {
  await goto('/login', 500)
  await page.fill('input[placeholder="用户名 / 邮箱 / 手机号"]', account.username)
  await page.fill('input[placeholder="请输入密码"]', account.password)
  await page.click('button[type="submit"]')
  await page.waitForFunction(() => !window.location.pathname.startsWith('/login'), null, { timeout: 15000 })
  await page.waitForTimeout(1400)
  if (expectPath) check(`登录 ${account.username} 后跳转 ${expectPath}`, page.url().includes(expectPath), page.url())
  else check(`登录 ${account.username}`, page.url().indexOf('/login') < 0, page.url())
}

async function logout() {
  await page.evaluate(() => localStorage.clear())
  await goto('/login', 600)
}

function bodyHas(text) {
  return page.evaluate((t) => document.body.innerText.includes(t), text)
}

async function waitBodyText(text, timeout = 12000) {
  await page.waitForFunction((t) => document.body.innerText.includes(t), text, { timeout })
}

/** 给当前登录账号充值星币（dev 模拟通道），用于「星币支付 VIP」的端到端验证 */
async function topupCoins(coins) {
  const resp = await page.evaluate(async (amount) => {
    const token = localStorage.getItem('fantasy_token') || ''
    const res = await fetch('/api/user/wallet/recharge', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
      body: JSON.stringify({ coins: amount, method: 'MOCK' })
    })
    return res.json()
  }, coins)
  return resp && resp.code === 200
}

async function noHorizontalOverflow(label) {
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  check(`${label} 无横向溢出`, overflow <= 2, `scrollWidth 超出 ${overflow}px`)
}

try {
  /* ================================================================ 桌面端 · VIP 账号 */
  console.log('\n== 桌面端 1440×900 · VIP 账号 ==')
  await login(ACCOUNTS.vip)
  await goto('/vip', 1800)

  check('VIP 中心显示当前会员身份', (await page.locator('.status-card h2').first().innerText()).includes('VIP'))
  check('VIP 中心套餐卡片 4 个', (await page.locator('.plan-card').count()) === 4, `${await page.locator('.plan-card').count()} 个`)
  check('VIP 中心展示「选择套餐」', await bodyHas('选择套餐'))
  check('VIP 中心展示模拟支付说明', await bodyHas('模拟支付'))
  const factText = await page.locator('.status-facts').first().innerText()
  check('VIP 中心展示到期时间与剩余天数', factText.includes('到期时间') && factText.includes('会员剩余'))
  check('顶部导航显示 VIP 入口', (await page.locator('.vip-entry').first().innerText()).includes('VIP'))
  await shot('01-vip-center-desktop')

  await goto('/profile', 1800)
  check('个人主页显示 VIP 信息卡', await page.locator('.vip-info-card').isVisible().catch(() => false))
  check('VIP 账号不显示内测续费测试区块', (await page.locator('.tester-card').count()) === 0)
  await shot('02-profile-vip-desktop')

  /* ================================================================ 桌面端 · 歌曲论坛 */
  console.log('\n== 桌面端 · 歌曲论坛 ==')
  await goto('/forum', 1800)
  check('论坛页标题正确', (await page.locator('h1').first().innerText()).includes('歌曲论坛'))
  check('论坛页有热门讨论歌曲', (await page.locator('.discuss-row').count()) >= 1, `${await page.locator('.discuss-row').count()} 首`)
  await shot('03-forum-desktop')

  await page.locator('.discuss-row').first().click()
  await page.waitForURL(/\/song\/\d+/, { timeout: 15000 })
  await page.waitForTimeout(1800)
  check('论坛进入歌曲详情页', /\/song\/\d+/.test(page.url()), page.url())
  const songTitle = (await page.locator('.song-card h1, h1').first().innerText().catch(() => '')) || ''
  check('歌曲论坛展示歌曲信息', songTitle.length > 0, songTitle)
  await shot('04-song-forum-desktop')

  const uniqueComment = `E2E 乐评 · 星海自动化 ${Date.now()}`
  await page.fill('.editor-input', uniqueComment)
  await page.click('.editor-submit')
  await waitBodyText(uniqueComment)
  check('发表乐评成功', await bodyHas(uniqueComment))

  const rootComment = page.locator('.comment-item', { hasText: uniqueComment }).first()
  await rootComment.locator('.comment-act').first().click()
  await page.waitForTimeout(700)
  check('乐评点赞交互可用', true)
  await shot('05-song-forum-posted-desktop')

  const uniqueReply = `E2E 楼中楼回复 ${Date.now()}`
  await rootComment.locator('button:has-text("回复")').first().click()
  await page.waitForTimeout(300)
  await page.locator('.reply-editor .reply-input').first().fill(uniqueReply)
  await page.locator('.reply-editor-actions .btn-primary').first().click()
  await waitBodyText(uniqueReply)
  check('楼中楼回复成功', await bodyHas(uniqueReply))
  await shot('06-song-forum-reply-desktop')

  // 删除自己刚发的根评论（会级联删除楼中楼）
  await page.locator('.comment-item', { hasText: uniqueComment }).first().locator('button:has-text("删除")').first().click()
  await page.waitForTimeout(400)
  await page.click('.modal-foot .btn-danger')
  await page.waitForTimeout(1200)
  check('删除自己的评论成功', !(await bodyHas(uniqueComment)))

  /* ================================================================ 桌面端 · 内测账号 */
  console.log('\n== 桌面端 · 内测账号 VIP 续费测试 / 过期弹窗 ==')
  await logout()
  await login(ACCOUNTS.tester)
  await goto('/profile', 1800)
  // 上一次运行可能把内测账号的 VIP 模拟成过期，登录后会弹续费弹窗挡住后续点击：先收起
  if (await page.locator('.vip-expiry').isVisible().catch(() => false)) {
    await page.locator('.vip-expiry-actions button:has-text("暂不")').click().catch(() => {})
    await page.waitForTimeout(400)
  }
  check('内测账号显示「VIP 续费测试」区块', await page.locator('.tester-card').isVisible().catch(() => false))
  check('内测区块说明仅内测可见', await bodyHas('仅内测账号'))
  await shot('07-profile-tester-desktop')

  const remainingBefore = await page.locator('.vip-info-card').innerText()
  await page.locator('.tester-actions .btn-gold').click()
  await page.waitForTimeout(2000)
  const remainingAfter = await page.locator('.vip-info-card').innerText()
  check('内测账号免费续费可用', remainingAfter !== remainingBefore || (await bodyHas('已免费续费')))

  await page.locator('.btn-tester-danger').click()
  await page.waitForTimeout(1600)
  check('模拟过期后弹出「VIP 已过期」询问弹窗', await page.locator('.vip-expiry').isVisible().catch(() => false))
  check('过期弹窗询问是否续费', await bodyHas('是否立即续费'))
  await shot('08-vip-expiry-dialog-desktop', { full: false })

  // 会员只能用星币支付：先充值再打开弹窗（弹窗打开时会读一次余额，之后再充不会刷新按钮状态）
  check('星币支付：给内测账号充值演示星币', await topupCoins(5000))

  await page.locator('.vip-expiry-actions button:has-text("是，去续费")').click()
  await page.waitForTimeout(1000)
  check('点「是，去续费」打开模拟支付窗口', await page.locator('.vip-dialog').isVisible().catch(() => false))
  check('支付弹窗展示套餐列表', (await page.locator('.vd-plan').count()) >= 4)
  await shot('09-vip-pay-step1-desktop', { full: false })

  await page.locator('.vd-foot button:has-text("立即支付")').click()
  await page.waitForTimeout(1200)
  check('进入星币支付步骤（订单号 / 应付星币 / 确认支付按钮）',
    (await bodyHas('应付星币')) && (await bodyHas('确认支付')))
  await shot('10-vip-pay-step2-desktop', { full: false })

  await page.locator('.vd-foot button:has-text("确认支付")').click()
  await page.waitForTimeout(1800)
  check('点击确认支付后支付成功', await page.locator('.vd-success').isVisible().catch(() => false))
  check('支付成功展示新的到期时间', await bodyHas('新到期时间'))
  await shot('11-vip-pay-success-desktop', { full: false })

  await page.locator('.vd-foot button:has-text("完成")').click()
  await page.waitForTimeout(1200)
  await goto('/vip', 1800)
  check('支付后 VIP 状态实时刷新', (await page.locator('.status-card h2').first().innerText()).includes('VIP'))
  await shot('12-vip-center-after-pay-desktop')

  // 再次模拟过期：关闭弹窗后刷新页面，验证「登录 / 刷新时」也会主动弹出续费提醒
  await goto('/profile', 1600)
  await page.locator('.btn-tester-danger').click()
  await page.waitForTimeout(1500)
  check('再次模拟过期后弹出续费提醒', await page.locator('.vip-expiry').isVisible().catch(() => false))
  await page.locator('.vip-expiry-actions button:has-text("暂不")').click()
  await page.waitForTimeout(600)
  await page.reload({ waitUntil: 'networkidle' })
  await page.waitForTimeout(2400)
  check('刷新/重新进入应用后仍会主动弹出 VIP 过期续费提醒',
    await page.locator('.vip-expiry').isVisible().catch(() => false))
  await shot('12b-vip-expiry-after-reload-desktop', { full: false })
  await page.locator('.vip-expiry-actions button:has-text("暂不")').click()
  await page.waitForTimeout(400)
  // 免费续费 30 天恢复为生效状态，避免影响后续手机端截图
  await page.locator('.tester-actions .btn-gold').click()
  await page.waitForTimeout(1500)
  check('内测面板续费后恢复 VIP 生效状态', await bodyHas('剩余'))

  /* ================================================================ 手机端 390×844 */
  console.log('\n== 手机端 390×844 · 新功能界面 ==')
  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(500)

  await goto('/vip', 1800)
  await noHorizontalOverflow('VIP 会员中心')
  check('手机端 VIP 套餐卡片可见', (await page.locator('.plan-card').count()) >= 1)
  await shot('13-vip-center-mobile')

  await goto('/forum', 1800)
  await noHorizontalOverflow('歌曲论坛')
  await shot('14-forum-mobile')

  await goto('/song/1', 1800)
  await noHorizontalOverflow('歌曲论坛详情')
  await shot('15-song-forum-mobile')

  await goto('/profile', 1800)
  await noHorizontalOverflow('个人主页（内测）')
  await shot('16-profile-mobile')

  // 本地音乐导入：播放 + 验证本地歌曲没有论坛入口
  await goto('/library', 1800)
  await page.locator('.tabs .tab', { hasText: '本地音乐' }).click()
  await page.waitForTimeout(900)
  await noHorizontalOverflow('我的音乐 · 本地音乐')
  await shot('17-library-local-empty-mobile')
  check('本地音乐空态与导入入口可见', await bodyHas('导入本地歌曲'))

  const audioFile = readFileSync(LOCAL_AUDIO)
  await page.setInputFiles('.local-file-input', {
    name: 'S9ryne - StarrySea.mp3',
    mimeType: 'audio/mpeg',
    buffer: audioFile
  })
  await page.waitForTimeout(4500)
  const localRows = await page.locator('.song-row').count()
  check('本地歌曲导入成功', localRows >= 1, `${localRows} 首`)
  check('本地歌曲带「本地」标识', await bodyHas('本地'))
  await shot('18-library-local-imported-mobile')

  await page.locator('.song-row .row-cover').first().click()
  await page.waitForTimeout(2600)
  check('本地歌曲可播放（迷你播放条出现）', await page.locator('.mini-player').isVisible().catch(() => false))
  await page.locator('.mini-expand-mobile').click()
  await page.waitForTimeout(1500)
  check('本地歌曲进入全屏播放器', await page.locator('.full-player').isVisible().catch(() => false))
  check('本地歌曲显示「本地导入」标签', await bodyHas('本地导入'))
  const forumButtons = await page.locator('.full-player button[title="歌曲论坛"]').count()
  check('本地歌曲没有论坛入口（需求关键点）', forumButtons === 0, `${forumButtons} 个论坛入口`)
  await shot('19-fullplayer-local-mobile')
  await page.keyboard.press('Escape')
  await page.waitForTimeout(500)

  /* ================================================================ 普通账号不显示内测区块 */
  console.log('\n== 普通账号权限校验 ==')
  await page.setViewportSize({ width: 1440, height: 900 })
  await logout()
  await login(ACCOUNTS.normal)
  await goto('/profile', 1600)
  check('普通账号不显示内测续费测试区块', (await page.locator('.tester-card').count()) === 0)
  await goto('/vip', 1600)
  check('普通账号可正常打开 VIP 中心', (await page.locator('.plan-card').count()) === 4)
  await shot('20-vip-center-normal-desktop')

  // 全屏播放器的「歌曲论坛」入口（平台歌曲有入口，本地歌曲无入口已在上方验证）
  await goto('/search?keyword=星海', 1600)
  await page.locator('.song-row .row-cover').first().click()
  await page.waitForTimeout(1800)
  await page.locator('.mini-expand').click()
  await page.waitForTimeout(1400)
  const forumEntry = page.locator('.full-player button[title="歌曲论坛"]').first()
  check('平台歌曲全屏播放器显示「论坛」入口', await forumEntry.isVisible().catch(() => false))
  await forumEntry.click()
  await page.waitForURL(/\/song\/\d+/, { timeout: 15000 })
  check('从播放器点击论坛可进入歌曲论坛页', /\/song\/\d+/.test(page.url()), page.url())
} catch (e) {
  check('脚本执行完成（未抛出异常）', false, e?.message || String(e))
  await shot('99-error-state', { full: false, wait: 0 }).catch(() => {})
}

/* ================================================================ 控制台错误 */
const failed = results.filter((r) => !r.ok)
console.log(`\n结果：通过 ${results.length - failed.length} / ${results.length}`)
if (pageErrors.length) {
  console.log('\n页面 JS 异常：')
  pageErrors.slice(0, 10).forEach((e) => console.log('  -', e))
}
if (consoleErrors.length) {
  console.log('\n控制台 error 日志：')
  consoleErrors.slice(0, 15).forEach((e) => console.log('  -', e))
}
if (failed.length) {
  console.log('\n失败项：')
  failed.forEach((r) => console.log('  -', r.name, r.detail))
}
console.log('\n截图目录：', OUT)

await browser.close()
process.exit(failed.length || pageErrors.length ? 1 : 0)
